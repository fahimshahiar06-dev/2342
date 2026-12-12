package com.ringlight.studio.hardware

import android.hardware.lights.Light
import android.hardware.lights.LightState
import android.os.Binder
import android.os.IBinder
import com.ringlight.studio.core.ColorMath
import com.ringlight.studio.core.RingFrame
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

enum class BackendType(val label: String) {
    SIMULATION("Simulation"),
    MIUI_SHIZUKU("Shizuku · miui.lights"),
    MIUI_ROOT("Root · miui.lights"),
    SHIZUKU_LIGHTS("Shizuku · LightsManager"),
    ROOT_SYSFS("Root · /sys/class/leds"),
    CUSTOM_COMMAND("Custom shell command"),
}

data class LightInfo(val id: Int, val name: String, val type: Int, val rgb: Boolean, val ordinal: Int) {
    val label: String get() = "#$id ${name.ifBlank { "light" }} (type $type${if (rgb) ", RGB" else ""})"
}

interface LedBackend {
    val type: BackendType
    /** Returns true if the frame was delivered. Called from a single writer coroutine. */
    fun write(frame: RingFrame): Boolean
    /** >0: re-send an unchanged lit frame this often (the Xiaomi service turns the light off after its "on" time). */
    val refreshMs: Long get() = 0L
    fun release() {}
}

/**
 * Xiaomi camera ring (Redmi Turbo 4 Pro / HyperOS). Core taken from the working RingGlow project:
 * binder service "miui.lights.ILightsManager", transaction 4 = setCustomLight(color, flash, onMs, offMs,
 * brightnessMode, caller, style, userId). The hardware exposes ONE colour for both rings, so the brighter
 * of top/bottom is sent. The light stays on for [ON_MS] after each call, so lit frames are refreshed.
 */
object MiuiLights {
    const val SERVICE = "miui.lights.ILightsManager"
    const val SET_CUSTOM_LIGHT = 4
    const val CALLER = "com.android.camera"
    const val STYLE_CAMERA = 12
    const val ON_MS = 400
    const val OFF_MS = 50
    const val REFRESH_MS = 150L

    fun pick(f: RingFrame): Int =
        if (ColorMath.intensity(f.top) >= ColorMath.intensity(f.bottom)) f.top else f.bottom

    /** Returns (argb color or 0 for off, duration ms). */
    fun encode(f: RingFrame): Pair<Int, Int> {
        val c = pick(f)
        return if ((c and 0xFFFFFF) == 0) 0 to OFF_MS else (c or (0xFF shl 24)) to ON_MS
    }
}

class MiuiShizukuBackend(private val log: DiagnosticsLog) : LedBackend {
    override val type = BackendType.MIUI_SHIZUKU
    override val refreshMs = MiuiLights.REFRESH_MS
    private var remote: IBinder? = null
    private var failures = 0

    fun connect() {
        val b = SystemServiceHelper.getSystemService(MiuiLights.SERVICE)
            ?: throw IllegalStateException("${MiuiLights.SERVICE} not found (is this a Xiaomi/HyperOS phone?)")
        remote = ShizukuBinderWrapper(b)
        log.i(TAG, "bound to ${MiuiLights.SERVICE}")
    }

    override fun write(frame: RingFrame): Boolean {
        val r = remote ?: return false
        val (color, ms) = MiuiLights.encode(frame)
        val data = android.os.Parcel.obtain()
        val reply = android.os.Parcel.obtain()
        return try {
            data.writeInterfaceToken(MiuiLights.SERVICE)
            intArrayOf(color, 0, ms, 0, 0).forEach(data::writeInt)   // color, flash, on, off, brightness mode
            data.writeString(MiuiLights.CALLER)
            data.writeInt(MiuiLights.STYLE_CAMERA)
            data.writeInt(0)                                          // user id
            check(r.transact(MiuiLights.SET_CUSTOM_LIGHT, data, reply, 0)) { "transaction rejected" }
            reply.readException()
            failures = 0
            true
        } catch (e: Throwable) {
            failures++
            if (failures <= 3 || failures % 100 == 0) log.e(TAG, "setCustomLight failed (#$failures)", e)
            false
        } finally { data.recycle(); reply.recycle() }
    }

