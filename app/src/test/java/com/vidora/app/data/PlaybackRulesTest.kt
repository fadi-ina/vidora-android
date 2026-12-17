package com.vidora.app.data

import com.vidora.app.engine.Commands
import com.vidora.app.engine.MediaKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRulesTest {
    @Test fun resumePositionIsKeptOnlyMidVideo() {
        val hour = 3_600_000L
        assertTrue(PlaybackPositions.shouldForget(2_000, hour))          // barely started
        assertFalse(PlaybackPositions.shouldForget(754_000, hour))       // 12:34 in: keep
        assertTrue(PlaybackPositions.shouldForget(hour - 30_000, hour))  // credits: done
    }

    @Test fun everyVideoIsWrittenAsASeekableMp4() {
        val args = Commands.downloadArgs(MediaKind.VIDEO, 720, "/o")
        assertTrue("--embed-metadata" to null in args)
        assertTrue("--postprocessor-args" to "Metadata:-movflags +faststart" in args)
        val audio = Commands.downloadArgs(MediaKind.AUDIO, 192, "/o")
        assertFalse(audio.any { it.second == "Metadata:-movflags +faststart" })
    }

    @Test fun fastLookupUsesNoUnknownClient() {
        // 1.4.0 used "android_sdkless", which yt-dlp 2026.12.12 skips as unsupported.
        assertFalse("player_client" in Commands.YOUTUBE_NOJS_INFO)
        assertTrue("player_skip=webpage,configs" in Commands.YOUTUBE_NOJS_INFO)
    }
}
