package com.eclipsevault.droplet.core.qr

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code encoder & decoder (Byte mode, ECC-L, Versions 1..16).
 * Avoids external uncached Maven dependencies while supporting full magnet URIs and URLs
 * for both crisp QR rendering and live CameraX / photo-picker scanning.
 */
object QrCodeCodec {

    data class QrMatrix(val size: Int, val modules: BooleanArray) {
        fun get(x: Int, y: Int): Boolean = modules[y * size + x]
    }

    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val numBlocksG1: Int,
        val dataCodewordsG1: Int,
        val numBlocksG2: Int = 0,
        val dataCodewordsG2: Int = 0
    ) {
        val totalDataCodewords: Int get() = numBlocksG1 * dataCodewordsG1 + numBlocksG2 * dataCodewordsG2
        val totalBlocks: Int get() = numBlocksG1 + numBlocksG2
        val charCountBits: Int get() = if (version <= 9) 8 else 16
        val byteCapacity: Int
            get() = ((totalDataCodewords * 8) - 4 - charCountBits) / 8
    }

    // ISO-18004 Error Correction Level L tables for Versions 1..16 (max ~586 bytes)
    private val ECC_L_VERSIONS = listOf(
        VersionSpec(1, 26, 7, 1, 19),
        VersionSpec(2, 44, 10, 1, 34),
        VersionSpec(3, 70, 15, 1, 55),
        VersionSpec(4, 100, 20, 1, 80),
        VersionSpec(5, 134, 26, 1, 108),
        VersionSpec(6, 172, 18, 2, 68),
        VersionSpec(7, 196, 20, 2, 78),
        VersionSpec(8, 242, 24, 2, 97),
        VersionSpec(9, 292, 30, 2, 116),
        VersionSpec(10, 346, 18, 2, 68, 2, 69),
        VersionSpec(11, 404, 20, 4, 81),
        VersionSpec(12, 466, 24, 2, 92, 2, 93),
        VersionSpec(13, 532, 26, 4, 107),
        VersionSpec(14, 581, 30, 3, 115, 1, 116),
        VersionSpec(15, 655, 22, 5, 87, 1, 88),
        VersionSpec(16, 733, 24, 5, 98, 1, 99)
    )

    private val ALIGNMENT_POSITIONS: Array<IntArray> = arrayOf(
        intArrayOf(),                     // 0 unused
        intArrayOf(),                     // V1
        intArrayOf(6, 18),                // V2
        intArrayOf(6, 22),                // V3
        intArrayOf(6, 26),                // V4
        intArrayOf(6, 30),                // V5
        intArrayOf(6, 34),                // V6
        intArrayOf(6, 22, 38),            // V7
        intArrayOf(6, 24, 42),            // V8
        intArrayOf(6, 26, 46),            // V9
        intArrayOf(6, 28, 50),            // V10
        intArrayOf(6, 30, 54),            // V11
        intArrayOf(6, 32, 58),            // V12
        intArrayOf(6, 34, 62),            // V13
        intArrayOf(6, 26, 46, 66),        // V14
        intArrayOf(6, 26, 48, 70),        // V15
        intArrayOf(6, 26, 50, 74)         // V16
    )

    // Precomputed GF(256) log / antilog tables with primitive polynomial x^8 + x^4 + x^3 + x^2 + 1 (0x11d)
    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun gfDiv(a: Int, b: Int): Int {
        if (b == 0) throw ArithmeticException("GF divide by zero")
        if (a == 0) return 0
        return GF_EXP[(GF_LOG[a] + 255 - GF_LOG[b]) % 255]
    }

    fun encode(text: String): QrMatrix {
        val utf8 = text.toByteArray(Charsets.UTF_8)
        val spec = ECC_L_VERSIONS.firstOrNull { utf8.size <= it.byteCapacity }
            ?: throw IllegalArgumentException("Payload too long for QR (${utf8.size} bytes)")
        val size = spec.version * 4 + 17

        // Build data bit stream (Byte mode 0100)
        val bits = BitBuffer()
        bits.append(0b0100, 4)
        bits.append(utf8.size, spec.charCountBits)
        for (b in utf8) {
            bits.append(b.toInt() and 0xFF, 8)
        }
        val dataBitCap = spec.totalDataCodewords * 8
        val terminator = minOf(4, dataBitCap - bits.length)
        bits.append(0, terminator)
        while (bits.length % 8 != 0) bits.append(0, 1)
        var padIdx = 0
        while (bits.length < dataBitCap) {
            bits.append(if (padIdx % 2 == 0) 0xEC else 0x11, 8)
            padIdx++
        }

        val dataBytes = bits.toByteArray()
        val interleaved = buildInterleavedCodewords(dataBytes, spec)

        // Setup function patterns & reservation map
        val isFunction = BooleanArray(size * size)
        val template = BooleanArray(size * size)
        drawFunctionPatterns(spec.version, size, template, isFunction)

        // Place codewords zig-zag bottom-to-top
        placeDataBits(interleaved, size, template, isFunction)

        // Try masks 0..7 and select lowest penalty
        var bestMask = 0
        var bestScore = Int.MAX_VALUE
        var bestModules = BooleanArray(0)
        for (mask in 0..7) {
            val candidate = template.clone()
            applyMask(candidate, isFunction, size, mask)
            drawFormatBits(candidate, size, eccLevelL = true, mask = mask)
            val score = computePenalty(candidate, size)
            if (score < bestScore) {
                bestScore = score
                bestMask = mask
                bestModules = candidate
            }
        }
        drawFormatBits(bestModules, size, eccLevelL = true, mask = bestMask)
        return QrMatrix(size, bestModules)
    }

    fun encodeToBitmap(
        text: String,
        targetSizePx: Int = 640,
        quietZoneModules: Int = 4,
        darkColor: Int = Color.BLACK,
        lightColor: Int = Color.WHITE
    ): Bitmap {
        val qr = encode(text)
        val totalModules = qr.size + quietZoneModules * 2
        val scale = maxOf(1, targetSizePx / totalModules)
        val bmpSize = totalModules * scale
        val pixels = IntArray(bmpSize * bmpSize) { lightColor }
        for (my in 0 until qr.size) {
            for (mx in 0 until qr.size) {
                if (qr.get(mx, my)) {
                    val startX = (mx + quietZoneModules) * scale
                    val startY = (my + quietZoneModules) * scale
                    for (dy in 0 until scale) {
                        val rowOffset = (startY + dy) * bmpSize
                        for (dx in 0 until scale) {
                            pixels[rowOffset + startX + dx] = darkColor
                        }
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, bmpSize, bmpSize, Bitmap.Config.ARGB_8888)
    }

    fun decodeFromBitmap(bitmap: Bitmap): String? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 21 || h < 21) return null
        val maxDim = 720
        val scaled = if (w > maxDim || h > maxDim) {
            val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
            Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(21), (h * ratio).toInt().coerceAtLeast(21), false)
        } else {
            bitmap
        }
        val sw = scaled.width
        val sh = scaled.height
        val pixels = IntArray(sw * sh)
        scaled.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        val luma = ByteArray(sw * sh)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = ((r * 77 + g * 150 + b * 29) shr 8).toByte()
        }
        return decodeFromGrayscale(luma, sw, sh)
    }

    fun decodeFromGrayscale(luma: ByteArray, width: Int, height: Int): String? {
        if (width < 21 || height < 21 || luma.size < width * height) return null
        val binary = adaptiveThreshold(luma, width, height)
        val centers = findFinderCenters(binary, width, height)
        if (centers.size < 3) return null

        // Try combinations of top finder candidates (ordered TL, TR, BL)
        val limit = minOf(centers.size, 6)
        for (i in 0 until limit) {
            for (j in i + 1 until limit) {
                for (k in j + 1 until limit) {
                    val ordered = orderFinderPatterns(centers[i], centers[j], centers[k]) ?: continue
                    val decoded = tryDecodeFromOrderedFinders(binary, width, height, ordered)
                    if (decoded != null) return decoded
                }
            }
        }
        return null
    }

    private data class FinderCenter(val x: Float, val y: Float, val moduleSize: Float, val weight: Int = 1)
    private data class OrderedFinders(val topLeft: FinderCenter, val topRight: FinderCenter, val bottomLeft: FinderCenter)

    private fun adaptiveThreshold(luma: ByteArray, w: Int, h: Int): BooleanArray {
        val integral = LongArray(w * h)
        for (y in 0 until h) {
            var rowSum = 0L
            for (x in 0 until w) {
                rowSum += luma[y * w + x].toInt() and 0xFF
                val above = if (y > 0) integral[(y - 1) * w + x] else 0L
                integral[y * w + x] = above + rowSum
            }
        }
        val radius = maxOf(8, minOf(w, h) / 16)
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val y1 = maxOf(0, y - radius)
            val y2 = minOf(h - 1, y + radius)
            for (x in 0 until w) {
                val x1 = maxOf(0, x - radius)
                val x2 = minOf(w - 1, x + radius)
                val count = (x2 - x1 + 1) * (y2 - y1 + 1)
                var sum = integral[y2 * w + x2]
                if (x1 > 0) sum -= integral[y2 * w + (x1 - 1)]
                if (y1 > 0) sum -= integral[(y1 - 1) * w + x2]
                if (x1 > 0 && y1 > 0) sum += integral[(y1 - 1) * w + (x1 - 1)]
                val mean = (sum / count).toInt()
                val v = luma[y * w + x].toInt() and 0xFF
                out[y * w + x] = v < (mean - 6)
            }
        }
        return out
    }

    private fun findFinderCenters(binary: BooleanArray, w: Int, h: Int): List<FinderCenter> {
        val candidates = mutableListOf<FinderCenter>()
        val step = if (minOf(w, h) > 360) 2 else 1
        var y = 3
        while (y < h - 3) {
            val counts = IntArray(5)
            var state = 0 // 0=B, 1=W, 2=B(3), 3=W, 4=B
            for (x in 0 until w) {
                val isBlack = binary[y * w + x]
                if (isBlack) {
                    if (state == 1 || state == 3) state++
                    counts[state]++
                } else {
                    if (state == 0 || state == 2) {
                        state++
                        counts[state]++
                    } else if (state == 1 || state == 3) {
                        counts[state]++
                    } else { // state == 4 (just exited final black)
                        if (isFinderRatio(counts)) {
                            val total = counts.sum()
                            val centerX = x - counts[4] - counts[3] - counts[2] / 2f
                            val modSize = total / 7f
                            val verifiedY = crossCheckVertical(binary, w, h, centerX.roundToInt(), y, counts[2], total)
                            if (verifiedY != null) {
                                addOrMergeCandidate(candidates, centerX, verifiedY, modSize)
                            }
                        }
                        counts[0] = counts[2]
                        counts[1] = counts[3]
                        counts[2] = counts[4]
                        counts[3] = 1
                        counts[4] = 0
                        state = 3
                    }
                }
            }
            if (state == 4 && isFinderRatio(counts)) {
                val total = counts.sum()
                val centerX = w - counts[4] - counts[3] - counts[2] / 2f
                val modSize = total / 7f
                val verifiedY = crossCheckVertical(binary, w, h, centerX.roundToInt(), y, counts[2], total)
                if (verifiedY != null) {
                    addOrMergeCandidate(candidates, centerX, verifiedY, modSize)
                }
            }
            y += step
        }
        return candidates.sortedByDescending { it.weight }
    }

    private fun isFinderRatio(c: IntArray): Boolean {
        val total = c[0] + c[1] + c[2] + c[3] + c[4]
        if (total < 7) return false
        val mod = total / 7f
        val maxVar = mod * 0.6f
        return abs(c[0] - mod) < maxVar &&
            abs(c[1] - mod) < maxVar &&
            abs(c[2] - 3f * mod) < 3f * maxVar &&
            abs(c[3] - mod) < maxVar &&
            abs(c[4] - mod) < maxVar
    }

    private fun crossCheckVertical(
        binary: BooleanArray,
        w: Int,
        h: Int,
        cx: Int,
        startY: Int,
        maxCenterCount: Int,
        origTotal: Int
    ): Float? {
        if (cx !in 0 until w) return null
        val c = IntArray(5)
        var y = startY
        while (y >= 0 && binary[y * w + cx]) {
            c[2]++
            y--
        }
        if (y < 0 || c[2] > maxCenterCount * 2) return null
        while (y >= 0 && !binary[y * w + cx] && c[1] <= maxCenterCount) {
            c[1]++
            y--
        }
        if (y < 0 || c[1] > maxCenterCount) return null
        while (y >= 0 && binary[y * w + cx] && c[0] <= maxCenterCount) {
            c[0]++
            y--
        }
        if (c[0] > maxCenterCount) return null

        y = startY + 1
        while (y < h && binary[y * w + cx]) {
            c[2]++
            y++
        }
        if (y >= h || c[2] > maxCenterCount * 2) return null
        while (y < h && !binary[y * w + cx] && c[3] <= maxCenterCount) {
            c[3]++
            y++
        }
        if (y >= h || c[3] > maxCenterCount) return null
        while (y < h && binary[y * w + cx] && c[4] <= maxCenterCount) {
            c[4]++
            y++
        }
        if (c[4] > maxCenterCount) return null
        val total = c.sum()
        if (5 * abs(total - origTotal) >= 2 * origTotal) return null
        if (!isFinderRatio(c)) return null
        return y - c[4] - c[3] - c[2] / 2f
    }

    private fun addOrMergeCandidate(list: MutableList<FinderCenter>, x: Float, y: Float, mod: Float) {
        val tol = maxOf(8f, mod * 2.5f)
        for (idx in list.indices) {
            val cur = list[idx]
            if (abs(cur.x - x) < tol && abs(cur.y - y) < tol && abs(cur.moduleSize - mod) < mod * 0.6f) {
                val nw = cur.weight + 1
                list[idx] = FinderCenter(
                    x = (cur.x * cur.weight + x) / nw,
                    y = (cur.y * cur.weight + y) / nw,
                    moduleSize = (cur.moduleSize * cur.weight + mod) / nw,
                    weight = nw
                )
                return
            }
        }
        list.add(FinderCenter(x, y, mod, 1))
    }

    private fun orderFinderPatterns(a: FinderCenter, b: FinderCenter, c: FinderCenter): OrderedFinders? {
        val dab = dist(a, b)
        val dac = dist(a, c)
        val dbc = dist(b, c)
        val (tl, p1, p2) = when {
            dbc >= dab && dbc >= dac -> Triple(a, b, c)
            dac >= dab && dac >= dbc -> Triple(b, a, c)
            else -> Triple(c, a, b)
        }
        // Cross product (p1 - tl) x (p2 - tl): >0 means p2 is clockwise from p1 in screen coords (Y down)
        // TopRight -> BottomLeft clockwise means p1=TopRight, p2=BottomLeft if cross > 0!
        val cross = (p1.x - tl.x) * (p2.y - tl.y) - (p1.y - tl.y) * (p2.x - tl.x)
        val (tr, bl) = if (cross > 0f) p1 to p2 else p2 to p1
        val d1 = dist(tl, tr)
        val d2 = dist(tl, bl)
        if (minOf(d1, d2) < 10f) return null
        if (abs(d1 - d2) / maxOf(d1, d2) > 0.25f) return null
        return OrderedFinders(tl, tr, bl)
    }

    private fun tryDecodeFromOrderedFinders(
        binary: BooleanArray,
        w: Int,
        h: Int,
        finders: OrderedFinders
    ): String? {
        val avgMod = (finders.topLeft.moduleSize + finders.topRight.moduleSize + finders.bottomLeft.moduleSize) / 3f
        if (avgMod < 1f) return null
        val dimX = (dist(finders.topLeft, finders.topRight) / avgMod + 7f).roundToInt()
        val dimY = (dist(finders.topLeft, finders.bottomLeft) / avgMod + 7f).roundToInt()
        val estDim = ((dimX + dimY) / 2f)
        // Try nearest valid QR dimension = 4*V + 17
        val baseVer = ((estDim - 17f) / 4f).roundToInt().coerceIn(1, 16)
        val candidateVersions = listOf(baseVer, baseVer - 1, baseVer + 1).distinct().filter { it in 1..16 }

        for (ver in candidateVersions) {
            val size = ver * 4 + 17
            // Center of TL=(3.5,3.5), TR=(size-3.5, 3.5), BL=(3.5, size-3.5)
            val span = (size - 7).toFloat()
            val ux = (finders.topRight.x - finders.topLeft.x) / span
            val uy = (finders.topRight.y - finders.topLeft.y) / span
            val vx = (finders.bottomLeft.x - finders.topLeft.x) / span
            val vy = (finders.bottomLeft.y - finders.topLeft.y) / span

            val grid = BooleanArray(size * size)
            for (my in 0 until size) {
                for (mx in 0 until size) {
                    val sx = (finders.topLeft.x + (mx - 3.5f) * ux + (my - 3.5f) * vx).roundToInt()
                    val sy = (finders.topLeft.y + (mx - 3.5f) * uy + (my - 3.5f) * vy).roundToInt()
                    if (sx in 0 until w && sy in 0 until h) {
                        grid[my * size + mx] = binary[sy * w + sx]
                    }
                }
            }
            val decoded = decodeGrid(grid, size, ver)
            if (decoded != null) return decoded
        }
        return null
    }

    private fun decodeGrid(grid: BooleanArray, size: Int, version: Int): String? {
        val spec = ECC_L_VERSIONS.firstOrNull { it.version == version } ?: return null
        val formatInfo = readFormatInfo(grid, size) ?: return null
        val eccBits = (formatInfo shr 3) and 0x03
        if (eccBits != 0b01) return null // Currently decode ECC-L (matches encode & most standard QR codes; could ignore if needed)
        val mask = formatInfo and 0x07

        val isFunction = BooleanArray(size * size)
        val dummy = BooleanArray(size * size)
        drawFunctionPatterns(version, size, dummy, isFunction)

        val unmasked = grid.clone()
        applyMask(unmasked, isFunction, size, mask)

        val codewords = readDataCodewords(unmasked, isFunction, size, spec.totalCodewords)
        val dataBytes = deinterleaveAndCorrect(codewords, spec) ?: return null
        return parseByteModeData(dataBytes, spec)
    }

    private fun readFormatInfo(grid: BooleanArray, size: Int): Int? {
        var bits1 = 0
        for (i in 0..5) bits1 = (bits1 shl 1) or if (grid[8 * size + i]) 1 else 0
        bits1 = (bits1 shl 1) or if (grid[8 * size + 7]) 1 else 0
        bits1 = (bits1 shl 1) or if (grid[8 * size + 8]) 1 else 0
        bits1 = (bits1 shl 1) or if (grid[7 * size + 8]) 1 else 0
        for (i in 5 downTo 0) bits1 = (bits1 shl 1) or if (grid[i * size + 8]) 1 else 0

        var bits2 = 0
        for (i in size - 1 downTo size - 7) bits2 = (bits2 shl 1) or if (grid[i * size + 8]) 1 else 0
        for (i in size - 8 until size) bits2 = (bits2 shl 1) or if (grid[8 * size + i]) 1 else 0

        val unmasked1 = bits1 xor 0x5412
        val unmasked2 = bits2 xor 0x5412

        var bestMatch = -1
        var bestDist = Int.MAX_VALUE
        for (ecc in 0..3) {
            for (mask in 0..7) {
                val data = (ecc shl 3) or mask
                val encoded = encodeFormatBits(ecc, mask) xor 0x5412
                val d1 = Integer.bitCount(unmasked1 xor encoded)
                val d2 = Integer.bitCount(unmasked2 xor encoded)
                val d = minOf(d1, d2)
                if (d < bestDist) {
                    bestDist = d
                    bestMatch = data
                }
            }
        }
        return if (bestDist <= 3) bestMatch else null
    }

    private fun readDataCodewords(
        modules: BooleanArray,
        isFunction: BooleanArray,
        size: Int,
        expectedCount: Int
    ): ByteArray {
        val out = ByteArray(expectedCount)
        var byteIdx = 0
        var bitCount = 0
        var curByte = 0

        var up = true
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right--
            for (vert in 0 until size) {
                val y = if (up) size - 1 - vert else vert
                for (dx in 0..1) {
                    val x = right - dx
                    if (!isFunction[y * size + x]) {
                        curByte = (curByte shl 1) or if (modules[y * size + x]) 1 else 0
                        bitCount++
                        if (bitCount == 8) {
                            if (byteIdx < out.size) out[byteIdx++] = curByte.toByte()
                            bitCount = 0
                            curByte = 0
                        }
                    }
                }
            }
            up = !up
            right -= 2
        }
        return out
    }

    private fun deinterleaveAndCorrect(rawCodewords: ByteArray, spec: VersionSpec): ByteArray? {
        if (rawCodewords.size < spec.totalCodewords) return null
        val blocksData = Array(spec.totalBlocks) { b ->
            val len = if (b < spec.numBlocksG1) spec.dataCodewordsG1 else spec.dataCodewordsG2
            IntArray(len + spec.ecCodewordsPerBlock)
        }
        val shorterDataLen = spec.dataCodewordsG1
        var pos = 0
        for (i in 0 until shorterDataLen) {
            for (b in 0 until spec.totalBlocks) {
                blocksData[b][i] = rawCodewords[pos++].toInt() and 0xFF
            }
        }
        if (spec.dataCodewordsG2 > shorterDataLen) {
            for (b in spec.numBlocksG1 until spec.totalBlocks) {
                blocksData[b][shorterDataLen] = rawCodewords[pos++].toInt() and 0xFF
            }
        }
        val maxDataLen = maxOf(spec.dataCodewordsG1, spec.dataCodewordsG2)
        for (i in 0 until spec.ecCodewordsPerBlock) {
            for (b in 0 until spec.totalBlocks) {
                val dLen = if (b < spec.numBlocksG1) spec.dataCodewordsG1 else spec.dataCodewordsG2
                blocksData[b][dLen + i] = rawCodewords[pos++].toInt() and 0xFF
            }
        }

        val out = ByteArray(spec.totalDataCodewords)
        var outPos = 0
        for (b in 0 until spec.totalBlocks) {
            val dLen = if (b < spec.numBlocksG1) spec.dataCodewordsG1 else spec.dataCodewordsG2
            if (!rsCorrect(blocksData[b], spec.ecCodewordsPerBlock)) return null
            for (i in 0 until dLen) {
                out[outPos++] = blocksData[b][i].toByte()
            }
        }
        return out
    }

    private fun parseByteModeData(data: ByteArray, spec: VersionSpec): String? {
        var bitPos = 0
        fun readBits(count: Int): Int {
            var res = 0
            for (i in 0 until count) {
                val byteIdx = bitPos ushr 3
                if (byteIdx >= data.size) return 0
                val bit = (data[byteIdx].toInt() ushr (7 - (bitPos and 7))) and 1
                res = (res shl 1) or bit
                bitPos++
            }
            return res
        }
        val sb = StringBuilder()
        while (bitPos + 4 <= data.size * 8) {
            val mode = readBits(4)
            if (mode == 0) break
            if (mode != 0b0100) return null
            val len = readBits(spec.charCountBits)
            if (bitPos + len * 8 > data.size * 8) return null
            val bytes = ByteArray(len) { readBits(8).toByte() }
            sb.append(String(bytes, Charsets.UTF_8))
        }
        return sb.toString().takeIf { it.isNotEmpty() }
    }

    // ---- Encoder / Reed-Solomon helpers ----

    private fun buildInterleavedCodewords(data: ByteArray, spec: VersionSpec): ByteArray {
        val blocks = ArrayList<Pair<ByteArray, ByteArray>>(spec.totalBlocks)
        val gen = rsGeneratorPoly(spec.ecCodewordsPerBlock)
        var offset = 0
        for (b in 0 until spec.totalBlocks) {
            val len = if (b < spec.numBlocksG1) spec.dataCodewordsG1 else spec.dataCodewordsG2
            val slice = data.copyOfRange(offset, offset + len)
            offset += len
            val ec = rsComputeRemainder(slice, gen)
            blocks.add(slice to ec)
        }
        val out = ByteArray(spec.totalCodewords)
        var pos = 0
        val maxData = maxOf(spec.dataCodewordsG1, spec.dataCodewordsG2)
        for (i in 0 until maxData) {
            for ((d, _) in blocks) {
                if (i < d.size) out[pos++] = d[i]
            }
        }
        for (i in 0 until spec.ecCodewordsPerBlock) {
            for ((_, ec) in blocks) {
                out[pos++] = ec[i]
            }
        }
        return out
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = IntArray(degree)
        poly[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            val next = IntArray(degree)
            for (j in 0 until degree) {
                next[j] = gfMul(poly[j], root)
                if (j + 1 < degree) next[j] = next[j] xor poly[j + 1]
            }
            poly = next
            root = gfMul(root, 2)
        }
        return poly
    }

    private fun rsComputeRemainder(data: ByteArray, divisor: IntArray): ByteArray {
        val ecLen = divisor.size
        val result = IntArray(ecLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor result[0]
            System.arraycopy(result, 1, result, 0, ecLen - 1)
            result[ecLen - 1] = 0
            for (i in 0 until ecLen) {
                result[i] = result[i] xor gfMul(divisor[i], factor)
            }
        }
        return ByteArray(ecLen) { result[it].toByte() }
    }

    private fun rsCorrect(received: IntArray, ecLen: Int): Boolean {
        val n = received.size
        val syndromes = IntArray(ecLen)
        var hasError = false
        for (i in 0 until ecLen) {
            val eval = polyEval(received, GF_EXP[i])
            syndromes[i] = eval
            if (eval != 0) hasError = true
        }
        if (!hasError) return true

        // Berlekamp-Massey
        var sigma = intArrayOf(1)
        var prevSigma = intArrayOf(1)
        var l = 0
        var m = 1
        var b = 1
        for (nIdx in 0 until ecLen) {
            var d = syndromes[nIdx]
            for (i in 1..l) {
                d = d xor gfMul(sigma[i], syndromes[nIdx - i])
            }
            if (d == 0) {
                m++
            } else {
                val t = sigma.clone()
                val scale = gfDiv(d, b)
                val shifted = IntArray(prevSigma.size + m)
                for (i in prevSigma.indices) {
                    shifted[i + m] = gfMul(prevSigma[i], scale)
                }
                sigma = polyAdd(sigma, shifted)
                if (2 * l <= nIdx) {
                    l = nIdx + 1 - l
                    prevSigma = t
                    b = d
                    m = 1
                } else {
                    m++
                }
            }
        }

        val numErrors = sigma.size - 1
        if (numErrors > ecLen / 2) return false

        // Chien search
        val errLocs = IntArray(numErrors)
        var found = 0
        for (i in 1..255) {
            if (polyEvalReversed(sigma, i) == 0) {
                errLocs[found++] = GF_EXP[(255 - GF_LOG[i]) % 255]
                if (found == numErrors) break
            }
        }
        if (found != numErrors) return false

        // Compute Omega(x) = (S(x) * sigma(x)) mod x^ecLen
        val omega = IntArray(ecLen)
        for (i in 0 until ecLen) {
            var acc = 0
            for (j in 0..minOf(i, sigma.size - 1)) {
                acc = acc xor gfMul(syndromes[i - j], sigma[j])
            }
            omega[i] = acc
        }

        // Formal derivative sigma'(x)
        val sigmaDeriv = IntArray(sigma.size - 1)
        for (i in 1 until sigma.size step 2) {
            sigmaDeriv[i - 1] = sigma[i]
        }

        for (xi in errLocs) {
            val pos = n - 1 - GF_LOG[xi]
            if (pos !in 0 until n) return false
            val xiInv = gfDiv(1, xi)
            var num = 0
            for (i in omega.indices.reversed()) {
                num = gfMul(num, xiInv) xor omega[i]
            }
            var den = 0
            for (i in sigmaDeriv.indices.reversed()) {
                den = gfMul(den, xiInv) xor sigmaDeriv[i]
            }
            if (den == 0) return false
            received[pos] = received[pos] xor gfDiv(gfMul(xi, num), den)
        }
        return true
    }

    private fun polyEval(coeffs: IntArray, x: Int): Int {
        var acc = 0
        for (c in coeffs) {
            acc = gfMul(acc, x) xor c
        }
        return acc
    }

    private fun polyEvalReversed(coeffs: IntArray, x: Int): Int {
        var acc = 0
        for (i in coeffs.indices.reversed()) {
            acc = gfMul(acc, x) xor coeffs[i]
        }
        return acc
    }

    private fun polyAdd(a: IntArray, b: IntArray): IntArray {
        val len = maxOf(a.size, b.size)
        val res = IntArray(len)
        for (i in a.indices) res[i] = res[i] xor a[i]
        for (i in b.indices) res[i] = res[i] xor b[i]
        return res
    }

    private fun drawFunctionPatterns(version: Int, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
        fun setMod(x: Int, y: Int, black: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y * size + x] = black
                isFunc[y * size + x] = true
            }
        }
        // Timing patterns
        for (i in 0 until size) {
            val dark = i % 2 == 0
            setMod(6, i, dark)
            setMod(i, 6, dark)
        }
        // Finder patterns + separators
        fun drawFinder(ox: Int, oy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(abs(dx), abs(dy))
                    val x = ox + dx
                    val y = oy + dy
                    if (x in 0 until size && y in 0 until size) {
                        setMod(x, y, dist != 2 && dist != 4)
                    }
                }
            }
        }
        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // Alignment patterns
        val align = ALIGNMENT_POSITIONS.getOrElse(version) { intArrayOf() }
        for (i in align.indices) {
            for (j in align.indices) {
                if ((i == 0 && j == 0) ||
                    (i == 0 && j == align.size - 1) ||
                    (i == align.size - 1 && j == 0)
                ) continue
                val cx = align[i]
                val cy = align[j]
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val d = maxOf(abs(dx), abs(dy))
                        setMod(cx + dx, cy + dy, d != 1)
                    }
                }
            }
        }

        // Format reservations + dark module
        for (i in 0..8) {
            if (i != 6) {
                setMod(8, i, false)
                setMod(i, 8, false)
            }
        }
        for (i in size - 8 until size) {
            setMod(i, 8, false)
        }
        for (i in size - 7 until size) {
            setMod(8, i, false)
        }
        setMod(8, size - 8, true)

        // Version info for >= 7
        if (version >= 7) {
            var rem = version
            for (i in 0 until 12) {
                rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            }
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val bit = ((bits ushr i) and 1) != 0
                val a = size - 11 + (i % 3)
                val b = i / 3
                setMod(a, b, bit)
                setMod(b, a, bit)
            }
        }
    }

    private fun placeDataBits(data: ByteArray, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
        var bitIdx = 0
        val totalBits = data.size * 8
        var up = true
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right--
            for (vert in 0 until size) {
                val y = if (up) size - 1 - vert else vert
                for (dx in 0..1) {
                    val x = right - dx
                    if (!isFunc[y * size + x]) {
                        val bit = if (bitIdx < totalBits) {
                            ((data[bitIdx ushr 3].toInt() ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else false
                        modules[y * size + x] = bit
                        bitIdx++
                    }
                }
            }
            up = !up
            right -= 2
        }
    }

    private fun applyMask(modules: BooleanArray, isFunc: BooleanArray, size: Int, mask: Int) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (isFunc[y * size + x]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> (x * y) % 2 + (x * y) % 3 == 0
                    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                    7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                    else -> false
                }
                if (invert) modules[y * size + x] = !modules[y * size + x]
            }
        }
    }

    private fun encodeFormatBits(eccBits: Int, mask: Int): Int {
        val data = (eccBits shl 3) or mask
        var rem = data
        for (i in 0 until 10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        return ((data shl 10) or rem) xor 0x5412
    }

    private fun drawFormatBits(modules: BooleanArray, size: Int, eccLevelL: Boolean, mask: Int) {
        val eccBits = if (eccLevelL) 0b01 else 0b00
        val bits = encodeFormatBits(eccBits, mask)
        for (i in 0..5) modules[8 * size + i] = ((bits ushr i) and 1) != 0
        modules[8 * size + 7] = ((bits ushr 6) and 1) != 0
        modules[8 * size + 8] = ((bits ushr 7) and 1) != 0
        modules[7 * size + 8] = ((bits ushr 8) and 1) != 0
        for (i in 9..14) modules[(14 - i) * size + 8] = ((bits ushr i) and 1) != 0

        for (i in 0..7) modules[8 * size + (size - 1 - i)] = ((bits ushr i) and 1) != 0
        for (i in 8..14) modules[(size - 15 + i) * size + 8] = ((bits ushr i) and 1) != 0
        modules[(size - 8) * size + 8] = true
    }

    private fun computePenalty(m: BooleanArray, size: Int): Int {
        var score = 0
        // Horizontal runs
        for (y in 0 until size) {
            var runColor = false
            var runLen = 0
            for (x in 0 until size) {
                val c = m[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) score += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) score += 3 + (runLen - 5)
        }
        // Vertical runs
        for (x in 0 until size) {
            var runColor = false
            var runLen = 0
            for (y in 0 until size) {
                val c = m[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) score += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) score += 3 + (runLen - 5)
        }
        // 2x2 blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = m[y * size + x]
                if (c == m[y * size + x + 1] && c == m[(y + 1) * size + x] && c == m[(y + 1) * size + x + 1]) {
                    score += 3
                }
            }
        }
        return score
    }

    private fun dist(a: FinderCenter, b: FinderCenter): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    private class BitBuffer {
        private var buf = IntArray(64)
        var length = 0
            private set

        fun append(value: Int, bitCount: Int) {
            for (i in bitCount - 1 downTo 0) {
                val bit = (value ushr i) and 1
                val wordIdx = length ushr 5
                if (wordIdx >= buf.size) buf = buf.copyOf(buf.size * 2)
                if (bit == 1) {
                    buf[wordIdx] = buf[wordIdx] or (1 shl (31 - (length and 31)))
                }
                length++
            }
        }

        fun toByteArray(): ByteArray {
            val out = ByteArray((length + 7) / 8)
            for (i in 0 until length) {
                val bit = (buf[i ushr 5] ushr (31 - (i and 31))) and 1
                if (bit == 1) {
                    out[i ushr 3] = (out[i ushr 3].toInt() or (1 shl (7 - (i and 7)))).toByte()
                }
            }
            return out
        }
    }
}
