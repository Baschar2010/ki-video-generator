package de.ki.videogenerator.media

import de.ki.videogenerator.data.SceneSpec
import de.ki.videogenerator.data.VisualStyle
import java.io.File

/**
 * Common interface for local scene renderers. Implementations must not make
 * network requests and must return a playable MP4 file.
 */
interface LocalSceneRenderer {
    suspend fun render(
        scene: SceneSpec,
        sceneNumber: Int,
        style: VisualStyle,
        width: Int,
        height: Int,
        output: File,
        workDir: File,
    ): File
}
