package com.onevideog.editor

import com.onevideog.editor.diag.DiagRegistryReplay
import com.onevideog.editor.diag.OpRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * v0.10.0 (BUG D — cosmetic): the op registry used to mark
 * VIDEO_IMPORT/AUDIO_IMPORT operations with kind=image-import (the
 * subsystem is "import" for all three families). The op id PREFIX is the
 * durable discriminator; the mapping lives ONCE in [OpRegistry.kindFor] and
 * is shared by the live logger and the restart replay.
 */
class OpRegistryKindTest {

    @Test
    fun `video import op ids map to kind video-import`() {
        assertEquals(OpRegistry.KIND_VIDEO_IMPORT, OpRegistry.kindFor("import", "vid-3f2a10b9"))
    }

    @Test
    fun `audio import op ids map to kind audio-import`() {
        assertEquals(OpRegistry.KIND_AUDIO_IMPORT, OpRegistry.kindFor("import", "aud-00010203"))
    }

    @Test
    fun `image import op ids stay kind image-import`() {
        assertEquals(OpRegistry.KIND_IMAGE_IMPORT, OpRegistry.kindFor("import", "img-bbbb"))
        // No op id -> the v0.2.x-era default, unchanged.
        assertEquals(OpRegistry.KIND_IMAGE_IMPORT, OpRegistry.kindFor("import", null))
    }

    @Test
    fun `export and other subsystems are unchanged`() {
        assertEquals(OpRegistry.KIND_EXPORT, OpRegistry.kindFor("export", "exp-af181dbf"))
        assertEquals("playback", OpRegistry.kindFor("playback", "pvw-d3c53b2f"))
        assertEquals("preview", OpRegistry.kindFor("preview", null))
    }

    @Test
    fun `restart replay rebuilds a vid op with kind video-import`() {
        val registry = OpRegistry()
        DiagRegistryReplay.replay(
            listOf(
                "2026-10-20 09:00:00.000 | INFO | import | URI_META | op=vid-aaaa | k=v | importing video",
                "2026-10-20 09:00:01.000 | INFO | import | BOUNDS | op=aud-bbbb | k=v | importing audio",
            ),
            registry,
        )
        assertEquals(OpRegistry.KIND_VIDEO_IMPORT, registry.find("vid-aaaa")?.kind)
        assertEquals(OpRegistry.KIND_AUDIO_IMPORT, registry.find("aud-bbbb")?.kind)
    }
}
