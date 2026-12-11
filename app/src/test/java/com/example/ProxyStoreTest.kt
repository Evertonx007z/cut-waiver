package com.example.render.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ProxyStoreTest {

    @Test
    fun `file names are deterministic and kind-specific`() {
        val dir = Files.createTempDirectory("proxies").toFile()
        val scrub = ProxyStore.fileFor(dir, "asset-1", 30_000L, ProxyStore.Kind.SCRUB)
        val play = ProxyStore.fileFor(dir, "asset-1", 30_000L, ProxyStore.Kind.PLAY, 540)
        val playLow = ProxyStore.fileFor(dir, "asset-1", 30_000L, ProxyStore.Kind.PLAY, 432)
        val seek = ProxyStore.fileFor(dir, "asset-1", 30_000L, ProxyStore.Kind.SEEKABLE)

        assertEquals(scrub.name, ProxyStore.fileFor(dir, "asset-1", 30_000L, ProxyStore.Kind.SCRUB).name)
        assertTrue(scrub.name.endsWith("_s240.mp4"))
        assertTrue(play.name.endsWith("_p540.mp4"))
        assertTrue(playLow.name.endsWith("_p432.mp4"))
        assertTrue(seek.name.endsWith("_seek.mp4"))
        // Different assets/durations must not collide.
        assertFalse(scrub.name == ProxyStore.fileFor(dir, "asset-2", 30_000L, ProxyStore.Kind.SCRUB).name)
        assertFalse(scrub.name == ProxyStore.fileFor(dir, "asset-1", 31_000L, ProxyStore.Kind.SCRUB).name)
    }

    @Test
    fun `existing returns only finished non-empty files`() {
        val dir = Files.createTempDirectory("proxies").toFile()
        val play = ProxyStore.fileFor(dir, "a", 1000L, ProxyStore.Kind.PLAY)
        assertNull(ProxyStore.existing(dir, "a", 1000L, ProxyStore.Kind.PLAY))

        play.writeBytes(ByteArray(0))
        assertNull("empty file is not a finished proxy", ProxyStore.existing(dir, "a", 1000L, ProxyStore.Kind.PLAY))

        play.writeBytes(ByteArray(16))
        assertEquals(play, ProxyStore.existing(dir, "a", 1000L, ProxyStore.Kind.PLAY))

        // A .tmp sibling is never returned.
        val tmp = ProxyStore.tmpFor(play)
        tmp.writeBytes(ByteArray(16))
        assertEquals(play, ProxyStore.existing(dir, "a", 1000L, ProxyStore.Kind.PLAY))
    }

    @Test
    fun `output size never upscales and stays even`() {
        // 4K source -> scrub 240 short side.
        val (sw, sh) = ProxyStore.outputSize(3840, 2160, ProxyStore.Kind.SCRUB, 540)
        assertEquals(426, sw)
        assertEquals(240, sh)
        // Already smaller than target: unchanged (but evened).
        val (pw, ph) = ProxyStore.outputSize(640, 360, ProxyStore.Kind.PLAY, 540)
        assertEquals(640, pw)
        assertEquals(360, ph)
        // Odd dimensions are evened down.
        val (ow, oh) = ProxyStore.outputSize(1919, 1079, ProxyStore.Kind.PLAY, 540)
        assertEquals(ow % 2, 0)
        assertEquals(oh % 2, 0)
        assertTrue(ow <= 1919 && oh <= 1079)
        // Portrait: short side is width.
        val (vw, vh) = ProxyStore.outputSize(1080, 1920, ProxyStore.Kind.SCRUB, 540)
        assertEquals(240, vw)
        assertEquals(426, vh)
        // SEEKABLE keeps source geometry.
        assertEquals(1920 to 1080, ProxyStore.outputSize(1920, 1080, ProxyStore.Kind.SEEKABLE, 540))
    }

    @Test
    fun `cleanup deletes orphans and stale revisions but keeps live proxies and temps`() {
        val dir = Files.createTempDirectory("proxies").toFile()
        val live = ProxyStore.fileFor(dir, "live", 5000L, ProxyStore.Kind.PLAY)
        val liveScrub = ProxyStore.fileFor(dir, "live", 5000L, ProxyStore.Kind.SCRUB)
        val orphan = ProxyStore.fileFor(dir, "gone", 5000L, ProxyStore.Kind.PLAY)
        val stale = File(dir, "12345_5000000_r99_s240.mp4") // old revision naming
        val tmp = ProxyStore.tmpFor(live)
        listOf(live, liveScrub, orphan, stale, tmp).forEach { it.writeBytes(ByteArray(8)) }

        ProxyStore.cleanupOrphans(dir, setOf("live"), mapOf("live" to 5000L))

        assertTrue("live play proxy kept", live.exists())
        assertTrue("live scrub proxy kept", liveScrub.exists())
        assertTrue("in-flight tmp kept", tmp.exists())
        assertFalse("orphan deleted", orphan.exists())
        assertFalse("stale revision deleted", stale.exists())
    }

    @Test
    fun `deleteFor removes all kinds and temps of an asset only`() {
        val dir = Files.createTempDirectory("proxies").toFile()
        val a1 = ProxyStore.fileFor(dir, "a1", 1000L, ProxyStore.Kind.PLAY)
        val a2 = ProxyStore.fileFor(dir, "a2", 1000L, ProxyStore.Kind.PLAY)
        val a1Tmp = ProxyStore.tmpFor(ProxyStore.fileFor(dir, "a1", 1000L, ProxyStore.Kind.SCRUB))
        listOf(a1, a2, a1Tmp).forEach { it.writeBytes(ByteArray(8)) }

        ProxyStore.deleteFor(dir, "a1", 1000L)

        assertFalse(a1.exists())
        assertFalse(a1Tmp.exists())
        assertTrue("other asset untouched", a2.exists())
    }
}
