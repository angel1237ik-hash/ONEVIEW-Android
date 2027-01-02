package com.oneview.app.engines.extra

/*
 * DjVu page decoder: ZP arithmetic coder, JB2 shapes, IW44 wavelet pictures and BZZ blocks.
 * Written from the public DjVu version 3 description with help from djvu-rs,
 * Copyright (c) 2026 Lev Matyushkin, used under the MIT licence (see THIRD_PARTY_NOTICES.md).
 */

private fun table(hex: String, width: Int) = IntArray(hex.length / width) { hex.substring(it * width, it * width + width).toInt(16) }

private object ZpTables {
    val PROBABILITY = table(
        "8000800080006bbd6bbd5d455d4551b951b9481348133fd53fd538b138b1327532752cfd2cfd2825282523ab23ab1f871f871bbb1bbb18451845152315231253" +
        "12530fcf0fcf0d950d950b9d0b9d09e309e3086108610711071105f105f104f904f9042504250371037102d902d90259025901ed01ed0193019301490149010b" +
        "010b00d500d500a500a5007b007b00570057003b003b00230023001300130007000700010001569524ee80000d30481a04813579017a24ef007b1978002810ca" +
        "000d0b5d0034078a00a0050f0117035801ea023401440173023400f5035300a105c5011a03cf01aa0285028601ab03d3011a05c500ba08ad007a0ccc01eb1302" +
        "02e61b81045e24ef0690286509de39870dc82c9910ca3b5f0b5d5695078a8000050f24ee03580d30023404810173017a00f5007b00a10028011a000d01aa0034" +
        "028600a003d3011705c501ea08ad01440ccc0234130203531b8105c524ef03cf2b740285201d01ab1715011a0fb700ba0a6701eb06e702e60496045e030d0690" +
        "020609de01550dc800e12b740094201d0188171502520fb703830a67054706e707e204960bc0030d1178020619da015524ef00e1320e0094432a0188447d0252" +
        "5ece038380000547481a07e235790bc024ef1178197819da286524ef3987320e2c99432a3b5f447d56955ece800080005695481a481a80008000800080008000", 4)
    val THRESHOLD = table(
        "00000000000010a510a51f281f282bd32bd336e336e3408c408c48fd48fd505d505d56d056d05c715c71615b615b65a565a5696269626ca26ca26f746f7471e6" +
        "71e67404740475d675d67768776878c278c279ea79ea7ae77ae77bbe7bbe7c757c757d0f7d0f7d917d917dfe7dfe7e5a7e5a7ea67ea67ee67ee67f1a7f1a7f45" +
        "7f457f6b7f6b7f8d7f8d7faa7faa7fc37fc37fd77fd77fe77fe77ff27ff27ffa7ffa7fff7fff0000000000000000000000000000000000000000000000000000" +
        "00000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
        "00000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
        "00000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
        "00000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
        "00000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000", 4)
    val MORE_LIKELY = table(
        "54030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f303132333435363738393a3b3c3d3e3f4041" +
        "42434445464748494a4b4c4d4e4f505152515209560558595a5b5c5d5e5f606152634c65466742696a6b426d3c6f38457241743d763978357a317c2b48273c21" +
        "381d341730172a8926158c0f8e09908d92939495969798999a9b469d42513e4b3a45364132a72c41283b22371eaf18b1b2b3b4b5b6b7b845ba3bbc37be33c02f" +
        "c229c425c6c748c93ecb3acd36cf32d12ed328d524d71ed91adb14470e3d0e390835e431e62de827ea238a1d1819f013160d100d0a07f4f90a59e60000000000", 2)
    val LESS_LIKELY = table(
        "9104030102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f303132333435363738393a3b3c3d" +
        "3e3f404142434445464748494a4b4c4d4e4f5055e206b08f8a8d708768856481627f487d667b3c796e776c7536733071863b84378233802f7e293e25421f3619" +
        "32832e11280f8807208bac09aa55a8f8a6f7a4c5a25fa0ad9ea59ca13c9f384734a3303b2aab26a920351a2faec112bfdebddabbd8b9d63dd435d231d02dce27" +
        "ccc3ca1fc8f340ef38ed34eb30e92ce726e522e31ce116df10dddc3f0837e033022f572bf625f421ee1bec15100f08f1f2070af5020153fa028ff60000000000", 2)
}

internal class ZpDecoder(private val data: ByteArray, private var at: Int, private val end: Int) {
    private var a = 0
    private var c = 0
    private var fence = 0
    private var buffer = 0
    private var bits = 0

    init {
        c = (next() shl 8) or next()
        fill()
        fence = minOf(c, 0x7FFF)
    }

    private fun next(): Int { val v = if (at < end) data[at].toInt() and 0xFF else 0xFF; at++; return v }

