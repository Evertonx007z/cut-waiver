package com.example.render

import com.example.model.GradenProject
import com.example.model.MediaAsset
import com.example.model.TimelineClip
import com.example.model.TimelineTrack

/**
 * Immutable snapshot of everything a renderer needs.
 *
 * Export freezes one at the start of a job so edits made during a long encode cannot change the
 * output. Preview can rebuild one whenever the project changes; [freeze] copies references only.
 *
 * Output geometry and frame rate live here, not in the UI state: export honours
 * `ExportSettings.fps`, preview uses the project's editing fps.
 */
data class RenderProject(
    val width: Int,
    val height: Int,
    val fps: Int,
    val tracks: List<TimelineTrack>,
    val clips: List<TimelineClip>,
    val assets: Map<String, MediaAsset>
) {
    val aspect: Float get() = width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1).toFloat()

    val durationMs: Long
        get() = clips.maxOfOrNull { it.endTimeMs }?.coerceAtLeast(1L) ?: 1L

    fun frameCount(): Long {
        val f = fps.coerceAtLeast(1)
        return ((durationMs * f) + 999L) / 1000L
    }

    /** Presentation time of frame [n] on the project fps grid. */
    fun frameTimeMs(n: Long): Long = (n * 1000L) / fps.coerceAtLeast(1)

    companion object {
        fun freeze(
            project: GradenProject,
            width: Int = project.width,
            height: Int = project.height,
            fps: Int = project.fps
        ): RenderProject = RenderProject(
            width = width.coerceAtLeast(2),
            height = height.coerceAtLeast(2),
            fps = fps.coerceAtLeast(1),
            tracks = project.tracks,
            clips = project.clips,
            assets = project.assets.associateBy { it.id }
        )
    }
}