    override fun release() { remote = null }

    companion object { const val TAG = "MiuiShizuku" }
}

/** Same call through `service call` in a long-lived root shell. */
class MiuiRootBackend(private val shell: PersistentShell) : LedBackend {
    override val type = BackendType.MIUI_ROOT
    override val refreshMs = MiuiLights.REFRESH_MS

    override fun write(frame: RingFrame): Boolean {
        val (color, ms) = MiuiLights.encode(frame)
        return shell.send(
            "service call ${MiuiLights.SERVICE} ${MiuiLights.SET_CUSTOM_LIGHT} i32 $color i32 0 i32 $ms i32 0 i32 0 " +
                "s16 ${MiuiLights.CALLER} i32 ${MiuiLights.STYLE_CAMERA} i32 0"
        )
    }

    override fun release() = shell.close()
}

object SimulationBackend : LedBackend {
    override val type = BackendType.SIMULATION
    override fun write(frame: RingFrame) = true
}

/**
 * Primary no-root path: the framework's hidden ILightsManager (service "lights"), reached through
 * Shizuku's binder wrapper so calls run with Shizuku's uid (shell or root). This is the same
 * interface that backs the public android.hardware.lights API; it exposes whichever lights the
 * vendor lights HAL publishes. Which ids are the rear rings is device-specific – pick them in
 * System → Light mapping.
 */
class ShizukuLightsBackend(
    private val serviceName: String,
    private val log: DiagnosticsLog,
) : LedBackend {
    override val type = BackendType.SHIZUKU_LIGHTS

    private var manager: Any? = null
    private var setStates: Method? = null
    private var closeSession: Method? = null
    private val token: IBinder = Binder()
    private var sessionOpen = false
    var topId: Int = -1
    var bottomId: Int = -1
    private var failures = 0

    /** Connects and lists lights. Throws with a readable message on failure. */
    fun connect(): List<LightInfo> {
        val binder = SystemServiceHelper.getSystemService(serviceName)
            ?: throw IllegalStateException("System service '$serviceName' not found")
        val wrapped = ShizukuBinderWrapper(binder)
        val iface = Class.forName("android.hardware.lights.ILightsManager")
        val stub = Class.forName("android.hardware.lights.ILightsManager\$Stub")
        val mgr = stub.getMethod("asInterface", IBinder::class.java).invoke(null, wrapped)
            ?: throw IllegalStateException("asInterface returned null")
        manager = mgr

        @Suppress("UNCHECKED_CAST")
        val lights = (unwrap { iface.getMethod("getLights").invoke(mgr) } as List<Any?>)
            .filterIsInstance<Light>()
            .map { LightInfo(it.id, it.name ?: "", it.type, it.hasRgbControl(), it.ordinal) }

        setStates = iface.getMethod(
            "setLightStates", IBinder::class.java, IntArray::class.java, Array<LightState>::class.java
        )
        closeSession = iface.methods.firstOrNull { it.name == "closeSession" }
        val open = iface.methods.first { it.name == "openSession" }
        unwrap {
            if (open.parameterTypes.size >= 2) open.invoke(mgr, token, SESSION_PRIORITY) else open.invoke(mgr, token)
        }
        sessionOpen = true
        log.i(TAG, "session opened on '$serviceName', ${lights.size} light(s): ${lights.joinToString { it.label }}")
        return lights
    }

    override fun write(frame: RingFrame): Boolean {
        val mgr = manager ?: return false
        val m = setStates ?: return false
        if (topId < 0 && bottomId < 0) return false
        val ids: IntArray
        val states: Array<LightState>
        if (bottomId < 0 || bottomId == topId) {
            ids = intArrayOf(if (topId >= 0) topId else bottomId)
            states = arrayOf(state(frame.top))
        } else if (topId < 0) {
            ids = intArrayOf(bottomId)
            states = arrayOf(state(frame.bottom))
        } else {
            ids = intArrayOf(topId, bottomId)
            states = arrayOf(state(frame.top), state(frame.bottom))
        }
        return try {
            unwrap { m.invoke(mgr, token, ids, states) }
            failures = 0
            true
        } catch (e: Throwable) {
            failures++
            if (failures <= 3 || failures % 100 == 0) log.e(TAG, "setLightStates failed (#$failures)", e)
            false
        }
    }

    private fun state(color: Int): LightState = LightState.Builder().setColor(color or (0xFF shl 24)).build()

    override fun release() {
        val mgr = manager ?: return
        runCatching {
            setStates?.invoke(mgr, token, intArrayOf(), emptyArray<LightState>())
        }
        if (sessionOpen) runCatching { closeSession?.invoke(mgr, token) }
        sessionOpen = false
        manager = null
        log.i(TAG, "session closed")
    }

    private inline fun <T> unwrap(block: () -> T): T = try {
        block()
    } catch (e: InvocationTargetException) {
        throw e.targetException ?: e
    }

    companion object {
        const val TAG = "LightsMgr"
        private const val SESSION_PRIORITY = 100
    }
}

