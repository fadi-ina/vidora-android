package com.vidora.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure logic tests; fixtures are real yt-dlp output captured 2026-12-17. */
class EngineLogicTest {

    private fun fixture(name: String) =
        javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun videoFormatCapsHeightAndPrefersMp4() {
        val f = Commands.videoFormat(720)
        assertEquals("bv*[height<=720][ext=mp4]+ba[ext=m4a]/b[height<=720][ext=mp4]/bv*[height<=720]+ba/b[height<=720]/b", f)
        assertEquals("bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b/b", Commands.videoFormat(null))
    }

    @Test fun audioArgsConvertToMp3AtChosenBitrate() {
        val args = Commands.downloadArgs(MediaKind.AUDIO, 320, "/out").toMap()
        assertTrue("-x" in args)
        assertEquals("mp3", args["--audio-format"])
        assertEquals("320K", args["--audio-quality"])
        assertEquals("/out/%(title).100B.%(ext)s", args["-o"])
    }

    @Test fun videoArgsMergeToMp4() {
        val args = Commands.downloadArgs(MediaKind.VIDEO, 1080, "/out").toMap()
        assertEquals("mp4", args["--merge-output-format"])
        assertTrue(args["-f"]!!.contains("height<=1080"))
        assertTrue("--no-playlist" in args)
    }

    @Test fun urlDetection() {
        assertTrue(Commands.looksLikeUrl("https://youtu.be/abc"))
        assertTrue(Commands.looksLikeUrl("www.tiktok.com/@a/video/1"))
        assertFalse(Commands.looksLikeUrl("funny cats"))
        assertEquals("https://vimeo.com/1", Commands.normalizeUrl("vimeo.com/1"))
        assertEquals("https://youtu.be/xyz", Commands.extractUrl("Watch this! https://youtu.be/xyz."))
        assertNull(Commands.extractUrl("no link here"))
    }

    @Test fun parsesSearchResults() {
        val items = Parsers.parseSearch(fixture("search.json"))
        assertEquals(5, items.size)
        val first = items.first()
        assertTrue(first.url.startsWith("https://www.youtube.com/watch?v="))
        assertTrue(first.title.isNotEmpty())
        assertTrue(first.thumbnail.startsWith("https://"))
        assertTrue(items.all { it.durationSec > 0 })
    }

    @Test fun parsesInfoQualitiesAndSizes() {
        val info = Parsers.parseInfo(fixture("info.json"), "https://www.youtube.com/watch?v=jNQXAC9IVRw")
        assertEquals("Me at the zoo", info.title)
        assertEquals(19L, info.durationSec)
        assertEquals(listOf(240, 144), info.videoOptions.map { it.height })
        // 240p: largest MP4 video stream (433,081) + largest M4A audio (309,288).
        assertEquals(433_081L + 309_288L, info.videoOptions.first().approxBytes)
        assertFalse(info.isLive)
    }

    @Test fun browserExtrasAddCookiesRefererAndFixedName() {
        val args = Commands.downloadArgs(
            MediaKind.VIDEO, null, "/out",
            Commands.Extras(cookiesPath = "/c.txt", referer = "https://site.com/p", userAgent = "UA", outName = "My: video/100%"),
        )
        val m = args.toMap()
        assertEquals("/c.txt", m["--cookies"])
        assertEquals("Referer:https://site.com/p", m["--add-header"])
        assertEquals("UA", m["--user-agent"])
        assertEquals("/out/My video 100%%.%(ext)s", m["-o"])
    }

    @Test(expected = Parsers.NotSingleVideo::class)
    fun feedPagesAreReportedAsNotOneVideo() {
        Parsers.parseInfo("""{"_type":"playlist","title":"Home","entries":[{"id":"a"}]}""", "https://m.youtube.com/")
    }

    @Test fun mp3SizeEstimate() {
        assertEquals(4_800_000L, Parsers.mp3Bytes(200, 192))
    }
}
