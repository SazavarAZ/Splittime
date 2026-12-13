package ru.fotofinish.splittime.protocol

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/**
 * PNG 8 бит без чересстрочности в непрозрачный RGB на белом.
 * Нужен, чтобы вложить логотип клуба в PDF без Android Bitmap: модульный тест читает тот же файл.
 */
object PngRgb {
    class Image(val width: Int, val height: Int, val rgb: ByteArray)

    fun decode(data: ByteArray): Image? {
        if (data.size < 8 || !data.copyOfRange(0, 8).contentEquals(SIGNATURE)) return null
        var i = 8
        var width = 0
        var height = 0
        var color = -1
        val idat = ByteArrayOutputStream()
        while (i + 12 <= data.size) {
            val len = readInt(data, i)
            if (len < 0 || i + 12L + len > data.size) return null
            val type = String(data, i + 4, 4, Charsets.US_ASCII)
            val start = i + 8
            when (type) {
                "IHDR" -> {
                    if (len < 13) return null
                    width = readInt(data, start)
                    height = readInt(data, start + 4)
                    val bit = data[start + 8].toInt() and 0xFF
                    color = data[start + 9].toInt() and 0xFF
                    val interlace = data[start + 12].toInt() and 0xFF
                    if (bit != 8 || interlace != 0 || width <= 0 || height <= 0) return null
                    if (color != 0 && color != 2 && color != 4 && color != 6) return null
                }
                "IDAT" -> idat.write(data, start, len)
                "IEND" -> i = data.size
            }
            if (type != "IEND") i += 12 + len
        }
        if (width == 0 || color < 0) return null
        val bpp = when (color) {
            0 -> 1
            2 -> 3
            4 -> 2
            else -> 4
        }
        val stride = width * bpp
        val expected = height * (stride + 1)
        val inflated = inflate(idat.toByteArray(), expected) ?: return null
        val rows = unfilter(inflated, height, stride, bpp) ?: return null
        val rgb = ByteArray(width * height * 3)
        var p = 0
        for (row in rows) {
            for (x in 0 until width) {
                val at = x * bpp
                val r: Int
                val g: Int
                val b: Int
                val a: Int
                when (color) {
                    0 -> {
                        r = row[at].toInt() and 0xFF
                        g = r
                        b = r
                        a = 255
                    }
                    2 -> {
                        r = row[at].toInt() and 0xFF
                        g = row[at + 1].toInt() and 0xFF
                        b = row[at + 2].toInt() and 0xFF
                        a = 255
                    }
                    4 -> {
                        r = row[at].toInt() and 0xFF
                        g = r
                        b = r
                        a = row[at + 1].toInt() and 0xFF
                    }
                    else -> {
                        r = row[at].toInt() and 0xFF
                        g = row[at + 1].toInt() and 0xFF
                        b = row[at + 2].toInt() and 0xFF
                        a = row[at + 3].toInt() and 0xFF
                    }
                }
                val cover = a / 255.0
                rgb[p++] = blend(r, cover)
                rgb[p++] = blend(g, cover)
                rgb[p++] = blend(b, cover)
            }
        }
        return Image(width, height, rgb)
    }

    private fun blend(channel: Int, cover: Double): Byte =
        (channel * cover + 255.0 * (1.0 - cover)).toInt().coerceIn(0, 255).toByte()

    private fun unfilter(raw: ByteArray, height: Int, stride: Int, bpp: Int): Array<ByteArray>? {
        if (raw.size < height * (stride + 1)) return null
        val rows = Array(height) { ByteArray(stride) }
        val prev = ByteArray(stride)
        var o = 0
        for (y in 0 until height) {
            val filter = raw[o].toInt() and 0xFF
            o += 1
            val row = raw.copyOfRange(o, o + stride)
            o += stride
            for (x in 0 until stride) {
                val left = if (x >= bpp) row[x - bpp].toInt() and 0xFF else 0
                val up = prev[x].toInt() and 0xFF
                val ul = if (x >= bpp) prev[x - bpp].toInt() and 0xFF else 0
                val value = row[x].toInt() and 0xFF
                val mixed = when (filter) {
                    0 -> value
                    1 -> value + left
                    2 -> value + up
                    3 -> value + (left + up) / 2
                    4 -> value + paeth(left, up, ul)
                    else -> return null
                }
                row[x] = mixed.toByte()
            }
            rows[y] = row
            System.arraycopy(row, 0, prev, 0, stride)
        }
        return rows
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a)
        val pb = kotlin.math.abs(p - b)
        val pc = kotlin.math.abs(p - c)
        return when {
            pa <= pb && pa <= pc -> a
            pb <= pc -> b
            else -> c
        }
    }

    private fun inflate(data: ByteArray, expected: Int): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(data)
            val out = ByteArray(expected)
            var off = 0
            while (!inflater.finished() && off < expected) {
                val n = inflater.inflate(out, off, expected - off)
                if (n <= 0) break
                off += n
            }
            if (off < expected) null else out
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun readInt(data: ByteArray, at: Int): Int {
        if (at + 4 > data.size) return -1
        return ((data[at].toInt() and 0xFF) shl 24) or
            ((data[at + 1].toInt() and 0xFF) shl 16) or
            ((data[at + 2].toInt() and 0xFF) shl 8) or
            (data[at + 3].toInt() and 0xFF)
    }

    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
}