    private fun fill() { while (bits <= 24) { buffer = (buffer shl 8) or next(); bits += 8 } }

    /** True when far more data was asked for than the file holds. */
    val exhausted get() = at > end + 64

    fun bit(contexts: ByteArray, index: Int): Int {
        val state = contexts[index].toInt() and 0xFF
        val likely = state and 1
        var z = a + ZpTables.PROBABILITY[state]
        if (z <= fence) { a = z; return likely }
        z = minOf(z, 0x6000 + ((a + z) shr 2))
        if (z > c) {
            contexts[index] = ZpTables.LESS_LIKELY[state].toByte()
            less(z)
            return 1 - likely
        }
        if (a >= ZpTables.THRESHOLD[state]) contexts[index] = ZpTables.MORE_LIKELY[state].toByte()
        more(z)
        return likely
    }

    /** A bit with no learned odds. */
    fun plain(): Int = even(0x8000 + (a shr 1))

    fun sign(): Int = even(0x8000 + 3 * a / 8)

    private fun even(z: Int): Int = if (z > c) { less(z); 1 } else { more(z); 0 }

    private fun more(z: Int) {
        bits--
        a = (z shl 1) and 0xFFFF
        c = ((c shl 1) or ((buffer ushr bits) and 1)) and 0xFFFF
        if (bits < 16) fill()
        fence = minOf(c, 0x7FFF)
    }

    private fun less(z: Int) {
        a = (a + 0x10000 - z) and 0xFFFF
        c = (c + 0x10000 - z) and 0xFFFF
        val shift = Integer.numberOfLeadingZeros((a xor 0xFFFF) shl 16).coerceAtMost(16)
        bits -= shift
        a = (a shl shift) and 0xFFFF
        c = ((c shl shift) or ((buffer ushr bits) and ((1 shl shift) - 1))) and 0xFFFF
        if (bits < 16) fill()
        fence = minOf(c, 0x7FFF)
    }
}

internal object Bzz {
    fun decode(b: ByteArray, from: Int, to: Int): ByteArray {
        val zp = ZpDecoder(b, from, to)
        val contexts = ByteArray(300)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            var size = 1
            while (size < 1 shl 24) size = (size shl 1) or zp.plain()
            size -= 1 shl 24
            if (size == 0) break
            require(size <= 4 * 1024 * 1024 && out.size() < 64 * 1024 * 1024) { "Damaged DjVu directory" }
            out.write(block(zp, contexts, size))
        }
        return out.toByteArray()
    }

    private fun block(zp: ZpDecoder, contexts: ByteArray, size: Int): ByteArray {
        val shift = if (zp.plain() == 0) 0 else if (zp.plain() == 0) 1 else 2
        val order = IntArray(256) { it }
        val counts = IntArray(4)
        var add = 4
        var last = 3
        var marker = -1
        val sorted = ByteArray(size)
        for (i in 0 until size) {
            require(!zp.exhausted) { "Damaged DjVu directory" }
            val level = minOf(last, 2)
            val rank = when {
                zp.bit(contexts, level) == 1 -> 0
                zp.bit(contexts, 3 + level) == 1 -> 1
                else -> {
                    var offset = 6
                    var found = 256
                    for (n in 1..7) {
                        if (zp.bit(contexts, offset) == 1) {
                            var v = 1
                            while (v < 1 shl n) v = (v shl 1) or zp.bit(contexts, offset + v)
                            found = v
                            break
                        }
                        offset += 1 shl n
                    }
                    // v carries its own leading bit, so 2 to 255 are already in place.
                    found
                }
            }
            last = rank
            if (rank == 256) { marker = i; continue }
            val symbol = order[rank]
            sorted[i] = symbol.toByte()
            add += add shr shift
            if (add > 0x10000000) { add = add shr 24; for (k in 0..3) counts[k] = counts[k] shr 24 }
            val weight = add + if (rank < 4) counts[rank] else 0
            var place = rank
            while (place >= 4) { order[place] = order[place - 1]; place-- }
            while (place > 0 && weight >= counts[place - 1]) { order[place] = order[place - 1]; counts[place] = counts[place - 1]; place-- }
            order[place] = symbol
            counts[place] = weight
        }
        require(marker >= 0) { "Damaged DjVu directory" }
        val seen = IntArray(256)
        val rank = IntArray(size)
        for (i in 0 until size) if (i != marker) { val v = sorted[i].toInt() and 0xFF; rank[i] = seen[v]++ }
        val start = IntArray(256)
        var sum = 1
        for (v in 0..255) { start[v] = sum; sum += seen[v] }
        val out = ByteArray(size - 1)
        var follow = 0
        for (i in size - 2 downTo 0) {
            require(follow != marker) { "Damaged DjVu directory" }
            out[i] = sorted[follow]
            val v = sorted[follow].toInt() and 0xFF
            follow = start[v] + rank[follow]
        }
        return out
    }
}

