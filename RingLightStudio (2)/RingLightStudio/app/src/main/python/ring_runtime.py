"""Runtime for RingLight Studio Code Lab scripts.

Kotlin passes a RingBridge Java object with:
    setColors(top_rgb24, bottom_rgb24)
    sleepMs(ms) -> bool        (False once Stop was pressed)
    isRunning() -> bool
    log(text, is_error)
"""
import colorsys
import math
import random
import sys
import time
import traceback

_stop = False
_bridge = None

NAMED = {
    "red": 0xFF0000, "green": 0x00FF00, "blue": 0x0000FF, "white": 0xFFFFFF,
    "yellow": 0xFFD600, "orange": 0xFF7A00, "purple": 0x8E24FF, "pink": 0xFF2E88,
    "cyan": 0x00E5FF, "magenta": 0xFF00FF, "amber": 0xFFB300, "black": 0x000000, "off": 0x000000,
}


class ScriptStopped(BaseException):
    """Raised inside the user script when Stop is pressed (BaseException so `except Exception` can't swallow it)."""


def _clamp(v):
    return max(0, min(255, int(round(v))))


def _pack(r, g, b):
    return (_clamp(r) << 16) | (_clamp(g) << 8) | _clamp(b)


def _parse(c):
    if isinstance(c, (tuple, list)) and len(c) == 3:
        return _pack(*c)
    if isinstance(c, bool):
        raise ValueError("Invalid color %r" % (c,))
    if isinstance(c, int):
        return c & 0xFFFFFF
    s = str(c).strip()
    if s.lower() in NAMED:
        return NAMED[s.lower()]
    h = s.lstrip("#")
    if len(h) == 3:
        h = "".join(ch * 2 for ch in h)
    if len(h) != 6:
        raise ValueError("Invalid color %r – use '#RRGGBB', a name like 'red', or (r, g, b)" % (c,))
    try:
        return int(h, 16)
    except ValueError:
        raise ValueError("Invalid hex color %r" % (c,))


def _lerp(a, b, t):
    t = max(0.0, min(1.0, t))
    ar, ag, ab = (a >> 16) & 255, (a >> 8) & 255, a & 255
    br, bg, bb = (b >> 16) & 255, (b >> 8) & 255, b & 255
    return _pack(ar + (br - ar) * t, ag + (bg - ag) * t, ab + (bb - ab) * t)


def _hsv(h, s=1.0, v=1.0):
    r, g, b = colorsys.hsv_to_rgb((h % 360) / 360.0, max(0.0, min(1.0, s)), max(0.0, min(1.0, v)))
    return _pack(r * 255, g * 255, b * 255)


