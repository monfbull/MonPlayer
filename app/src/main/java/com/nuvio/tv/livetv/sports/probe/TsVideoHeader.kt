package com.nuvio.tv.livetv.sports.probe

/**
 * A stream's picture size from the first few kilobytes of it: just enough of the MPEG-TS is read
 * to find the video and its header (H.264 or HEVC sequence parameters, MPEG-2 sequence header),
 * and nothing after that. A port of Stream Finder's probe (streamfinder/probe.py). The frame rate
 * comes along when an H.264 header states it; otherwise it's 0 (not known).
 */
internal data class TsVideoHeader(val width: Int, val height: Int, val codec: String, val frameRate: Float = 0f)

internal class TsBitReader(private val data: ByteArray) {
    private var pos = 0

    fun u(n: Int): Int {
        var v = 0
        repeat(n) {
            val byte = pos ushr 3
            if (byte >= data.size) throw IndexOutOfBoundsException("bitstream truncated")
            v = (v shl 1) or ((data[byte].toInt() ushr (7 - (pos and 7))) and 1)
            pos++
        }
        return v
    }

    fun u32(): Long = (u(16).toLong() shl 16) or u(16).toLong()

    fun skip(n: Int) { pos += n }

    fun ue(): Int {
        var zeros = 0
        while (u(1) == 0) {
            zeros++
            if (zeros > 30) throw IllegalArgumentException("invalid exp-golomb code")
        }
        return (1 shl zeros) - 1 + u(zeros)
    }

    fun se(): Int {
        val k = ue()
        return if (k and 1 == 1) (k + 1) / 2 else -(k / 2)
    }
}

/** Remove emulation-prevention bytes (00 00 03 -> 00 00). */
internal fun tsRbsp(payload: ByteArray, from: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream(payload.size)
    var zeros = 0
    for (i in from until payload.size) {
        val b = payload[i].toInt() and 0xFF
        if (zeros >= 2 && b == 3) { zeros = 0; continue }
        out.write(b)
        zeros = if (b == 0) zeros + 1 else 0
    }
    return out.toByteArray()
}

private val H264_HIGH_PROFILES = setOf(100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135)

/** [nal] includes the 1-byte NAL header (type 7). */
internal fun parseH264Sps(nal: ByteArray): TsVideoHeader {
    val r = TsBitReader(tsRbsp(nal, 1))
    val profile = r.u(8)
    r.u(8) // constraint flags
    r.u(8) // level
    r.ue() // sps id
    var chroma = 1
    var separatePlanes = 0
    if (profile in H264_HIGH_PROFILES) {
        chroma = r.ue()
        if (chroma == 3) separatePlanes = r.u(1)
        r.ue() // bit depth luma
        r.ue() // bit depth chroma
        r.u(1) // qpprime bypass
        if (r.u(1) == 1) { // scaling matrix present
            for (i in 0 until if (chroma == 3) 12 else 8) {
                if (r.u(1) == 1) {
                    var last = 8
                    var next = 8
                    repeat(if (i < 6) 16 else 64) {
                        if (next != 0) next = (last + r.se() + 256) % 256
                        last = if (next != 0) next else last
                    }
                }
            }
        }
    }
    r.ue() // log2 max frame num
    when (r.ue()) { // picture order count type
        0 -> r.ue()
        1 -> {
            r.u(1)
            r.se()
            r.se()
            repeat(r.ue()) { r.se() }
        }
    }
    r.ue() // max ref frames
    r.u(1) // gaps allowed
    val widthMbs = r.ue() + 1
    val heightUnits = r.ue() + 1
    val frameMbsOnly = r.u(1)
    if (frameMbsOnly == 0) r.u(1) // mb adaptive frame/field
    r.u(1) // direct 8x8
    var cl = 0
    var cr = 0
    var ct = 0
    var cb = 0
    if (r.u(1) == 1) { cl = r.ue(); cr = r.ue(); ct = r.ue(); cb = r.ue() }
    val cropX: Int
    val cropY: Int
    if (separatePlanes == 1 || chroma == 0) {
        cropX = 1
        cropY = 2 - frameMbsOnly
    } else {
        cropX = if (chroma == 3) 1 else 2
        cropY = (if (chroma == 1) 2 else 1) * (2 - frameMbsOnly)
    }
    val width = widthMbs * 16 - cropX * (cl + cr)
    val height = (2 - frameMbsOnly) * heightUnits * 16 - cropY * (ct + cb)
    // The frame rate, when the header gives timing: optional, and never worth losing the size over.
    val rate = runCatching {
        if (r.u(1) == 0) return@runCatching 0f // no VUI
        if (r.u(1) == 1 && r.u(8) == 255) r.skip(32) // aspect ratio
        if (r.u(1) == 1) r.u(1) // overscan
        if (r.u(1) == 1) { // video signal type
            r.u(4)
            if (r.u(1) == 1) r.skip(24)
        }
        if (r.u(1) == 1) { r.ue(); r.ue() } // chroma location
        if (r.u(1) == 0) return@runCatching 0f // no timing
        val unitsInTick = r.u32()
        val timeScale = r.u32()
        if (unitsInTick <= 0L) 0f else (timeScale.toDouble() / (2.0 * unitsInTick)).toFloat()
    }.getOrDefault(0f)
    return TsVideoHeader(width, height, "h264", rate.takeIf { it in 1f..240f } ?: 0f)
}

