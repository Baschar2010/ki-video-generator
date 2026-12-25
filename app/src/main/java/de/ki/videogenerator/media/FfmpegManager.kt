package de.ki.videogenerator.media

import android.content.Context
import android.media.MediaMetadataRetriever
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import de.ki.videogenerator.pipeline.WavConcatenator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * FFmpeg wrapper (ffmpeg-kit, LGPL) for on-device video concat, audio mixing
 * and muxing. All heavy work runs off the main thread.
 */
class FfmpegManager(private val context: Context) {

    fun isAvailable(): Boolean = true // bundled via ffmpeg-kit AAR

    fun durationMs(file: File): Long {
        return try {
            MediaMetadataRetriever().use { r ->
                r.setDataSource(file.absolutePath)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            }
        } catch (e: Exception) { 0L }
    }

    suspend fun run(args: List<String>): Pair<Int, String> = withContext(Dispatchers.IO) {
        val cmd = args.joinToString(" ") { "'${it.replace("'", "'\\''")}'" }
        val session = FFmpegKit.execute(cmd)
        val raw = session.output?.toString() ?: ""
        val output = raw.lineSequence().toList().takeLast(50).joinToString("\n")
        val code = session.returnCode?.value ?: -1
        code to output
    }

    /**
     * Concatenate clips and mix per-scene audio + optional music bed.
     * Returns the output file, or null on failure.
     */
    suspend fun assembleVideo(
        clips: List<File>,
        sceneAudio: List<File?>,
        music: File?,
        sfxTracks: List<File> = emptyList(),
        output: File,
    ): File? {
        val work = File(context.cacheDir, "assemble_${System.currentTimeMillis()}")
        work.mkdirs()
        try {
            val durationsMs = clips.map { durationMs(it).coerceAtLeast(1000) }

            // 1) concat video (stream copy; re-encode fallback for mismatched codecs)
            val concatList = File(work, "list.txt")
            concatList.writeText(clips.joinToString("\n") { "file '${it.absolutePath.replace("'", "'\\''")}'" })
            val videoOnly = File(work, "video_only.mp4")
            var (code, _) = run(listOf(
                "-y", "-f", "concat", "-safe", "0", "-i", concatList.absolutePath,
                "-c", "copy", videoOnly.absolutePath
            ))
            if (code != 0) {
                val res = run(listOf(
                    "-y", "-f", "concat", "-safe", "0", "-i", concatList.absolutePath,
                    "-c:v", "mpeg4", "-q:v", "4",
                    "-c:a", "aac", videoOnly.absolutePath
                ))
                code = res.first
                if (code != 0) return null
            }

            // 2) full-length audio bed
            val audioOut = File(work, "mixed.wav")
            val hasAudio = buildAudio(sceneAudio, music, durationsMs, audioOut)
            if (!hasAudio && sfxTracks.isEmpty()) {
                videoOnly.copyTo(output, overwrite = true)
                return output
            }

            // 2b) mix SFX bed under the main audio
            var finalAudio = audioOut
            if (sfxTracks.isNotEmpty()) {
                val sfxBed = File(work, "sfx_bed.wav")
                if (buildSfxBed(sfxTracks, durationsMs.sum(), sfxBed)) {
                    val mixed2 = File(work, "final_audio.wav")
                    val (cs, _) = if (hasAudio) {
                        run(listOf(
                            "-i", audioOut.absolutePath, "-i", sfxBed.absolutePath,
                            "-filter_complex", "[0:a][1:a]amix=inputs=2:duration=first:normalize=0[aout]",
                            "-map", "[aout]", mixed2.absolutePath
                        ))
                    } else {
                        run(listOf("-y", "-i", sfxBed.absolutePath, mixed2.absolutePath))
                    }
                    if (cs == 0) finalAudio = mixed2 else finalAudio = sfxBed
                }
            }

            // 3) mux
            val (c2, _) = run(listOf(
                "-y", "-i", videoOnly.absolutePath, "-i", finalAudio.absolutePath,
                "-c:v", "copy", "-c:a", "aac", "-b:a", "192k",
                "-shortest", output.absolutePath
            ))
            if (c2 != 0) {
                videoOnly.copyTo(output, overwrite = true)
                return output
            }
            return output
        } finally {
            work.deleteRecursively()
        }
    }

    /**
     * Builds one WAV matching the total duration: each scene gets its dialogue
     * track if present, otherwise a slice of the music bed (looped), otherwise
     * silence. Segments are normalized to WAV and concatenated natively.
     */
    /**
     * Loops each SFX file to the full duration, attenuates it and amixes all
     * of them into one bed.
     */
    private suspend fun buildSfxBed(sfx: List<File>, totalMs: Long, out: File): Boolean {
        val totalSec = totalMs / 1000.0
        val args = mutableListOf<String>()
        sfx.forEach { args += listOf("-stream_loop", "-1", "-i", it.absolutePath) }
        val filter = buildString {
            sfx.forEachIndexed { i, _ -> append("[$i:a]atrim=0:$totalSec,asetpts=PTS-STARTPTS,volume=0.3[s$i];") }
            append(sfx.indices.joinToString("") { "[s$it]" })
            append("amix=inputs=${sfx.size}:duration=longest:normalize=0[aout]")
        }
        args += listOf("-filter_complex", filter, "-map", "[aout]", "-t", "$totalSec", out.absolutePath)
        val (code, _) = run(args)
        return code == 0 && out.exists() && out.length() > 100
    }

    private suspend fun buildAudio(
        sceneAudio: List<File?>,
        music: File?,
        durationsMs: List<Long>,
        out: File,
    ): Boolean {
        if (sceneAudio.none { it != null } && music == null) return false

        val segDir = File(out.parentFile, "segs_${System.currentTimeMillis()}").apply { mkdirs() }
        val segments = mutableListOf<File>()
        try {
            sceneAudio.forEachIndexed { i, audio ->
                val dur = durationsMs.getOrElse(i) { 0L }
                if (dur <= 0) return@forEachIndexed
                val seg = File(segDir, "seg_$i.wav")
                val args = mutableListOf<String>()
                val src = audio ?: music
                if (src == null) {
                    args += listOf("-y", "-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo")
                } else {
                    if (audio == null) args += listOf("-stream_loop", "-1") // loop music
                    args += listOf("-i", src.absolutePath)
                }
                args += listOf("-t", "${dur / 1000.0}", "-ar", "44100", "-ac", "2", seg.absolutePath)
                val (code, _) = run(args)
                if (code == 0 && seg.exists() && seg.length() > 100) segments.add(seg)
            }
            if (segments.isEmpty()) return false
            return try {
                WavConcatenator.concat(segments, out)
                true
            } catch (e: Exception) {
                // non-PCM sources slipped through -> ffmpeg concat demuxer
                val list = File(segDir, "a.txt")
                list.writeText(segments.joinToString("\n") { "file '${it.absolutePath}'" })
                val (code, _) = run(listOf("-y", "-f", "concat", "-safe", "0", "-i", list.absolutePath, out.absolutePath))
                code == 0
            }
        } finally {
            segDir.deleteRecursively()
        }
    }
}