/** A black shape; row 0 is the bottom row. */
internal class Shape(val width: Int, val height: Int) {
    val data = ByteArray(maxOf(width, 0) * maxOf(height, 0))

    fun at(row: Int, column: Int): Int = if (row < 0 || row >= height || column < 0 || column >= width) 0 else data[row * width + column].toInt()

    fun cropped(): Shape {
        var left = width; var right = -1; var low = height; var high = -1
        for (y in 0 until height) for (x in 0 until width) if (data[y * width + x].toInt() != 0) {
            if (x < left) left = x; if (x > right) right = x; if (y < low) low = y; if (y > high) high = y
        }
        if (right < 0) return Shape(0, 0)
        if (left == 0 && low == 0 && right == width - 1 && high == height - 1) return this
        val out = Shape(right - left + 1, high - low + 1)
        for (y in 0 until out.height) System.arraycopy(data, (y + low) * width + left, out.data, y * out.width, out.width)
        return out
    }
}

/** Shapes of a scanned page (or a shared dictionary of them). */
internal class Jb2(private val zp: ZpDecoder, private val inherited: List<Shape>, private val isPage: Boolean) {
    class Placed(val shape: Shape, val x: Int, val y: Int)

    private class Numbers {
        var odds = ByteArray(64); var left = IntArray(64); var right = IntArray(64); var size = 2
        fun reset() { odds.fill(0); left.fill(0); right.fill(0); size = 2 }
        fun child(node: Int, high: Boolean): Int {
            val side = if (high) right else left
            if (side[node] != 0) return side[node]
            if (size == odds.size) { odds = odds.copyOf(size * 2); left = left.copyOf(size * 2); right = right.copyOf(size * 2) }
            (if (high) right else left)[node] = size
            return size++
        }
    }

    var width = 0; var height = 0
    val shapes = ArrayList<Shape>()
    val placed = ArrayList<Placed>()

    private val recordType = Numbers(); private val imageSize = Numbers(); private val shapeWidth = Numbers(); private val shapeHeight = Numbers()
    private val inheritSize = Numbers(); private val shapeIndex = Numbers(); private val widthChange = Numbers(); private val heightChange = Numbers()
    private val absoluteX = Numbers(); private val absoluteY = Numbers(); private val commentLength = Numbers(); private val commentByte = Numbers()
    private val lineX = Numbers(); private val lineY = Numbers(); private val nextX = Numbers(); private val nextY = Numbers()
    private val resettable = listOf(recordType, shapeWidth, shapeHeight, shapeIndex, widthChange, heightChange, absoluteX, absoluteY, commentLength, commentByte, lineX, lineY, nextX, nextY)
    private val direct = ByteArray(1024); private val refined = ByteArray(2048); private val newLine = ByteArray(1); private val flag = ByteArray(1)
    private var firstLeft = -1; private var firstBottom = 0; private var lastRight = 0
    private val baseline = IntArray(3); private var baselineAt = -1
    private var work = 0L

    private fun number(n: Numbers, from: Int, to: Int): Int {
        var low = from; var high = to; var negative = false; var cutoff = 0; var phase = 1; var range = -1; var node = 1
        while (range != 1) {
            val up = if (low >= cutoff) true else if (high >= cutoff) zp.bit(n.odds, node) == 1 else false
            node = n.child(node, up)
            when (phase) {
                1 -> { negative = !up; if (negative) { val t = -low - 1; low = -high - 1; high = t }; phase = 2; cutoff = 1 }
                2 -> if (up) cutoff = cutoff * 2 + 1 else { phase = 3; range = (cutoff + 1) / 2; if (range == 1) cutoff = 0 else cutoff -= range / 2 }
                else -> { range = maxOf(range / 2, 1); if (range != 1) cutoff += if (up) range / 2 else -(range / 2) else if (!up) cutoff-- }
            }
        }
        return if (negative) -cutoff - 1 else cutoff
    }

    private fun blank(w: Int, h: Int): Shape {
        require(w in 0..30_000 && h in 0..30_000 && w.toLong() * h <= 64_000_000) { "Damaged DjVu page" }
        work += w.toLong() * h
        require(work < 400_000_000L && !zp.exhausted) { "Damaged DjVu page" }
        return Shape(w, h)
    }

