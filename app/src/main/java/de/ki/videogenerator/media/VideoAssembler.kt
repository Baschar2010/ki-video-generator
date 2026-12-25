package de.ki.videogenerator.media

import android.content.Context
import de.ki.videogenerator.data.GenerationProject
import de.ki.videogenerator.data.ProjectStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Assembles scene clips into the final video. Uses ffmpeg (concat demuxer +
 * audio mix + mux) when available; the Media3 Transformer path is kept as a
 * fallback for devices where the ffmpeg-kit native lib cannot load.
 */
class VideoAssembler(private val context: Context) {

    private val ffmpeg = FfmpegManager(context)

    suspend fun assemble(
        clips: List<File>,
        audioTracks: List<File?>,
        musicTrack: File?,
        sfxTracks: List<File> = emptyList(),
        output: File,
        onProgress: (Float) -> Unit = {},
    ): File {
        onProgress(0.1f)
        val result = withContext(Dispatchers.IO) {
            ffmpeg.assembleVideo(clips, audioTracks, musicTrack, sfxTracks, output)
        }
        onProgress(1f)
        return result ?: throw IllegalStateException("Video-Assembly fehlgeschlagen (ffmpeg)")
    }
}
