package com.onevideog.editor.editor

import com.onevideog.editor.data.AudioClipItem
import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import com.onevideog.editor.ui.editor.TRACK_AUDIO
import com.onevideog.editor.ui.editor.TRACK_IMAGE
import com.onevideog.editor.ui.editor.TRACK_OVERLAY_ROW_DP
import com.onevideog.editor.ui.editor.TRACK_TEXT
import com.onevideog.editor.ui.editor.TRACK_VIDEO
import com.onevideog.editor.ui.editor.TRACK_VIDEO_ROW_DP
import com.onevideog.editor.ui.editor.TRACK_AUDIO_ROW_DP
import com.onevideog.editor.ui.editor.timelineTrackHeads
import com.onevideog.editor.ui.editor.visibleTrackNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.0 (interface): the CANONICAL track names of the timeline headers.
 * v0.12.1 (RONDA 4, PONTO 3 — «alinhar os nomes VID/TEX/IMA/SOM com as
 * pistas»): the names are VID/SOM/TEX/IMA and their ORDER follows the BODY's
 * draw order (video → audio lanes → text lanes → image lanes), so every
 * label sits next to the rows it names. The [timelineTrackHeads] heights are
 * asserted 1:1 against the body row heights (same packers, same cap).
 */
class TimelineTrackNamesTest {

    private fun project(
        clips: Int = 0,
        textOverlays: Int = 0,
        imageOverlays: Int = 0,
        audio: Int = 0,
    ) = OvgProject(
        id = "p1",
        name = "p",
        clips = List(clips) {
            Clip(id = "c$it", uri = "u", displayName = "c", sourceDurationMs = 1000)
        },
        overlays = List(textOverlays) {
            OverlayItem(
                id = "t$it", kind = OverlayKind.TEXT, text = "x",
                startMs = 0, endMs = 1_000,
            )
        } + List(imageOverlays) {
            OverlayItem(
                id = "i$it", kind = OverlayKind.IMAGE, uri = "u",
                startMs = 0, endMs = 1_000,
            )
        },
        audioClips = List(audio) {
            // A VALID playback window like the app's import creates
            // (trimEnd = source duration) — the packer skips zero windows.
            AudioClipItem(
                id = "a$it", uri = "u", displayName = "a", sourceDurationMs = 1000,
                trimStartMs = 0, trimEndMs = 1000,
            )
        },
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
    )

    @Test
    fun `sem projecto so a pista VID`() {
        assertEquals(listOf(TRACK_VIDEO), visibleTrackNames(null))
    }

    @Test
    fun `video apenas - so VID`() {
        assertEquals(listOf(TRACK_VIDEO), visibleTrackNames(project(clips = 2)))
    }

    @Test
    fun `texto adiciona TEX`() {
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_TEXT),
            visibleTrackNames(project(clips = 1, textOverlays = 1)),
        )
    }

    @Test
    fun `imagem adiciona IMA`() {
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_IMAGE),
            visibleTrackNames(project(clips = 1, imageOverlays = 1)),
        )
    }

    @Test
    fun `som adiciona SOM`() {
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_AUDIO),
            visibleTrackNames(project(clips = 1, audio = 1)),
        )
    }

    @Test
    fun `projecto completo - a ordem e a do CORPO — video audio texto imagem`() {
        // v0.12.1 (PONTO 3): the body draws video → audio lanes → text lanes
        // → image lanes; the header now lists the SAME order (the old order
        // VIDEO/TEXT/IMAGE/SOM put TEX/IMA over the audio rows and SOM over
        // the overlay rows).
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_AUDIO, TRACK_TEXT, TRACK_IMAGE),
            visibleTrackNames(project(clips = 1, textOverlays = 1, imageOverlays = 1, audio = 1)),
        )
    }

    @Test
    fun `os nomes sao o conjunto de 3 letras VID-SOM-TEX-IMA`() {
        assertEquals("VID", TRACK_VIDEO)
        assertEquals("TEX", TRACK_TEXT)
        assertEquals("IMA", TRACK_IMAGE)
        assertEquals("SOM", TRACK_AUDIO)
    }

    @Test
    fun `as alturas das cabecas sao 1-para-1 com as linhas do corpo`() {
        // 2 audio lanes + 1 text lane + 2 image lanes.
        val heads = timelineTrackHeads(
            project(
                clips = 1,
                textOverlays = 1,
                imageOverlays = 2,
                audio = 2,
            ),
        )
        // VID 64dp; SOM 38dp x 2 lanes; TEX 30dp x 1; IMA 30dp x 2.
        assertEquals(
            listOf(
                TRACK_VIDEO to TRACK_VIDEO_ROW_DP,
                TRACK_AUDIO to TRACK_AUDIO_ROW_DP * 2,
                TRACK_TEXT to TRACK_OVERLAY_ROW_DP * 1,
                TRACK_IMAGE to TRACK_OVERLAY_ROW_DP * 2,
            ),
            heads,
        )
    }

    @Test
    fun `o cap de lanes por tipo aplica-se as alturas das cabecas`() {
        // 7 non-overlapping text overlays would pack into 1 lane... use
        // overlapping ones to force 5+ lanes: the header caps at 4 lanes
        // exactly like the body draws (LanePacker.MAX_LANES_DRAWN).
        val manyText = (0..5).map {
            OverlayItem(
                id = "t$it", kind = OverlayKind.TEXT, text = "x",
                startMs = 0, endMs = 1_000,
            )
        }
        val p = project(clips = 1).copy(overlays = manyText)
        val textHeight = timelineTrackHeads(p)
            .first { it.first == TRACK_TEXT }
            .second
        assertEquals(TRACK_OVERLAY_ROW_DP * LanePacker.MAX_LANES_DRAWN, textHeight)
    }

    @Test
    fun `overlays invalidos (janela nula) nao criam cabeca`() {
        // The body draws nothing for a zero-length window (LanePacker skips
        // it) — the header must not show a TEX/IMA row either.
        val invalid = OverlayItem(
            id = "t0", kind = OverlayKind.TEXT, text = "x", startMs = 0, endMs = 0,
        )
        assertEquals(
            listOf(TRACK_VIDEO),
            visibleTrackNames(project(clips = 1).copy(overlays = listOf(invalid))),
        )
    }

    @Test
    fun `o projecto sem projecto tem a cabeca VID com a altura do corpo`() {
        assertEquals(listOf(TRACK_VIDEO to TRACK_VIDEO_ROW_DP), timelineTrackHeads(null))
    }

    @Test
    fun `audio em uma lane unica tem a altura de uma linha`() {
        val heads = timelineTrackHeads(project(clips = 1, audio = 1))
        assertEquals(
            listOf(TRACK_VIDEO to TRACK_VIDEO_ROW_DP, TRACK_AUDIO to TRACK_AUDIO_ROW_DP),
            heads,
        )
        assertTrue(TRACK_VIDEO_ROW_DP > 0f && TRACK_AUDIO_ROW_DP > 0f)
    }
}
