package com.vidora.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Real 2-second files made with ffmpeg: normal, fragmented, index-at-end, TS saved as .mp4. */
class Mp4CheckTest {
    private fun check(name: String): Mp4Check.Problem =
        VideoRepair.inspectFile(File(javaClass.classLoader!!.getResource("mp4/$name")!!.toURI()))

    @Test fun normalFileIsFine() = assertEquals(Mp4Check.Problem.NONE, check("normal.mp4"))
    @Test fun fragmentedFileIsFound() = assertEquals(Mp4Check.Problem.FRAGMENTED, check("fragmented.mp4"))
    @Test fun indexAtEndIsFound() = assertEquals(Mp4Check.Problem.INDEX_AT_END, check("index_at_end.mp4"))
    @Test fun streamSavedAsMp4IsFound() = assertEquals(Mp4Check.Problem.NOT_MP4, check("stream_ts_named.mp4"))
}