    private fun newShape(): Shape {
        val s = blank(number(shapeWidth, 0, MAX), number(shapeHeight, 0, MAX))
        for (row in s.height - 1 downTo 0) {
            var two = (s.at(row + 2, 0) shl 1) or s.at(row + 2, 1)
            var one = (s.at(row + 1, 0) shl 2) or (s.at(row + 1, 1) shl 1) or s.at(row + 1, 2)
            var zero = 0
            for (column in 0 until s.width) {
                val bit = zp.bit(direct, (two shl 7) or (one shl 2) or zero)
                s.data[row * s.width + column] = bit.toByte()
                two = ((two shl 1) and 7) or s.at(row + 2, column + 2)
                one = ((one shl 1) and 31) or s.at(row + 1, column + 3)
                zero = ((zero shl 1) and 3) or bit
            }
        }
        return s
    }

    private fun known(): Shape {
        require(shapes.isNotEmpty()) { "Damaged DjVu page" }
        return shapes[number(shapeIndex, 0, shapes.size - 1)]
    }

    private fun changedShape(): Shape {
        val m = known()
        val s = blank(m.width + number(widthChange, -MAX - 1, MAX), m.height + number(heightChange, -MAX - 1, MAX))
        val rows = ((m.height - 1) shr 1) - ((s.height - 1) shr 1)
        val columns = ((m.width - 1) shr 1) - ((s.width - 1) shr 1)
        for (row in s.height - 1 downTo 0) {
            val r = row + rows
            var above = (s.at(row + 1, 0) shl 1) or s.at(row + 1, 1)
            var middle = (m.at(r, columns - 1) shl 2) or (m.at(r, columns) shl 1) or m.at(r, columns + 1)
            var below = (m.at(r - 1, columns - 1) shl 2) or (m.at(r - 1, columns) shl 1) or m.at(r - 1, columns + 1)
            var before = 0
            for (column in 0 until s.width) {
                val bit = zp.bit(refined, (above shl 8) or (before shl 7) or (m.at(r + 1, column + columns) shl 6) or (middle shl 3) or below)
                s.data[row * s.width + column] = bit.toByte()
                above = ((above shl 1) and 7) or s.at(row + 1, column + 2)
                middle = ((middle shl 1) and 7) or m.at(r, column + columns + 2)
                below = ((below shl 1) and 7) or m.at(r - 1, column + columns + 2)
                before = bit
            }
        }
        return s
    }

    private fun place(s: Shape) {
        val x: Int; val y: Int
        if (zp.bit(newLine, 0) == 1) {
            x = firstLeft + number(lineX, -MAX - 1, MAX)
            y = firstBottom + number(lineY, -MAX - 1, MAX) - s.height + 1
            firstLeft = x; firstBottom = y
            baseline.fill(y)
        } else {
            x = lastRight + number(nextX, -MAX - 1, MAX)
            val (a, b, c) = baseline
            y = maxOf(minOf(a, b), minOf(maxOf(a, b), c)) + number(nextY, -MAX - 1, MAX)
        }
        baselineAt = (baselineAt + 1) % 3
        baseline[baselineAt] = y
        lastRight = x + s.width - 1
        placed.add(Placed(s, x, y))
    }

    fun read(): Jb2 {
        var type = number(recordType, 0, 11)
        if (type == 9) {
            val count = number(inheritSize, 0, MAX)
            require(count <= inherited.size) { "Missing shared DjVu shapes" }
            shapes.addAll(inherited.subList(0, count))
            type = number(recordType, 0, 11)
        }
        width = number(imageSize, 0, MAX); height = number(imageSize, 0, MAX)
        firstBottom = height - 1
        require(zp.bit(flag, 0) == 0) { "Damaged DjVu page" }
        while (true) {
            require(!zp.exhausted && shapes.size < 500_000 && placed.size < 1_000_000) { "Damaged DjVu page" }
            type = number(recordType, 0, 11)
            if (!isPage && type !in setOf(2, 5, 9, 10, 11)) throw IllegalArgumentException("Damaged DjVu dictionary")
            when (type) {
                1 -> newShape().let { place(it); shapes.add(it.cropped()) }
                2 -> shapes.add(newShape().cropped())
                3 -> place(newShape())
                4 -> changedShape().let { place(it); shapes.add(it.cropped()) }
                5 -> shapes.add(changedShape().cropped())
                6 -> place(changedShape())
                7 -> place(known())
                8 -> newShape().let { placed.add(Placed(it, number(absoluteX, 1, width) - 1, number(absoluteY, 1, height) - it.height)) }
                9 -> resettable.forEach { it.reset() }
                10 -> repeat(number(commentLength, 0, MAX)) { require(!zp.exhausted) { "Damaged DjVu page" }; number(commentByte, 0, 255) }
                11 -> return this
                else -> throw IllegalArgumentException("Damaged DjVu page")
            }
        }
    }

    private companion object { const val MAX = 262142 }
}

