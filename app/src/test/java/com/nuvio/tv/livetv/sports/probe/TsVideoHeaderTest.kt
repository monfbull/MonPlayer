package com.nuvio.tv.livetv.sports.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TsVideoHeaderTest {
    private fun bytes(hex: String) = hex.split(' ').filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()

    /** A 1920x1080 H.264 sequence header as x264 writes it, with timing for 30 frames a second. */
    private val sps = bytes("67 64 00 28 ac d9 40 78 02 27 e5 c0 44 00 00 03 00 04 00 00 03 00 f0 3c 60 c6 58")

    private fun packet(pid: Int, start: Boolean, payload: ByteArray): ByteArray {
        val out = ByteArray(188) { 0xFF.toByte() }
        out[0] = 0x47
        out[1] = ((if (start) 0x40 else 0) or (pid shr 8)).toByte()
        out[2] = (pid and 0xFF).toByte()
        out[3] = 0x10
        payload.copyInto(out, 4, 0, minOf(payload.size, 184))
        return out
    }

    private val pat = packet(0, true, bytes("00 00 b0 0d 00 01 c1 00 00 00 01 e1 00 00 00 00 00"))
    private val pmt = packet(0x100, true, bytes("00 02 b0 12 00 01 c1 00 00 e1 01 f0 00 1b e1 01 f0 00 00 00 00 00"))
    private fun video(es: ByteArray) = packet(0x101, true, bytes("00 00 01 e0 00 00 80 80 05 21 00 01 00 01") + es)

    private val stream = pat + pmt + video(bytes("00 00 01 09 f0 00 00 01") + sps + bytes("00 00 01 68 ee 3c 80 00 00 01 65 88"))

    @Test
    fun `sequence header gives the size and frame rate`() {
        val header = parseH264Sps(sps)
        assertEquals(1920 to 1080, header.width to header.height)
        assertEquals(30f, header.frameRate, 0.01f)
    }

    @Test
    fun `picture size is found in the first packets of a stream`() {
        val found = TsVideoSniffer().feed(stream)
        assertEquals(TsVideoHeader(1920, 1080, "h264", 30f), found)
    }

    @Test
    fun `it works whatever sizes the data arrives in and after junk at the start`() {
        val sniffer = TsVideoSniffer()
        val data = ByteArray(37) { 0x11 } + stream
        var found: TsVideoHeader? = null
        for (piece in data.toList().chunked(50)) found = sniffer.feed(piece.toByteArray()) ?: found
        assertEquals(1920 to 1080, found?.let { it.width to it.height })
    }

    @Test
    fun `picture data before the header is skipped without being kept`() {
        val filler = (1..400).map { packet(0x101, false, ByteArray(184) { 0x55 }) }.reduce { a, b -> a + b }
        val sniffer = TsVideoSniffer()
        assertNull(sniffer.feed(pat + pmt + video(bytes("00 00 01 65 88")) + filler))
        assertEquals(1080, sniffer.feed(video(bytes("00 00 01") + sps + bytes("00 00 01 68")))?.height)
    }

    @Test
    fun `something that is not a TS stream is never mistaken for one`() {
        val sniffer = TsVideoSniffer()
        assertNull(sniffer.feed("#EXTM3U\n#EXT-X-VERSION:3\n".repeat(500).toByteArray()))
        assertEquals(0, sniffer.packets)
    }
}
