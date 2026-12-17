package com.vidora.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserRulesTest {

    private val list = AdRules.parse(
        sequenceOf(
            "# comment", "0.0.0.0 doubleclick.net", "0.0.0.0 pagead2.googlesyndication.com",
            "127.0.0.1 tracker.example.org", "||adserver.io^", "0.0.0.0 0.0.0.0", "localhost", "",
        )
    )

    @Test fun parsesHostsAndAdblockFormats() {
        assertEquals(setOf("doubleclick.net", "pagead2.googlesyndication.com", "tracker.example.org", "adserver.io"), list)
    }

    @Test fun blocksDomainAndSubdomains() {
        assertTrue(AdRules.isBlocked("doubleclick.net", list))
        assertTrue(AdRules.isBlocked("securepubads.g.doubleclick.net", list))
        assertFalse(AdRules.isBlocked("notdoubleclick.net", list))
        assertFalse(AdRules.isBlocked("youtube.com", list))
    }

    @Test fun neverBlocksThePagesOwnSite() {
        val l = setOf("ads.news.com")
        assertFalse(AdRules.shouldBlock("ads.news.com", "www.news.com", l)) // same site: bait files load
        assertTrue(AdRules.shouldBlock("ads.news.com", "m.blog.org", l))
        assertFalse(AdRules.shouldBlock(null, "m.blog.org", l))
    }

    @Test fun baseDomainHandlesCountryDomains() {
        assertEquals("youtube.com", AdRules.baseDomain("m.youtube.com"))
        assertEquals("bbc.co.uk", AdRules.baseDomain("news.bbc.co.uk"))
        assertEquals("site.com.iq", AdRules.baseDomain("www.site.com.iq"))
        assertEquals("x.com", AdRules.baseDomain("x.com"))
    }

    @Test fun blockedRequestsGetQuietStandIns() {
        val ads = AdRules.stubFor("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js?client=1", null)
        assertEquals("application/javascript", ads.mime)
        assertTrue(String(ads.body).contains("loaded=true"))
        assertTrue(String(AdRules.stubFor("https://securepubads.g.doubleclick.net/tag/js/gpt.js", null).body).contains("googletag"))
        assertEquals("image/gif", AdRules.stubFor("https://ad.io/pixel.gif?x=1", null).mime)
        assertEquals("image/gif", AdRules.stubFor("https://ad.io/p", "image/webp,*/*").mime)
        assertEquals("text/css", AdRules.stubFor("https://ad.io/a.css", null).mime)
        assertEquals("{}", String(AdRules.stubFor("https://ad.io/cfg.json", null).body))
    }

    @Test fun detectsMediaFiles() {
        assertEquals("MP4 video", MediaRules.classify("https://video.fbcdn.net/v/abc_n.mp4?bytestart=0&byteend=999&oh=1", "video.fbcdn.net"))
        assertEquals("Stream (HLS)", MediaRules.classify("https://cdn.site.com/live/index.m3u8", "cdn.site.com"))
        assertEquals("MP4 video", MediaRules.classify("https://v16.tiktokcdn.com/video/tos/x/?mime_type=video_mp4", "v16.tiktokcdn.com"))
        assertNull(MediaRules.classify("https://rr1---sn.googlevideo.com/videoplayback?mime=video%2Fmp4", "rr1---sn.googlevideo.com"))
        assertNull(MediaRules.classify("https://site.com/app.js", "site.com"))
    }

    @Test fun dropsByteRangesSoTheWholeFileDownloads() {
        assertEquals(
            "https://video.fbcdn.net/v/abc_n.mp4?oh=1&oe=2",
            MediaRules.normalize("https://video.fbcdn.net/v/abc_n.mp4?bytestart=0&oh=1&byteend=999&oe=2"),
        )
        assertEquals("https://a.com/v.mp4", MediaRules.normalize("https://a.com/v.mp4?bytestart=1"))
    }

    @Test fun cookieFileIsNetscapeFormatAndSkipsYouTube() {
        val txt = CookieFile.build(
            linkedMapOf(
                "www.instagram.com" to "sessionid=abc%3D1; csrftoken=x=y",
                "m.youtube.com" to "SID=secret",
                "i.instagram.com" to "sessionid=dup",
            ),
            nowSec = 1_000,
        )
        val lines = txt.trim().lines()
        assertEquals("# Netscape HTTP Cookie File", lines[0])
        assertEquals(".instagram.com\tTRUE\t/\tTRUE\t31537000\tsessionid\tabc%3D1", lines[1])
        assertEquals(".instagram.com\tTRUE\t/\tTRUE\t31537000\tcsrftoken\tx=y", lines[2])
        assertEquals(3, lines.size) // no YouTube cookies, no duplicate sessionid
    }
}