/** A wavelet-compressed picture that arrives in several chunks. */
internal class Iw44 {
    var width = 0; private set
    var height = 0; private set
    private var planes = emptyList<Plane>()
    private var delay = 0
    private var halfColour = false
    private var slices = 0

    private class Plane(val width: Int, val height: Int) {
        val across = (width + 31) / 32
        val down = (height + 31) / 32
        val values = ShortArray(across * down * 1024)
        private val low = intArrayOf(0x4000, 0x8000, 0x8000, 0x10000, 0x10000, 0x10000, 0x10000, 0x10000, 0x10000, 0x10000, 0x10000, 0x10000, 0x20000, 0x20000, 0x20000, 0x20000)
        private val high = intArrayOf(0, 0x20000, 0x20000, 0x40000, 0x40000, 0x40000, 0x80000, 0x40000, 0x40000, 0x80000)
        private var band = 0
        private val blockOdds = ByteArray(1); private val bucketOdds = ByteArray(80); private val startOdds = ByteArray(16); private val growOdds = ByteArray(1)
        private val state = Array(16) { ByteArray(16) }
        private val bucketState = IntArray(16)

        fun slice(zp: ZpDecoder) {
            val from = FIRST[band]; val to = LAST[band]
            val active = if (band == 0) low.any { it in 1..0x7FFF } else high[band] in 1..0x7FFF
            if (active) for (block in 0 until across * down) {
                block(zp, block * 1024, from, to)
            }
            high[band] = high[band] shr 1
            if (band == 0) for (i in 0..15) low[i] = low[i] shr 1
            band = (band + 1) % 10
        }

        private fun block(zp: ZpDecoder, base: Int, from: Int, to: Int) {
            var all = 0
            for (n in 0..to - from) {
                var any = 0
                for (k in 0..15) {
                    val s = if (band == 0 && low[k] !in 1..0x7FFF) ZERO else if (values[base + (from + n) * 16 + k].toInt() == 0) UNKNOWN else ACTIVE
                    state[n][k] = s.toByte(); any = any or s
                }
                bucketState[n] = any; all = all or any
            }
            val decode = to - from + 1 < 16 || all and ACTIVE != 0 || (all and UNKNOWN != 0 && zp.bit(blockOdds, 0) == 1)
            if (decode) {
                for (n in 0..to - from) if (bucketState[n] and UNKNOWN != 0) {
                    var context = 0
                    if (band != 0) { for (j in 0..3) if (values[base + 4 * (from + n) + j].toInt() != 0) context++; if (context == 4) context = 3 }
                    if (all and ACTIVE != 0) context = context or 4
                    if (zp.bit(bucketOdds, context + band * 8) == 1) bucketState[n] = bucketState[n] or NEW
                }
                for (n in 0..to - from) if (bucketState[n] and NEW != 0) {
                    val shift = if (bucketState[n] and ACTIVE != 0) 8 else 0
                    var waiting = state[n].count { it.toInt() and UNKNOWN != 0 }
                    for (k in 0..15) if (state[n][k].toInt() and UNKNOWN != 0) {
                        if (zp.bit(startOdds, shift + minOf(waiting, 7)) == 1) {
                            val step = if (band == 0) low[k] else high[band]
                            val v = step + (step shr 1) - (step shr 3)
                            values[base + (from + n) * 16 + k] = (if (zp.sign() == 1) -v else v).toShort()
                            waiting = 0
                        }
                        if (waiting > 0) waiting--
                    }
                }
            }
            if (all and ACTIVE != 0) for (n in 0..to - from) for (k in 0..15) if (state[n][k].toInt() and ACTIVE != 0) {
                val at = base + (from + n) * 16 + k
                val step = if (band == 0) low[k] else high[band]
                var size = Math.abs(values[at].toInt())
                val up = if (size <= 3 * step) { val d = zp.bit(growOdds, 0); size += step shr 2; d } else zp.sign()
                size += if (up == 1) step shr 1 else (step shr 1) - step
                values[at] = (if (values[at] < 0) -size else size).toShort()
            }
        }

        /** Rebuilds the plane, optionally at a half, quarter or eighth of its size. */
        fun build(sub: Int): Triple<ShortArray, Int, Int> {
            val side = 32 / sub
            val stride = across * side
            val out = ShortArray(stride * down * side)
            val count = 1024 / (sub * sub)
            val place = IntArray(count) { i ->
                var row = 0; var column = 0
                for (bit in 0..4) { column = column or (((i shr (2 * bit)) and 1) shl (4 - bit)); row = row or (((i shr (2 * bit + 1)) and 1) shl (4 - bit)) }
                row / sub * stride + column / sub
            }
            for (by in 0 until down) for (bx in 0 until across) {
                val from = (by * across + bx) * 1024; val to = by * side * stride + bx * side
                for (i in 0 until count) out[to + place[i]] = values[from + i]
            }
            val w = (width + sub - 1) / sub; val h = (height + sub - 1) / sub
            var scale = 16 / sub
            while (scale >= 1) {
                for (x in 0 until w step scale) lift(out, x, scale * stride, (h - 1) / scale)
                for (y in 0 until h step scale) lift(out, y * stride, scale, (w - 1) / scale)
                scale = scale shr 1
            }
            return Triple(out, w, h)
        }

