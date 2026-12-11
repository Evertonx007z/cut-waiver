package com.example.render.proxy

import java.io.File

/**
 * Deterministic proxy file naming and lookup.
 *
 * File names are derived from the asset id, its duration and the proxy parameters, so the same
 * asset always maps to the same files across restarts and devices that share a project. A
 * completed proxy is recorded on disk; [ProxyBuilder] reports it straight away without
 * re-encoding, and a "no proxy needed" outcome is recorded too, so it is not retried every open.
 *
 * All three kinds are MP4 files in `filesDir/proxies`:
 *  - [Kind.SCRUB] — 240p short side, 10 fps, every frame a keyframe, no audio. Timeline filmstrip.
 *  - [Kind.PLAY] — short side 540 (432 for low tiers), ≤30 fps, 0.25 s GOP, AAC audio. Lane playback.
 *  - [Kind.SEEKABLE] — stream-copied remux at source geometry, for exact frame grabs from
 *    sources that cannot be seeked precisely (fragmented MP4s, `content://` streams).
 */
object ProxyStore {

    enum class Kind { SCRUB, PLAY, SEEKABLE }

    const val SCRUB_SHORT_SIDE = 240
    const val SCRUB_FPS = 10f
    const val PLAY_SHORT_SIDE = 540
    const val PLAY_SHORT_SIDE_LOW = 432
    const val PLAY_MAX_FPS = 30f
    const val PLAY_KEYFRAME_S = 0.25f

    /** Bump when proxy parameters change, so stale files are rebuilt and reclaimed. */
    const val REVISION = 1
    const val PLAY_REVISION = 1

    fun dir(filesDir: File): File = File(filesDir, "proxies").apply { mkdirs() }

    /** Stable key for an asset: its id plus the duration its files were produced from. */
    fun baseKey(assetId: String, durationMs: Long): String =
        "${assetId.hashCode().toUInt()}_${durationMs * 1000L}"

    fun fileFor(
        dir: File,
        assetId: String,
        durationMs: Long,
        kind: Kind,
        playShortSide: Int = PLAY_SHORT_SIDE
    ): File {
        val base = baseKey(assetId, durationMs)
        return File(
            dir,
            when (kind) {
                Kind.SCRUB -> "${base}_r${REVISION}_s$SCRUB_SHORT_SIDE.mp4"
                Kind.PLAY -> "${base}_e${PLAY_REVISION}_p$playShortSide.mp4"
                Kind.SEEKABLE -> "${base}_seek.mp4"
            }
        )
    }

    /**
     * The proxy for [kind], if it exists and is non-empty. READY means a finished file; a
     * partially-written `.tmp` sibling is never returned.
     */
    fun existing(
        dir: File,
        assetId: String,
        durationMs: Long,
        kind: Kind,
        playShortSide: Int = PLAY_SHORT_SIDE
    ): File? = fileFor(dir, assetId, durationMs, kind, playShortSide)
        .takeIf { it.isFile && it.length() > 0L }

    /** Temporary output of an in-flight job. Never consumed; renamed into place on success. */
    fun tmpFor(file: File): File = File(file.path + ".tmp")

    /**
     * Deletes proxy files that belong to none of the given assets, and stale revisions of the
     * ones that do. Called on builder start so disk does not grow without bound.
     */
    fun cleanupOrphans(dir: File, liveAssetIds: Set<String>, liveDurationsMs: Map<String, Long>) {
        val keep = liveAssetIds.flatMap { id ->
            val dur = liveDurationsMs[id] ?: 0L
            listOf(
                fileFor(dir, id, dur, Kind.SCRUB).name,
                fileFor(dir, id, dur, Kind.PLAY).name,
                fileFor(dir, id, dur, Kind.PLAY, PLAY_SHORT_SIDE_LOW).name,
                fileFor(dir, id, dur, Kind.SEEKABLE).name
            )
        }.toSet()
        dir.listFiles()?.forEach { f ->
            if (f.name !in keep && !f.name.endsWith(".tmp")) f.delete()
        }
    }

    /** Removes every proxy (including in-flight temp files) of an asset. */
    fun deleteFor(dir: File, assetId: String, durationMs: Long) {
        Kind.values().forEach { kind ->
            fileFor(dir, assetId, durationMs, kind).delete()
            fileFor(dir, assetId, durationMs, kind, PLAY_SHORT_SIDE_LOW).delete()
            tmpFor(fileFor(dir, assetId, durationMs, kind)).delete()
        }
    }

    /**
     * Output size for a proxy of [kind] given the source geometry. Even dimensions, never
     * upscaled; a source already smaller than the proxy target keeps its size.
     */
    fun outputSize(sourceWidth: Int, sourceHeight: Int, kind: Kind, playShortSide: Int): Pair<Int, Int> {
        val w = sourceWidth.coerceAtLeast(2)
        val h = sourceHeight.coerceAtLeast(2)
        val target = when (kind) {
            Kind.SCRUB -> SCRUB_SHORT_SIDE
            Kind.PLAY -> playShortSide
            Kind.SEEKABLE -> minOf(w, h)
        }
        val scale = minOf(1f, target.toFloat() / minOf(w, h).toFloat())
        val outW = ((w * scale).toInt() / 2 * 2).coerceAtLeast(2)
        val outH = ((h * scale).toInt() / 2 * 2).coerceAtLeast(2)
        return outW to outH
    }
}