class Ring:
    """The `ring` object available in every script. `which` may be 'both', 'top' or 'bottom'."""

    def __init__(self):
        self._top = 0
        self._bottom = 0

    # -- internals -------------------------------------------------------
    def _check(self):
        if _stop:
            raise ScriptStopped()

    def _set(self, rgb, which="both"):
        self._check()
        w = str(which).lower()
        if w in ("both", "all"):
            self._top = self._bottom = rgb
        elif w in ("top", "1", "a", "main"):
            self._top = rgb
        elif w in ("bottom", "2", "b", "wide"):
            self._bottom = rgb
        else:
            raise ValueError("which must be 'both', 'top' or 'bottom'")
        _bridge.setColors(self._top, self._bottom)

    # -- public API ------------------------------------------------------
    def color(self, r, g, b, which="both"):
        self._set(_pack(r, g, b), which)

    def hex(self, value, which="both"):
        self._set(_parse(value), which)

    def hsv(self, h, s=1.0, v=1.0, which="both"):
        self._set(_hsv(h, s, v), which)

    def set(self, top, bottom):
        self._check()
        self._top, self._bottom = _parse(top), _parse(bottom)
        _bridge.setColors(self._top, self._bottom)

    def off(self, which="both"):
        self._set(0, which)

    def sleep(self, ms):
        self._check()
        if not _bridge.sleepMs(int(max(0, ms))):
            raise ScriptStopped()

    def flash(self, hex_color, on_ms=100, off_ms=100, times=1, which="both"):
        c = _parse(hex_color)
        for _ in range(int(times)):
            self._set(c, which)
            self.sleep(on_ms)
            self._set(0, which)
            self.sleep(off_ms)

    def fade(self, from_hex, to_hex, duration_ms, steps=20, which="both"):
        a, b = _parse(from_hex), _parse(to_hex)
        steps = max(1, int(steps))
        dt = max(0, duration_ms) / float(steps)
        for i in range(steps + 1):
            self._set(_lerp(a, b, i / float(steps)), which)
            if i < steps:
                self.sleep(dt)

    def rainbow(self, speed_ms=20, cycles=1, split=True):
        """One (or more) full hue cycles. speed_ms = delay per 4° hue step."""
        for _ in range(max(1, int(cycles))):
            for h in range(0, 360, 4):
                self._check()
                self._top = _hsv(h)
                self._bottom = _hsv(h + 180) if split else self._top
                _bridge.setColors(self._top, self._bottom)
                self.sleep(speed_ms)

    def random_color(self, saturation=1.0):
        return "#%06X" % _hsv(random.random() * 360, saturation, 1.0)

    def is_running(self):
        return (not _stop) and bool(_bridge.isRunning())


ring = Ring()


class _Writer:
    def __init__(self, is_err):
        self.is_err = is_err
        self.buf = ""

    def write(self, s):
        s = str(s)
        self.buf += s
        while "\n" in self.buf:
            line, self.buf = self.buf.split("\n", 1)
            _bridge.log(line, self.is_err)
        return len(s)

    def flush(self):
        if self.buf:
            _bridge.log(self.buf, self.is_err)
            self.buf = ""


class _TimeShim:
    """`time` inside scripts: time.sleep() becomes cancellable."""

    def __getattr__(self, name):
        return getattr(time, name)

    @staticmethod
    def sleep(seconds):
        ring.sleep(float(seconds) * 1000.0)


def _tracer(frame, event, arg):
    if _stop:
        raise ScriptStopped()
    return _tracer


def request_stop():
    global _stop
    _stop = True


def check_syntax(code):
    """Returns '' if OK, else 'Line N: message'."""
    try:
        compile(code, "<script>", "exec")
        return ""
    except SyntaxError as e:
        return "Line %s: SyntaxError: %s" % (e.lineno, e.msg)


def run_script(code, bridge):
    global _stop, _bridge
    _stop = False
    _bridge = bridge
    ring._top = ring._bottom = 0
    old_out, old_err = sys.stdout, sys.stderr
    sys.stdout, sys.stderr = _Writer(False), _Writer(True)
    env = {
        "__name__": "__main__",
        "ring": ring,
        "math": math,
        "random": random,
        "time": _TimeShim(),
        "colorsys": colorsys,
    }
    try:
        compiled = compile(code, "<script>", "exec")
        sys.settrace(_tracer)
        exec(compiled, env)
        return "ok"
    except ScriptStopped:
        return "stopped"
    except SyntaxError as e:
        bridge.log("Line %s: SyntaxError: %s" % (e.lineno, e.msg), True)
        if e.text:
            bridge.log("    " + e.text.rstrip(), True)
        return "error"
    except SystemExit:
        return "ok"
    except BaseException as e:  # noqa: BLE001 – report everything, never crash the app
        line = None
        for fr in traceback.extract_tb(e.__traceback__):
            if fr.filename == "<script>":
                line = fr.lineno
        bridge.log("Line %s: %s: %s" % (line if line else "?", type(e).__name__, e), True)
        return "error"
    finally:
        sys.settrace(None)
        try:
            sys.stdout.flush()
            sys.stderr.flush()
        except Exception:
            pass
        sys.stdout, sys.stderr = old_out, old_err