        private fun lift(d: ShortArray, at: Int, step: Int, last: Int) {
            var p1 = 0; var n1 = 0
            var n3 = if (last >= 1) d[at + step].toInt() else 0
            var k = 0
            while (k <= last) {
                val p3 = p1; p1 = n1; n1 = n3
                n3 = if (k + 3 <= last) d[at + (k + 3) * step].toInt() else 0
                val i = at + k * step
                d[i] = (d[i] - ((9 * (p1 + n1) - p3 - n3 + 16) shr 5)).toShort()
                k += 2
            }
            k = 1
            while (k <= last) {
                val i = at + k * step
                val before = d[i - step].toInt()
                d[i] = when {
                    k == last -> d[i] + before
                    k >= 3 && k + 3 <= last -> d[i] + ((9 * (before + d[i + step]) - d[i - 3 * step] - d[i + 3 * step] + 8) shr 4)
                    else -> d[i] + ((before + d[i + step] + 1) shr 1)
                }.toShort()
                k += 2
            }
        }
    }

    fun chunk(b: ByteArray, from: Int, to: Int) {
        var at = from + 2
        val count = b[from + 1].toInt() and 0xFF
        if (b[from].toInt() == 0) {
            val grey = b[at].toInt() and 0x80 != 0
            val minor = b[at + 1].toInt() and 0xFF
            width = b.be16(at + 2); height = b.be16(at + 4)
            require(width > 0 && height > 0 && width.toLong() * height <= 60_000_000) { "DjVu picture is too large" }
            val colour = b[at + 6].toInt() and 0xFF
            at += 7
            delay = if (minor >= 2) colour and 0x7F else 0
            halfColour = minor >= 2 && colour and 0x80 == 0 && !grey
            slices = 0
            planes = if (grey) listOf(Plane(width, height)) else listOf(Plane(width, height), Plane(width, height), Plane(width, height))
        }
        require(planes.isNotEmpty()) { "Damaged DjVu picture" }
        val zp = ZpDecoder(b, at, to)
        repeat(count) {
            // Running out of data is normal here: encoders leave out what would change nothing.
            require(slices++ < 1_000) { "Damaged DjVu picture" }
            planes[0].slice(zp)
            if (planes.size == 3 && slices > delay) { planes[1].slice(zp); planes[2].slice(zp) }
        }
    }

    /** The picture as colours, top row first. */
    fun picture(sub: Int): Raster {
        fun level(v: Short) = ((v + 32) shr 6).coerceIn(-128, 127)
        val (light, w, h) = planes[0].build(sub)
        val stride = light.size / (planes[0].down * (32 / sub))
        val out = IntArray(w * h)
        if (planes.size == 1) {
            for (y in 0 until h) for (x in 0 until w) { val g = 127 - level(light[y * stride + x]); out[(h - 1 - y) * w + x] = argb(g, g, g) }
            return Raster(w, h, out)
        }
        // The colour is always stored in full size, but may be meant to be read at half size.
        val reduce = if (halfColour && sub == 1) 2 else sub
        val double = halfColour && sub == 1
        val (blue, cw, ch) = planes[1].build(reduce)
        val red = planes[2].build(reduce).first
        val colourStride = blue.size / (planes[1].down * (32 / reduce))
        for (y in 0 until h) for (x in 0 until w) {
            val c = minOf(if (double) y / 2 else y, ch - 1) * colourStride + minOf(if (double) x / 2 else x, cw - 1)
            val l = level(light[y * stride + x]); val b = level(blue[c]); val r = level(red[c])
            val t2 = r + (r shr 1); val t3 = l + 128 - (b shr 2)
            out[(h - 1 - y) * w + x] = argb(l + 128 + t2, t3 - (t2 shr 1), t3 + (b shl 1))
        }
        return Raster(w, h, out)
    }

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private companion object {
        val FIRST = intArrayOf(0, 1, 2, 3, 4, 8, 12, 16, 32, 48)
        val LAST = intArrayOf(0, 1, 2, 3, 7, 11, 15, 31, 47, 63)
        const val ZERO = 1; const val ACTIVE = 2; const val NEW = 4; const val UNKNOWN = 8
    }
}

