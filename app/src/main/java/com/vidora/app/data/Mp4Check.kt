package com.vidora.app.data

/**
 * Looks at a video file's structure (box headers only, no full read) to tell whether
 * players can jump around in it. Pure logic, unit-tested with real small files.
 */
object Mp4Check {
    enum class Problem {
        /** Index (moov) is fine and at the front. */
        NONE,
        /** "Fragmented" MP4 from a website: many players can't skip through it. */
        FRAGMENTED,
        /** Index is at the end of the file: some players restart when you jump. */
        INDEX_AT_END,
        /** Not an MP4 at all (an MPEG-TS stream saved as .mp4). */
        NOT_MP4,
        /** No index found. */
        NO_INDEX,
    }

    /** [readAt] returns up to [len] bytes at [offset], or fewer/none at the end of the file. */
    fun inspect(fileSize: Long, readAt: (offset: Long, len: Int) -> ByteArray): Problem {
        val first = readAt(0, 192)
        if (first.size >= 189 && first[0] == 0x47.toByte() && first[188] == 0x47.toByte()) return Problem.NOT_MP4
        var pos = 0L
        var sawMoov = false
        var sawMdat = false
        var steps = 0
        while (pos + 8 <= fileSize && steps++ < 10_000) {
            val h = readAt(pos, 16)
            if (h.size < 8) break
            var size = u32(h, 0)
            val type = String(h, 4, 4, Charsets.ISO_8859_1)
            if (size == 1L && h.size >= 16) size = u64(h, 8)
            else if (size == 0L) size = fileSize - pos
            if (size < 8 || !type.all { it.code in 32..126 }) return if (steps == 1) Problem.NOT_MP4 else Problem.NO_INDEX
            when (type) {
                "moof" -> return Problem.FRAGMENTED
                "moov" -> { sawMoov = true; if (sawMdat) return Problem.INDEX_AT_END }
                "mdat" -> sawMdat = true
            }
            pos += size
        }
        return when {
            sawMoov -> Problem.NONE
            steps <= 1 -> Problem.NOT_MP4
            else -> Problem.NO_INDEX
        }
    }

    fun needsRepair(p: Problem) = p != Problem.NONE

    private fun u32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFF) shl 24) or ((b[o + 1].toLong() and 0xFF) shl 16) or
            ((b[o + 2].toLong() and 0xFF) shl 8) or (b[o + 3].toLong() and 0xFF)

    private fun u64(b: ByteArray, o: Int): Long = (u32(b, o) shl 32) or u32(b, o + 4)
}
