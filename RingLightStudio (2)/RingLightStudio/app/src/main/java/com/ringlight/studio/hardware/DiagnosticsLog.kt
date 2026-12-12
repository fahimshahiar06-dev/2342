package com.ringlight.studio.hardware

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class DiagnosticsLog {
    enum class Level { DEBUG, INFO, WARN, ERROR }

    data class Entry(val time: Long, val level: Level, val tag: String, val message: String)

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    fun d(tag: String, msg: String) = add(Level.DEBUG, tag, msg)
    fun i(tag: String, msg: String) = add(Level.INFO, tag, msg)
    fun w(tag: String, msg: String) = add(Level.WARN, tag, msg)
    fun e(tag: String, msg: String, t: Throwable? = null) =
        add(Level.ERROR, tag, if (t != null) "$msg — ${t.javaClass.simpleName}: ${t.message}" else msg)

    private fun add(level: Level, tag: String, msg: String) {
        when (level) {
            Level.DEBUG -> Log.d("RingLight/$tag", msg)
            Level.INFO -> Log.i("RingLight/$tag", msg)
            Level.WARN -> Log.w("RingLight/$tag", msg)
            Level.ERROR -> Log.e("RingLight/$tag", msg)
        }
        _entries.update { (it + Entry(System.currentTimeMillis(), level, tag, msg)).takeLast(MAX) }
    }

    fun clear() { _entries.value = emptyList() }

    fun asText(): String {
        val fmt = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
        return _entries.value.joinToString("\n") { "${fmt.format(java.util.Date(it.time))} ${it.level.name.first()} [${it.tag}] ${it.message}" }
    }

    private companion object { const val MAX = 600 }
}