/** A DjVu book. Pages are decoded only when they are shown. */
class DjvuFile(private val b: ByteArray) {
    private class Chunk(val id: String, val from: Int, val to: Int)

    private val pages = ArrayList<Int>()
    private val shared = HashMap<String, Int>()

    init {
        require(b.ascii(0, 8) == "AT&TFORM") { "Not a DjVu file" }
        if (b.ascii(12, 4) == "DJVU") pages.add(4) else {
            require(b.ascii(12, 4) == "DJVM") { "Not a DjVu book" }
            val dir = chunks(4).firstOrNull { it.id == "DIRM" } ?: throw IllegalArgumentException("This DjVu book has no page list")
            val count = b.be16(dir.from + 1)
            // The other kind keeps every page in its own file next to this one.
            require(b[dir.from].toInt() and 0x80 != 0) { "The pages of this DjVu book are in separate files" }
            val info = Bzz.decode(b, dir.from + 3 + count * 4, dir.to)
            var text = count * 4
            fun word(): String { var end = text; while (end < info.size && info[end].toInt() != 0) end++; return String(info, text, end - text, Charsets.UTF_8).also { text = end + 1 } }
            for (i in 0 until count) {
                val flags = info[count * 3 + i].toInt() and 0xFF
                val id = word()
                if (flags and 0x80 != 0) word()
                if (flags and 0x40 != 0) word()
                val at = b.be32(dir.from + 3 + i * 4)
                if (at !in 0..b.size - 12) continue
                if (flags and 0x3F == 1) pages.add(at) else shared[id] = at
            }
        }
        require(pages.isNotEmpty()) { "No pages in this DjVu file" }
    }

    val pageCount get() = pages.size

    /** The chunks of the FORM at [at]. */
    private fun chunks(at: Int): List<Chunk> {
        if (b.ascii(at, 4) != "FORM") return emptyList()
        val end = minOf(b.size.toLong(), at + 8L + b.be32(at + 4)).toInt()
        val out = ArrayList<Chunk>()
        var i = at + 12
        while (i + 8 <= end) {
            val size = b.be32(i + 4)
            if (size < 0) break
            out.add(Chunk(b.ascii(i, 4), i + 8, minOf(end.toLong(), i + 8L + size).toInt()))
            i += 8 + size + (size and 1)
            if (i < 0) break
        }
        return out
    }

    private fun turned(info: Chunk) = info.to - info.from > 9 && (b[info.from + 9].toInt() and 7) in 5..6

    fun size(page: Int): Pair<Int, Int> {
        val info = chunks(pages[page]).firstOrNull { it.id == "INFO" } ?: return 612 to 792
        val w = b.be16(info.from).coerceAtLeast(1); val h = b.be16(info.from + 2).coerceAtLeast(1)
        return if (turned(info)) h to w else w to h
    }

    private fun dictionary(list: List<Chunk>, depth: Int = 0): List<Shape> {
        if (depth > 8) return emptyList()
        list.firstOrNull { it.id == "Djbz" }?.let { c ->
            val above = list.filter { it.id == "INCL" }.flatMap { i -> included(i)?.let { dictionary(it, depth + 1) }.orEmpty() }
            return Jb2(ZpDecoder(b, c.from, c.to), above, false).read().shapes
        }
        for (i in list) if (i.id == "INCL") included(i)?.let { dictionary(it, depth + 1) }?.takeIf { it.isNotEmpty() }?.let { return it }
        return emptyList()
    }

    private fun included(c: Chunk) = shared[String(b, c.from, c.to - c.from, Charsets.UTF_8).trimEnd('\u0000', '\n')]?.let { chunks(it) }