/** [nal] includes the 2-byte NAL header (type 33). */
internal fun parseHevcSps(nal: ByteArray): TsVideoHeader {
    val r = TsBitReader(tsRbsp(nal, 2))
    r.u(4) // vps id
    val maxSubLayers = r.u(3)
    r.u(1) // temporal id nesting
    r.skip(88) // general profile space/tier/idc, compatibility and constraint flags
    r.u(8) // general level
    val present = List(maxSubLayers) { r.u(1) to r.u(1) }
    if (maxSubLayers > 0) r.skip(2 * (8 - maxSubLayers))
    for ((profilePresent, levelPresent) in present) {
        if (profilePresent == 1) r.skip(88)
        if (levelPresent == 1) r.skip(8)
    }
    r.ue() // sps id
    val chroma = r.ue()
    if (chroma == 3) r.u(1)
    var width = r.ue()
    var height = r.ue()
    if (r.u(1) == 1) { // conformance window
        val cl = r.ue()
        val cr = r.ue()
        val ct = r.ue()
        val cb = r.ue()
        width -= (if (chroma == 1 || chroma == 2) 2 else 1) * (cl + cr)
        height -= (if (chroma == 1) 2 else 1) * (ct + cb)
    }
    return TsVideoHeader(width, height, "hevc")
}

/** Feed raw TS bytes; gives the video header once it has gone past. */
internal class TsVideoSniffer {
    private var pending = ByteArray(0)
    private val pmtPids = HashSet<Int>()
    private var videoPid = -1
    private var codec: String? = null
    private var es = ByteArray(8 * 1024)
    private var esLen = 0
    /** Where the unit being collected starts (its 00 00 01), or -1 while looking for one. */
    private var unitStart = -1
    private var scanFrom = 0
    var result: TsVideoHeader? = null
        private set
    /** Whole TS packets seen: none after a fair amount of data means it isn't a TS stream. */
    var packets = 0
        private set

    fun feed(data: ByteArray, length: Int = data.size): TsVideoHeader? {
        result?.let { return it }
        val buf = if (pending.isEmpty()) data else pending + data.copyOf(length)
        val n = if (pending.isEmpty()) length else buf.size
        var i = 0
        while (i + PACKET <= n) {
            if (buf[i] != SYNC || (i + PACKET < n && buf[i + PACKET] != SYNC)) { i++; continue } // resync
            packets++
            packet(buf, i)
            i += PACKET
            if (result != null) break
        }
        pending = buf.copyOfRange(i, n)
        return result
    }

    private fun packet(b: ByteArray, at: Int) {
        val pusi = b[at + 1].toInt() and 0x40 != 0
        val pid = ((b[at + 1].toInt() and 0x1F) shl 8) or (b[at + 2].toInt() and 0xFF)
        val afc = (b[at + 3].toInt() ushr 4) and 3
        if (afc and 1 == 0) return
        var off = at + 4
        if (afc and 2 != 0) off += 1 + (b[at + 4].toInt() and 0xFF)
        val end = at + PACKET
        if (off >= end) return
        when {
            pid == 0 -> if (pusi) pat(b, off, end)
            pid in pmtPids && videoPid < 0 -> if (pusi) pmt(b, off, end)
            pid == videoPid -> {
                var from = off
                if (pusi && end - from >= 9 && b[from].toInt() == 0 && b[from + 1].toInt() == 0 && b[from + 2].toInt() == 1) {
                    from += 9 + (b[from + 8].toInt() and 0xFF) // strip the PES header
                }
                if (from < end) { append(b, from, end); scan() }
            }
        }
    }

