package com.vidora.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookupCommandTest {

    @Test fun noJavaScriptSwitchComesAfterTheLibrarysQuickJsOption() {
        val req = Engine.infoRequest("https://www.youtube.com/watch?v=x", Engine.InfoMode.NO_JS, Commands.Extras(), false)
        // What youtubedl-android does inside execute():
        req.addOption("--js-runtimes", "quickjs:/data/app/lib/libqjs.so")
        val cmd = req.buildCommand()
        val lastJs = cmd.lastIndexOf("--js-runtimes")
        val noJs = cmd.indexOf("--no-js-runtimes")
        assertTrue("command: $cmd", noJs > lastJs)
        assertTrue(cmd.contains(Commands.YOUTUBE_NOJS_INFO))
    }

    @Test fun otherModesKeepJavaScript() {
        val cmd = Engine.infoRequest("https://www.youtube.com/watch?v=x", Engine.InfoMode.FAST, Commands.Extras(), false).buildCommand()
        assertFalse("--no-js-runtimes" in cmd)
        assertTrue(cmd.contains(Commands.YOUTUBE_FAST_INFO))
    }

    @Test fun recognisesVideoPagesForPreloading() {
        assertTrue(Commands.looksLikeSingleVideo("https://m.youtube.com/watch?v=abc"))
        assertTrue(Commands.looksLikeSingleVideo("https://www.youtube.com/shorts/abc"))
        assertTrue(Commands.looksLikeSingleVideo("https://www.instagram.com/reel/abc/"))
        assertTrue(Commands.looksLikeSingleVideo("https://vimeo.com/76979871"))
        assertFalse(Commands.looksLikeSingleVideo("https://m.youtube.com/"))
        assertFalse(Commands.looksLikeSingleVideo("https://www.instagram.com/"))
        assertEquals(true, Commands.looksLikeSingleVideo("https://x.com/user/status/123"))
    }
}
