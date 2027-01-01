package com.onevideog.editor.editor

import com.onevideog.editor.data.AudioClipItem
import com.onevideog.editor.data.Clip
import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.data.OverlayItem
import com.onevideog.editor.data.OverlayKind
import com.onevideog.editor.ui.editor.TRACK_AUDIO
import com.onevideog.editor.ui.editor.TRACK_IMAGE
import com.onevideog.editor.ui.editor.TRACK_TEXT
import com.onevideog.editor.ui.editor.TRACK_VIDEO
import com.onevideog.editor.ui.editor.visibleTrackNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.12.0 (interface): the CANONICAL track names of the timeline headers.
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
            OverlayItem(id = "t$it", kind = OverlayKind.TEXT, text = "x")
        } + List(imageOverlays) {
            OverlayItem(id = "i$it", kind = OverlayKind.IMAGE, uri = "u")
        },
        audioClips = List(audio) {
            AudioClipItem(id = "a$it", uri = "u", displayName = "a", sourceDurationMs = 1000)
        },
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
    )

    @Test
    fun `sem projecto so a pista VIDEO`() {
        assertEquals(listOf(TRACK_VIDEO), visibleTrackNames(null))
    }

    @Test
    fun `video apenas - so VIDEO`() {
        assertEquals(listOf(TRACK_VIDEO), visibleTrackNames(project(clips = 2)))
    }

    @Test
    fun `texto adiciona TXT`() {
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_TEXT),
            visibleTrackNames(project(clips = 1, textOverlays = 1)),
        )
    }

    @Test
    fun `imagem adiciona IMAGEM`() {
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
    fun `projecto completo - as quatro pela ordem canonica`() {
        assertEquals(
            listOf(TRACK_VIDEO, TRACK_TEXT, TRACK_IMAGE, TRACK_AUDIO),
            visibleTrackNames(project(clips = 1, textOverlays = 1, imageOverlays = 1, audio = 1)),
        )
    }

    @Test
    fun `a pista VIDEO e constante`() {
        assertEquals("VIDEO", TRACK_VIDEO)
        assertEquals("TEXT", TRACK_TEXT)
        assertEquals("IMAGEM", TRACK_IMAGE)
        assertEquals("SOM", TRACK_AUDIO)
        assertTrue(TRACK_VIDEO.isNotEmpty())
    }
}
