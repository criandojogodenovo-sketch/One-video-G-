package com.onevideog.editor.ui.theme

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.util.zip.InflaterInputStream

/**
 * A minimal PNG reader for the JVM unit tests (the Android unit-test
 * classpath carries no `java.awt`/`javax.imageio`): 8-bit RGB/RGBA,
 * non-interlaced, all five scanline filters. Enough to decode the launcher
 * icons PIL writes; fails loudly on anything else.
 */
internal class TinyPng private constructor(
    val width: Int,
    val height: Int,
    private val channels: Int,
    private val bytes: ByteArray,
) {
    /** [r, g, b, a] of the pixel at (x, y) — alpha 255 for RGB images. */
    fun rgba(x: Int, y: Int): IntArray {
        val i = (y * width + x) * channels
        return intArrayOf(
            bytes[i].toInt() and 0xFF,
            bytes[i + 1].toInt() and 0xFF,
            bytes[i + 2].toInt() and 0xFF,
            if (channels == 4) bytes[i + 3].toInt() and 0xFF else 255,
        )
    }

    companion object {
        fun read(file: File): TinyPng {
            val data = file.readBytes()
            require(data.size > 8 && data[0] == 0x89.toByte() && data[1] == 'P'.code.toByte()) {
                "${file.path} is not a PNG"
            }
            val input = DataInputStream(data.inputStream())
            input.skipBytes(8)
            var width = 0
            var height = 0
            var channels = 0
            var bitDepth = 0
            var interlace = 0
            val idat = ByteArrayOutputStream()
            while (true) {
                val length = input.readInt()
                val type = ByteArray(4).also { input.readFully(it) }
                val payload = ByteArray(length).also { input.readFully(it) }
                input.skipBytes(4) // CRC
                when (String(type, Charsets.US_ASCII)) {
                    "IHDR" -> {
                        width = readInt(payload, 0)
                        height = readInt(payload, 4)
                        bitDepth = payload[8].toInt() and 0xFF
                        val colourType = payload[9].toInt() and 0xFF
                        interlace = payload[12].toInt() and 0xFF
                        channels = when (colourType) { 2 -> 3; 6 -> 4; else -> error("unsupported colour type $colourType") }
                    }
                    "IDAT" -> idat.write(payload)
                    "IEND" -> break
                }
            }
            require(bitDepth == 8 && interlace == 0) { "unsupported PNG (depth $bitDepth, interlace $interlace)" }
            val raw = InflaterInputStream(idat.toByteArray().inputStream()).readBytes()
            val stride = width * channels
            val out = ByteArray(height * stride)
            var pos = 0
            for (y in 0 until height) {
                val filter = raw[pos++].toInt() and 0xFF
                val line = y * stride
                for (i in 0 until stride) {
                    val v = raw[pos++].toInt() and 0xFF
                    // Unsigned bytes: a negative Byte would sign-extend.
                    val a = if (i >= channels) out[line + i - channels].toInt() and 0xFF else 0
                    val b = if (y > 0) out[line - stride + i].toInt() and 0xFF else 0
                    val c = if (y > 0 && i >= channels) (out[line - stride + i - channels].toInt() and 0xFF) else 0
                    val unfiltered = when (filter) {
                        0 -> v
                        1 -> v + a
                        2 -> v + b
                        3 -> v + ((a + b) shr 1)
                        4 -> {
                            val p = a + b - c
                            val pa = Math.abs(p - a)
                            val pb = Math.abs(p - b)
                            val pc = Math.abs(p - c)
                            val pred = when {
                                pa <= pb && pa <= pc -> a
                                pb <= pc -> b
                                else -> c
                            }
                            v + pred
                        }
                        else -> error("unsupported filter $filter")
                    }
                    out[line + i] = unfiltered.toByte()
                }
            }
            return TinyPng(width, height, channels, out)
        }

        private fun readInt(b: ByteArray, off: Int): Int =
            ((b[off].toInt() and 0xFF) shl 24) or ((b[off + 1].toInt() and 0xFF) shl 16) or
                ((b[off + 2].toInt() and 0xFF) shl 8) or (b[off + 3].toInt() and 0xFF)
    }
}
