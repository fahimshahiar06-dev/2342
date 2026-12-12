package com.ringlight.studio.script

import com.ringlight.studio.core.ScriptLanguage

data class ScriptTemplate(val name: String, val language: ScriptLanguage, val code: String)

object ScriptTemplates {
    val all = listOf(
        ScriptTemplate("Police Custom", ScriptLanguage.PYTHON, """
# Police Custom — red double-flash on the top ring, blue on the bottom
RED = "#FF0022"
BLUE = "#0040FF"
FLASH = 70     # ms on
GAP = 60       # ms between the two flashes

while ring.is_running():
    for _ in range(2):
        ring.hex(RED, which="top")
        ring.sleep(FLASH)
        ring.off()
        ring.sleep(GAP)
    ring.sleep(120)
    for _ in range(2):
        ring.hex(BLUE, which="bottom")
        ring.sleep(FLASH)
        ring.off()
        ring.sleep(GAP)
    ring.sleep(120)
""".trimIndent()),

        ScriptTemplate("Heartbeat", ScriptLanguage.PYTHON, """
# Heartbeat — lub-dub with a soft tail
BPM = 66
beat = 60000 / BPM

while ring.is_running():
    ring.fade("#1A0004", "#FF0033", 90, steps=6)
    ring.fade("#FF0033", "#1A0004", 150, steps=8)
    ring.sleep(70)
    ring.fade("#1A0004", "#FF1744", 80, steps=6)
    ring.fade("#FF1744", "#000000", 400, steps=14)
    ring.sleep(max(0, beat - 790))
""".trimIndent()),

        ScriptTemplate("Cyber Glitch", ScriptLanguage.PYTHON, """
# Cyber Glitch — neon base with random digital glitches
import random

NEON = ["#FF00AA", "#00F0FF", "#7A00FF"]
print("Glitching… press Stop to end")

while ring.is_running():
    base = random.choice(NEON)
    ring.hex(base)
    ring.sleep(random.randint(250, 900))
    if random.random() < 0.6:
        for _ in range(random.randint(2, 5)):
            ring.set(random.choice(NEON), "#FFFFFF")
            ring.sleep(random.randint(20, 60))
            ring.off()
            ring.sleep(random.randint(15, 45))
""".trimIndent()),

        ScriptTemplate("Rainbow Wave", ScriptLanguage.PYTHON, """
# Rainbow Wave — the two rings chase each other around the hue wheel
hue = 0
while ring.is_running():
    ring.hsv(hue, which="top")
    ring.hsv(hue + 60, which="bottom")
    hue = (hue + 3) % 360
    ring.sleep(25)
""".trimIndent()),

        ScriptTemplate("Easy: Traffic Light", ScriptLanguage.EASY, """
# Easy-Code: no Python needed!
say Traffic light demo
forever
  color green
  wait 2s
  color amber
  wait 0.8s
  color red
  wait 2s
  flash red 80 80 3
end
""".trimIndent()),
    )

    val SNIPPETS = listOf(
        "ring.hex(\"#FF0055\")",
        "ring.sleep(100)",
        "ring.fade(\"#FF0000\", \"#0000FF\", 1000)",
        "ring.flash(\"#FFFFFF\", 80, 80, 3)",
        "while ring.is_running():\n    ",
        "ring.off()",
        "ring.rainbow(20)",
        "ring.color(255, 0, 80)",
        "ring.hsv(200)",
        "print(\"hello\")",
    )

    val EASY_SNIPPETS = listOf("color red", "wait 500", "fade red blue 1000", "flash white 80 80 3", "repeat 3\n  \nend", "forever\n  \nend", "off", "rainbow 20", "random", "say hello")
}
