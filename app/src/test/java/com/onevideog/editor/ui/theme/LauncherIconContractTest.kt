package com.onevideog.editor.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.12.2 (RONDA 5, PONTO 7 — «Ícone oficial: a imagem anexada (raposa, fundo
 * preto), sem a redesenhar. Launcher, round, adaptive (zona segura) e
 * monochrome em todas as densidades»).
 *
 * Decodes the generated PNGs on the JVM ([TinyPng] — the Android unit-test
 * classpath has no java.awt) and
 * pins the contract of every density:
 *  - launcher/round icons at exactly 48 dp; adaptive layers at 108 dp;
 *  - the round icon is a CIRCLE (transparent corners, opaque centre) and the
 *    square launcher icon is opaque;
 *  - the adaptive background is the image's own BLACK (opaque);
 *  - the adaptive foreground keeps the fox INSIDE THE SAFE ZONE — every
 *    opaque pixel lies within the central 66 dp circle of the 108 dp canvas;
 *  - the monochrome layer is a white ALPHA mask of the same placement
 *    (transparent outside, white inside).
 */
class LauncherIconContractTest {

    private val densities = listOf(
        "mdpi" to 1f, "hdpi" to 1.5f, "xhdpi" to 2f, "xxhdpi" to 3f, "xxxhdpi" to 4f,
    )

    private fun resRoot(): File = listOf(
        File("src/main/res"), File("app/src/main/res"), File("../app/src/main/res"),
    ).first { it.exists() }

    private fun png(density: String, name: String): TinyPng =
        TinyPng.read(File(resRoot(), "mipmap-$density/$name.png"))

    private fun rgba(img: TinyPng, x: Int, y: Int): IntArray = img.rgba(x, y)

    @Test
    fun `every density has the five icons at the right pixel sizes`() {
        for ((d, scale) in densities) {
            val legacy = (48 * scale).toInt()
            val adaptive = (108 * scale).toInt()
            for (name in listOf("ic_launcher", "ic_launcher_round")) {
                val img = png(d, name)
                assertEquals("$d/$name", legacy, img.width)
                assertEquals("$d/$name", legacy, img.height)
            }
            for (name in listOf("ic_launcher_background", "ic_launcher_foreground", "ic_launcher_monochrome")) {
                val img = png(d, name)
                assertEquals("$d/$name", adaptive, img.width)
                assertEquals("$d/$name", adaptive, img.height)
            }
        }
    }

    @Test
    fun `the square launcher icon is opaque and the round icon is a circle`() {
        for ((d, _) in densities) {
            val square = png(d, "ic_launcher")
            val round = png(d, "ic_launcher_round")
            val w = square.width
            // Square: opaque everywhere, black in the corners (the image's
            // own background), warm orange somewhere in the middle.
            assertEquals(255, rgba(square, 0, 0)[3])
            assertEquals(255, rgba(square, w - 1, w - 1)[3])
            val corner = rgba(square, 0, 0)
            assertTrue("$d corner must be black: ${corner.toList()}", corner[0] < 16 && corner[1] < 16 && corner[2] < 16)
            val centre = rgba(square, w / 2, w / 2)
            assertTrue("$d centre must be warm: ${centre.toList()}", centre[0] > 150 && centre[0] > centre[2])
            // Round: transparent corners, opaque centre.
            assertEquals(0, rgba(round, 0, 0)[3])
            assertEquals(0, rgba(round, w - 1, 0)[3])
            assertEquals(255, rgba(round, w / 2, w / 2)[3])
        }
    }

    @Test
    fun `the adaptive background is the image's own black`() {
        for ((d, _) in densities) {
            val bg = png(d, "ic_launcher_background")
            for ((x, y) in listOf(0 to 0, bg.width - 1 to 0, bg.width / 2 to bg.height / 2)) {
                val p = rgba(bg, x, y)
                assertEquals("$d at ($x,$y)", 0, p[0] + p[1] + p[2])
                assertEquals(255, p[3])
            }
        }
    }

    @Test
    fun `the adaptive foreground keeps the fox inside the safe zone`() {
        for ((d, scale) in densities) {
            val fg = png(d, "ic_launcher_foreground")
            val w = fg.width
            val cx = (w - 1) / 2.0
            val safeRadius = 33.0 * scale      // 66 dp safe zone / 2
            var opaque = 0
            var worst = 0.0
            for (y in 0 until w step 2) {
                for (x in 0 until w step 2) {
                    val p = rgba(fg, x, y)
                    if (p[3] == 255) {
                        opaque++
                        // Only the FOX matters (the image's black margin is
                        // invisible over the black background): a non-black
                        // pixel must sit inside the safe zone.
                        if (p[0] + p[1] + p[2] > 48) {
                            val dist = Math.hypot(x - cx, y - cx)
                            if (dist > worst) worst = dist
                        }
                    }
                }
            }
            assertTrue("$d: the foreground must be opaque somewhere", opaque > 0)
            assertTrue(
                "$d: a fox pixel sits at $worst px from the centre — outside the ${safeRadius} px safe zone",
                worst <= safeRadius + 1.5,
            )
            // The fox reaches close to the safe zone (it is not a dot).
            assertTrue("$d: fox extent $worst is too small", worst >= safeRadius * 0.85)
        }
    }

    @Test
    fun `the monochrome layer is a white alpha mask of the same placement`() {
        for ((d, _) in densities) {
            val mono = png(d, "ic_launcher_monochrome")
            val w = mono.width
            // Outside: fully transparent. Inside: white, opaque.
            assertEquals(0, rgba(mono, 0, 0)[3])
            assertEquals(0, rgba(mono, w - 1, w - 1)[3])
            val centre = rgba(mono, w / 2, w / 2)
            assertEquals(255, centre[0])
            assertEquals(255, centre[1])
            assertEquals(255, centre[2])
            assertTrue(centre[3] > 200)
            // The eye of the fox stays a hole (the official image has a
            // black eye) — some transparent pixel near the head.
            var holes = 0
            for (y in w / 3 until 2 * w / 3 step 2) {
                for (x in w / 3 until 2 * w / 3 step 2) {
                    if (rgba(mono, x, y)[3] == 0) holes++
                }
            }
            assertTrue("$d: the mask must keep the fox's black eye", holes > 0)
        }
    }

    @Test
    fun `the adaptive xml wires the three layers and the background colour is black`() {
        val xml = File(resRoot(), "mipmap-anydpi-v26/ic_launcher.xml").readText()
        assertTrue(xml.contains("""<background android:drawable="@mipmap/ic_launcher_background" />"""))
        assertTrue(xml.contains("""<foreground android:drawable="@mipmap/ic_launcher_foreground" />"""))
        assertTrue(xml.contains("""<monochrome android:drawable="@mipmap/ic_launcher_monochrome" />"""))
        val round = File(resRoot(), "mipmap-anydpi-v26/ic_launcher_round.xml").readText()
        assertTrue(round.contains("ic_launcher_foreground"))
        val colour = File(resRoot(), "values/ic_launcher_background.xml").readText()
        assertTrue(colour.contains("""<color name="ic_launcher_background">#000000</color>"""))
    }
}
