package com.vidora.app.browser

import com.vidora.app.engine.Commands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeRulesTest {

    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readBytes()

    @Test fun webPagesAndPhpPagesAreNotMedia() {
        // A real .php page answer captured from the web (HTML).
        assertNull(ProbeRules.sniff("text/html; charset=UTF-8", res("probe/page.php.bin")))
        assertNull(ProbeRules.sniff("application/json", "{\"ok\":1}".toByteArray()))
        assertNull(ProbeRules.sniff(null, "<!DOCTYPE html><html>".toByteArray()))
    }

    @Test fun realMp4AndHlsAreRecognised() {
        assertEquals(MediaType.VIDEO to "mp4", ProbeRules.sniff("video/mp4", res("probe/head.mp4.bin")))
        // Same bytes behind a .php URL with a wrong type are still recognised as video.
        assertEquals(MediaType.VIDEO to "mp4", ProbeRules.sniff("application/octet-stream", res("probe/head.mp4.bin")))
        assertEquals(MediaType.HLS to "m3u8", ProbeRules.sniff("application/vnd.apple.mpegurl", res("probe/master.m3u8")))
        assertEquals(MediaType.AUDIO to "mp3", ProbeRules.sniff("audio/mpeg", "ID3\u0004\u0000".toByteArray()))
    }

    @Test fun hlsMasterAndMediaPlaylists() {
        val master = ProbeRules.parseHls(String(res("probe/master.m3u8")))
        assertTrue(master.isMaster)
        assertEquals(1080, master.maxHeight)
        val media = ProbeRules.parseHls("#EXTM3U\n#EXTINF:10.0,\na.ts\n#EXTINF:9.5,\nb.ts\n")
        assertFalse(media.isMaster)
        assertEquals(19L, media.durationSec)
    }

    @Test fun sizeFromRangeAnswer() {
        assertEquals(1234567L, ProbeRules.totalSize("bytes 0-65535/1234567", 65536, 206))
        assertEquals(5000L, ProbeRules.totalSize(null, 5000, 200))
        assertEquals(0L, ProbeRules.totalSize(null, 65536, 206))
    }

    private fun m(url: String, type: MediaType, size: Long = 0, h: Int = 0, dur: Long = 0) =
        FoundMedia(url, type, "mp4", size, h, dur, "Title", "https://p", null)

    @Test fun filterDropsAdsTinyClipsAndDuplicateStreamParts() {
        val out = ProbeRules.filter(
            listOf(
                m("https://a/tiny.mp4", MediaType.VIDEO, size = 120_000),          // preview / ad pixel video
                m("https://a/main.m3u8", MediaType.HLS, h = 1080),                 // master playlist
                m("https://a/720.m3u8", MediaType.HLS, dur = 1500),                // part of the master
                m("https://ads/preroll.m3u8", MediaType.HLS, dur = 15),            // 15 s ad
                m("https://a/clip.mp4", MediaType.VIDEO, size = 24_000_000),
                m("https://a/clip.mp4", MediaType.VIDEO, size = 24_000_000),       // duplicate
            )
        )
        assertEquals(listOf("https://a/main.m3u8", "https://a/clip.mp4"), out.map { it.url })
    }

    @Test fun shortClipsDroppedOnlyNextToLongerOnes() {
        val out = ProbeRules.filter(listOf(m("https://a/ad.m3u8", MediaType.HLS, dur = 12), m("https://a/film.m3u8", MediaType.HLS, dur = 3600)))
        assertEquals(listOf("https://a/film.m3u8"), out.map { it.url })
        assertEquals(1, ProbeRules.filter(listOf(m("https://a/short.m3u8", MediaType.HLS, dur = 12))).size)
    }

    @Test fun siteRules() {
        assertTrue(Commands.isYouTube("https://m.youtube.com/watch?v=x"))
        assertTrue(Commands.isYouTube("https://youtu.be/x"))
        assertFalse(Commands.isYouTube("https://notyoutube.com/x"))
        assertTrue(Commands.isKnownSite("https://www.instagram.com/reel/abc/"))
        assertFalse(Commands.isKnownSite("https://some-movie-site.net/watch.php?id=5"))
    }
}
