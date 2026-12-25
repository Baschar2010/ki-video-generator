package de.ki.videogenerator.pipeline

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Minimal WAV concatenation for 16-bit PCM files sharing the same format.
 * Used to join per-line TTS output into one dialogue track per scene.
 */
object WavConcatenator {

    data class WavFormat(val sampleRate: Int, val channels: Int, val bitsPerSample: Int)

    private data class WavData(val format: WavFormat, val pcm: ByteArray)

    fun concat(inputs: List<File>, output: File) {
        require(inputs.isNotEmpty()) { "Keine Eingabedateien" }
        val parsed = inputs.map { parse(it) }
        val fmt = parsed.first().format
        parsed.forEach {
            require(it.format == fmt) { "Unterschiedliche WAV-Formate können nicht konkateniert werden" }
        }
        val dataSize = parsed.sumOf { it.pcm.size }
        val byteRate = fmt.sampleRate * fmt.channels * fmt.bitsPerSample / 8

        output.parentFile?.mkdirs()
        output.outputStream().use { out ->
            // RIFF header
            writeStr(out, "RIFF")
            writeInt(out, 36 + dataSize)
            writeStr(out, "WAVE")
            writeStr(out, "fmt ")
            writeInt(out, 16)
            writeShort(out, 1) // PCM
            writeShort(out, fmt.channels)
            writeInt(out, fmt.sampleRate)
            writeInt(out, byteRate)
            writeShort(out, fmt.channels * fmt.bitsPerSample / 8)
            writeShort(out, fmt.bitsPerSample)
            writeStr(out, "data")
            writeInt(out, dataSize)
            parsed.forEach { out.write(it.pcm) }
        }
    }

    private fun parse(file: File): WavData {
        val bytes = file.readBytes()
        require(bytes.size > 44 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE") {
            "Keine RIFF/WAVE-Datei: ${file.name}"
        }
        var pos = 12
        var fmt: WavFormat? = null
        var pcm: ByteArray? = null
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val size = readInt(bytes, pos + 4)
            val dataPos = pos + 8
            if (id == "fmt " && size >= 16) {
                val channels = readShort(bytes, dataPos + 2)
                val rate = readInt(bytes, dataPos + 4)
                val bits = readShort(bytes, dataPos + 14)
                fmt = WavFormat(rate, channels, bits)
            } else if (id == "data") {
                pcm = bytes.copyOfRange(dataPos, minOf(dataPos + size, bytes.size))
            }
            pos = dataPos + size + (size % 2) // chunks are word-aligned
        }
        require(fmt != null && pcm != null) { "Ungültige WAV-Datei: ${file.name}" }
        return WavData(fmt!!, pcm!!)
    }

    private fun writeStr(out: java.io.OutputStream, s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
    private fun writeInt(out: java.io.OutputStream, v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
    private fun writeShort(out: java.io.OutputStream, v: Int) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array())
    private fun readInt(b: ByteArray, off: Int) = ByteBuffer.wrap(b, off, 4).order(ByteOrder.LITTLE_ENDIAN).int
    private fun readShort(b: ByteArray, off: Int) = ByteBuffer.wrap(b, off, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
}
