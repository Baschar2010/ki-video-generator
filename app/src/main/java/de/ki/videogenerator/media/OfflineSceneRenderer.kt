package de.ki.videogenerator.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import de.ki.videogenerator.data.SceneSpec
import de.ki.videogenerator.data.VisualStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders a prompt-specific animated storyboard card as an MP4 without network services.
 */
class OfflineSceneRenderer(context: Context) : LocalSceneRenderer {
    private val ffmpeg = FfmpegManager(context)

    override suspend fun render(
        scene: SceneSpec,
        sceneNumber: Int,
        style: VisualStyle,
        width: Int,
        height: Int,
        output: File,
        workDir: File,
    ): File = withContext(Dispatchers.IO) {
        require(width > 0 && height > 0)
        workDir.mkdirs()
        val still = File(workDir, "scene_$sceneNumber.png")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            drawCard(Canvas(bitmap), scene, sceneNumber, style, width, height)
            still.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }

        val duration = scene.durationSec.coerceIn(1.0, 60.0)
        val filter = "zoompan=z='min(zoom+0.001,1.08)':" +
            "x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':d=1:s=${width}x${height}:fps=24," +
            "format=yuv420p"
        val (code, log) = ffmpeg.run(
            listOf(
                "-y", "-loop", "1", "-framerate", "24", "-i", still.absolutePath,
                "-vf", filter,
                "-t", duration.toString(),
                "-an", "-c:v", "mpeg4", "-q:v", "5", "-threads", "2",
                "-movflags", "+faststart", output.absolutePath,
            )
        )
        if (code != 0 || !output.exists() || output.length() < 1_000) {
            throw IllegalStateException("Offline-Video für Szene $sceneNumber fehlgeschlagen: ${log.takeLast(1_000)}")
        }
        still.delete()
        output
    }

    private fun drawCard(
        canvas: Canvas,
        scene: SceneSpec,
        sceneNumber: Int,
        style: VisualStyle,
        width: Int,
        height: Int,
    ) {
        val palette = palette(style, sceneNumber)
        val scale = minOf(width, height).toFloat()
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                palette.first, palette.second, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), background)

        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.third
            alpha = 52
            style = Paint.Style.STROKE
            strokeWidth = scale * 0.006f
        }
        canvas.drawCircle(width * 0.82f, height * 0.2f, scale * 0.2f, accent)
        canvas.drawCircle(width * 0.82f, height * 0.2f, scale * 0.29f, accent)
        accent.style = Paint.Style.FILL
        accent.alpha = 28
        canvas.drawCircle(width * 0.12f, height * 0.9f, scale * 0.24f, accent)

        val margin = width * 0.09f
        val labelPaint = textPaint(scale * 0.027f, palette.third, bold = true)
        canvas.drawText("KOSTENLOS  ·  OFFLINE", margin, height * 0.13f, labelPaint)
        canvas.drawText("SZENE %02d".format(sceneNumber), margin, height * 0.22f, labelPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.third
            strokeWidth = scale * 0.008f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(margin, height * 0.27f, margin + width * 0.16f, height * 0.27f, linePaint)

        val headline = scene.title.ifBlank { scene.visualPrompt.trim().takeWords(7) }
        val titlePaint = textPaint(scale * 0.075f, Color.WHITE, bold = true)
        val titleBottom = drawWrappedText(
            canvas, headline, titlePaint, margin, height * 0.40f,
            width - 2 * margin, scale * 0.09f, maxLines = 3,
        )

        val body = scene.visualPrompt
            .replace(Regex("\\s+"), " ")
            .take(260)
        val bodyPaint = textPaint(scale * 0.035f, Color.rgb(228, 233, 242))
        drawWrappedText(
            canvas, body, bodyPaint, margin, maxOf(height * 0.59f, titleBottom + scale * 0.06f),
            width - 2 * margin, scale * 0.048f, maxLines = 5,
        )

        val footerPaint = textPaint(scale * 0.025f, Color.rgb(190, 202, 220))
        canvas.drawText(
            "${style.label.uppercase()}  ·  ANIMIERTE STORYBOARD-SZENE",
            margin, height * 0.92f, footerPaint,
        )

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(35, 255, 255, 255) }
        val pill = RectF(width - margin - scale * 0.13f, height * 0.08f, width - margin, height * 0.17f)
        canvas.drawRoundRect(pill, scale * 0.03f, scale * 0.03f, pillPaint)
        val numberPaint = textPaint(scale * 0.027f, Color.WHITE, bold = true).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("%02d".format(sceneNumber), pill.centerX(), pill.centerY() + scale * 0.01f, numberPaint)
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        paint: Paint,
        x: Float,
        startY: Float,
        maxWidth: Float,
        lineHeight: Float,
        maxLines: Int,
    ): Float {
        val lines = mutableListOf<String>()
        var line = ""
        text.split(Regex("\\s+")).forEach { word ->
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                lines += line
                line = word
            } else {
                line = candidate
            }
        }
        if (line.isNotEmpty()) lines += line
        val visibleLines = lines.take(maxLines)
        visibleLines.forEachIndexed { index, value ->
            val suffix = if (index == maxLines - 1 && lines.size > maxLines) "…" else ""
            canvas.drawText(value + suffix, x, startY + index * lineHeight, paint)
        }
        return startY + visibleLines.size * lineHeight
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean = false) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
            setShadowLayer(size * 0.12f, 0f, size * 0.05f, Color.argb(90, 0, 0, 0))
        }

    private fun palette(style: VisualStyle, sceneNumber: Int): Triple<Int, Int, Int> {
        val palettes = when (style) {
            VisualStyle.REALISTIC -> listOf(Triple(0xFF12343B.toInt(), 0xFF101A2C.toInt(), 0xFF57D6C7.toInt()))
            VisualStyle.CINEMATIC -> listOf(Triple(0xFF28204E.toInt(), 0xFF111827.toInt(), 0xFFFFC857.toInt()))
            VisualStyle.THREE_D -> listOf(Triple(0xFF123C54.toInt(), 0xFF111A32.toInt(), 0xFF61D5FF.toInt()))
            VisualStyle.ANIME -> listOf(Triple(0xFF482060.toInt(), 0xFF1B1B45.toInt(), 0xFFFF83C5.toInt()))
            VisualStyle.CARTOON -> listOf(Triple(0xFF7A3A24.toInt(), 0xFF31204A.toInt(), 0xFFFFD166.toInt()))
            VisualStyle.CUSTOM -> listOf(Triple(0xFF28204E.toInt(), 0xFF111827.toInt(), 0xFFFFC857.toInt()))
        }
        return palettes[sceneNumber % palettes.size]
    }

    private fun String.takeWords(count: Int): String =
        split(Regex("\\s+")).take(count).joinToString(" ").ifBlank { "Deine Geschichte" }
}