    private fun pat(b: ByteArray, off: Int, limit: Int) {
        val s = off + 1 + (b[off].toInt() and 0xFF)
        if (limit - s < 8 || b[s].toInt() != 0x00) return
        val end = minOf(s + 3 + (((b[s + 1].toInt() and 0x0F) shl 8) or (b[s + 2].toInt() and 0xFF)) - 4, limit)
        var i = s + 8
        while (i + 4 <= end) {
            val program = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
            if (program != 0) pmtPids += ((b[i + 2].toInt() and 0x1F) shl 8) or (b[i + 3].toInt() and 0xFF)
            i += 4
        }
    }

    private fun pmt(b: ByteArray, off: Int, limit: Int) {
        val s = off + 1 + (b[off].toInt() and 0xFF)
        if (limit - s < 12 || b[s].toInt() != 0x02) return
        val end = minOf(s + 3 + (((b[s + 1].toInt() and 0x0F) shl 8) or (b[s + 2].toInt() and 0xFF)) - 4, limit)
        var i = s + 12 + (((b[s + 10].toInt() and 0x0F) shl 8) or (b[s + 11].toInt() and 0xFF))
        while (i + 5 <= end) {
            val type = b[i].toInt() and 0xFF
            val name = VIDEO_TYPES[type]
            if (name != null) {
                videoPid = ((b[i + 1].toInt() and 0x1F) shl 8) or (b[i + 2].toInt() and 0xFF)
                codec = name
                return
            }
            i += 5 + (((b[i + 3].toInt() and 0x0F) shl 8) or (b[i + 4].toInt() and 0xFF))
        }
    }

    private fun append(b: ByteArray, from: Int, to: Int) {
        val add = to - from
        if (esLen + add > es.size) es = es.copyOf(maxOf(es.size * 2, esLen + add))
        System.arraycopy(b, from, es, esLen, add)
        esLen += add
    }

    private fun startCode(from: Int): Int {
        var i = maxOf(0, from)
        while (i + 3 <= esLen) {
            if (es[i].toInt() == 0 && es[i + 1].toInt() == 0 && es[i + 2].toInt() == 1) return i
            i++
        }
        return -1
    }

    /** Each byte is looked at once: a picture's own data (hundreds of kilobytes) is skipped, not kept. */
    private fun scan() {
        while (true) {
            if (unitStart < 0) {
                val found = startCode(scanFrom)
                if (found < 0) { keepTail(2); return }
                unitStart = found
                scanFrom = found + 3
            }
            val next = startCode(scanFrom)
            if (next < 0) {
                // A header is small. Anything this long is picture data: drop it and look for the next unit.
                if (esLen - unitStart > MAX_HEADER) { unitStart = -1; keepTail(2) } else scanFrom = maxOf(unitStart + 3, esLen - 2)
                compact()
                return
            }
            var stop = next
            while (stop > unitStart + 3 && es[stop - 1].toInt() == 0) stop--
            header(es.copyOfRange(unitStart + 3, stop))?.let { found ->
                if (found.width in 16..8192 && found.height in 16..8192) { result = found; return }
            }
            unitStart = next
            scanFrom = next + 3
        }
    }

    private fun keepTail(n: Int) {
        val keep = minOf(n, esLen)
        System.arraycopy(es, esLen - keep, es, 0, keep)
        esLen = keep
        scanFrom = 0
    }

    private fun compact() {
        if (unitStart <= 0) return
        System.arraycopy(es, unitStart, es, 0, esLen - unitStart)
        esLen -= unitStart
        scanFrom -= unitStart
        unitStart = 0
    }

    private fun header(nal: ByteArray): TsVideoHeader? {
        if (nal.isEmpty()) return null
        val first = nal[0].toInt() and 0xFF
        return try {
            when {
                codec == "h264" && first and 0x1F == 7 -> parseH264Sps(nal)
                codec == "hevc" && nal.size > 2 && (first ushr 1) and 0x3F == 33 -> parseHevcSps(nal)
                codec == "mpeg2" && first == 0xB3 && nal.size >= 4 -> TsVideoHeader(
                    ((nal[1].toInt() and 0xFF) shl 4) or ((nal[2].toInt() and 0xFF) ushr 4),
                    ((nal[2].toInt() and 0x0F) shl 8) or (nal[3].toInt() and 0xFF), "mpeg2"
                )
                else -> null
            }
        } catch (_: RuntimeException) { null }
    }

    private companion object {
        const val PACKET = 188
        const val SYNC: Byte = 0x47
        const val MAX_HEADER = 4096
        val VIDEO_TYPES = mapOf(0x1B to "h264", 0x24 to "hevc", 0x02 to "mpeg2", 0x01 to "mpeg2")
    }
}