    /** Draws a page into [width] × [height] colours. */
    fun render(page: Int, width: Int, height: Int): IntArray {
        val list = chunks(pages[page])
        val info = list.firstOrNull { it.id == "INFO" } ?: throw IllegalArgumentException("Damaged DjVu page")
        val turn = if (info.to - info.from > 9) b[info.from + 9].toInt() and 7 else 1
        val fullWidth = b.be16(info.from).coerceAtLeast(1); val fullHeight = b.be16(info.from + 2).coerceAtLeast(1)
        val w = if (turn in 5..6) height else width; val h = if (turn in 5..6) width else height
        val out = IntArray(w * h) { -1 }
        layer(list, "BG44", w)?.let { stretch(it, out, w, h) }
        require(list.none { it.id == "Smmr" }) { "This page uses fax compression" }
        list.firstOrNull { it.id == "Sjbz" }?.let { mask ->
            val jb2 = Jb2(ZpDecoder(b, mask.from, mask.to), dictionary(list), true).read()
            paint(jb2, list, out, w, h, if (jb2.width > 0) jb2.width else fullWidth, if (jb2.height > 0) jb2.height else fullHeight)
        }
        if (turn !in listOf(2, 5, 6)) return out
        val turned = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) turned[y * width + x] = when (turn) { 2 -> out[(h - 1 - y) * w + (w - 1 - x)]; 5 -> out[(h - 1 - x) * w + y]; else -> out[x * w + (w - 1 - y)] }
        return turned
    }

    private fun layer(list: List<Chunk>, id: String, target: Int): Raster? {
        val parts = list.filter { it.id == id }.ifEmpty { return null }
        val picture = Iw44()
        parts.forEach { picture.chunk(b, it.from, it.to) }
        var sub = 1
        while (sub < 8 && picture.width / (sub * 2) >= target) sub *= 2
        return picture.picture(sub)
    }

    private fun stretch(from: Raster, out: IntArray, w: Int, h: Int) {
        for (y in 0 until h) {
            val fy = ((y + 0.5f) * from.height / h - 0.5f).coerceIn(0f, from.height - 1f); val y0 = fy.toInt(); val y1 = minOf(y0 + 1, from.height - 1); val ky = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) * from.width / w - 0.5f).coerceIn(0f, from.width - 1f); val x0 = fx.toInt(); val x1 = minOf(x0 + 1, from.width - 1)
                out[y * w + x] = blend(blend(from.argb[y0 * from.width + x0], from.argb[y0 * from.width + x1], fx - x0), blend(from.argb[y1 * from.width + x0], from.argb[y1 * from.width + x1], fx - x0), ky)
            }
        }
    }

    private fun blend(a: Int, b: Int, k: Float): Int {
        fun mix(s: Int) = (((a shr s) and 0xFF) * (1 - k) + ((b shr s) and 0xFF) * k + 0.5f).toInt() shl s
        return (0xFF shl 24) or mix(16) or mix(8) or mix(0)
    }

    private fun paint(jb2: Jb2, list: List<Chunk>, out: IntArray, w: Int, h: Int, fullWidth: Int, fullHeight: Int) {
        val picture = layer(list, "FG44", w)
        var palette = IntArray(0); var chosen = ByteArray(0)
        list.firstOrNull { it.id == "FGbz" }?.let { c ->
            val count = b.be16(c.from + 1)
            palette = IntArray(count) { i -> val p = c.from + 3 + i * 3; (0xFF shl 24) or ((b[p + 2].toInt() and 0xFF) shl 16) or ((b[p + 1].toInt() and 0xFF) shl 8) or (b[p].toInt() and 0xFF) }
            if (b[c.from].toInt() and 0x80 != 0) chosen = Bzz.decode(b, c.from + 3 + count * 3 + 3, c.to)
        }
        // Coverage is counted per screen dot, so small text stays smooth.
        val cover = IntArray(w * h); val colour = IntArray(w * h)
        val column = IntArray(fullWidth) { (it.toLong() * w / fullWidth).toInt() }
        val line = IntArray(fullHeight) { ((fullHeight - 1 - it).toLong() * h / fullHeight).toInt() }
        jb2.placed.forEachIndexed { index, p ->
            val at = if (chosen.size >= index * 2 + 2) chosen.be16(index * 2) else 0
            val ink = palette.getOrElse(at) { 0xFF shl 24 }
            for (y in maxOf(0, -p.y) until minOf(p.shape.height, fullHeight - p.y)) {
                val row = line[p.y + y] * w; val from = y * p.shape.width
                for (x in maxOf(0, -p.x) until minOf(p.shape.width, fullWidth - p.x)) if (p.shape.data[from + x].toInt() != 0) { val t = row + column[p.x + x]; cover[t]++; colour[t] = ink }
            }
        }
        val dots = maxOf(1f, fullWidth.toFloat() / w) * maxOf(1f, fullHeight.toFloat() / h)
        if (fullWidth >= w) {
            for (i in out.indices) if (cover[i] > 0) out[i] = blend(out[i], ink(picture, colour, i, w, h), minOf(1f, cover[i] / dots))
        } else for (i in out.indices) {
            // The page is smaller than the screen: look each dot up instead.
            val t = line[(fullHeight - 1 - ((i / w).toLong() * fullHeight / h)).toInt()] * w + column[((i % w).toLong() * fullWidth / w).toInt()]
            if (cover[t] > 0) out[i] = ink(picture, colour, t, w, h)
        }
    }

    private fun ink(picture: Raster?, colour: IntArray, i: Int, w: Int, h: Int) =
        if (picture == null) colour[i] else picture.argb[(i / w).toLong().times(picture.height).div(h).toInt() * picture.width + (i % w).toLong().times(picture.width).div(w).toInt()]
}