/**
 * Root path: writes LED class nodes. A spec is either a single multicolor node
 * ("rear_ring" → uses multi_intensity) or three nodes "red_node,green_node,blue_node".
 */
class SysfsBackend(
    private val shell: PersistentShell,
    private val topSpec: List<String>,
    private val bottomSpec: List<String>,
    private val maxBrightness: Map<String, Int>,
) : LedBackend {
    override val type = BackendType.ROOT_SYSFS

    override fun write(frame: RingFrame): Boolean {
        val sb = StringBuilder()
        append(sb, topSpec, frame.top)
        if (bottomSpec.isNotEmpty() && bottomSpec != topSpec) append(sb, bottomSpec, frame.bottom)
        if (sb.isEmpty()) return false
        return shell.send(sb.toString())
    }

    private fun append(sb: StringBuilder, spec: List<String>, color: Int) {
        val r = ColorMath.red(color); val g = ColorMath.green(color); val b = ColorMath.blue(color)
        when (spec.size) {
            1 -> {
                val n = spec[0]; val max = maxBrightness[n] ?: 255
                val on = if (r or g or b == 0) 0 else max
                sb.append("echo '$r $g $b' > $BASE/$n/multi_intensity 2>/dev/null; echo $on > $BASE/$n/brightness; ")
            }
            3 -> {
                listOf(r, g, b).forEachIndexed { i, v ->
                    val n = spec[i]; val max = maxBrightness[n] ?: 255
                    sb.append("echo ${v * max / 255} > $BASE/$n/brightness; ")
                }
            }
        }
    }

    override fun release() {
        shell.close()
    }

    companion object {
        const val BASE = "/sys/class/leds"
        fun parseSpec(s: String): List<String> = s.split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.contains('/') && !it.contains(' ') }
            .let { if (it.size == 1 || it.size == 3) it else emptyList() }
    }
}

/**
 * Lets advanced users plug in whatever vendor interface they discover (e.g. a `service call`
 * transaction for a Xiaomi lights service, or a vendor sysfs path). Placeholders:
 * {r} {g} {b} {hex} {argb} = top ring, {br} {bg} {bb} {bhex} {bargb} = bottom ring.
 */
class CustomCommandBackend(
    private val shell: PersistentShell,
    private val template: String,
) : LedBackend {
    override val type = BackendType.CUSTOM_COMMAND

    override fun write(frame: RingFrame): Boolean {
        if (template.isBlank()) return false
        return shell.send(render(template, frame))
    }

    override fun release() = shell.close()

    companion object {
        fun render(template: String, f: RingFrame): String = template
            .replace("{bhex}", ColorMath.toHex(f.bottom).removePrefix("#"))
            .replace("{bargb}", (f.bottom or (0xFF shl 24)).toString())
            .replace("{br}", ColorMath.red(f.bottom).toString())
            .replace("{bg}", ColorMath.green(f.bottom).toString())
            .replace("{bb}", ColorMath.blue(f.bottom).toString())
            .replace("{hex}", ColorMath.toHex(f.top).removePrefix("#"))
            .replace("{argb}", (f.top or (0xFF shl 24)).toString())
            .replace("{r}", ColorMath.red(f.top).toString())
            .replace("{g}", ColorMath.green(f.top).toString())
            .replace("{b}", ColorMath.blue(f.top).toString())
    }
}
