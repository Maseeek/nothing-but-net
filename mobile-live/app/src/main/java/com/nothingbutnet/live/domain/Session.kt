package com.nothingbutnet.live.domain

import kotlin.math.roundToInt

data class Shot(
    val made: Boolean,
    /** Milliseconds since the session started. Zero for shots that came from the server. */
    val atMs: Long = 0,
    /** Degrees, or 0 when it could not be measured. */
    val releaseDeg: Double = 0.0,
    val entryDeg: Double = 0.0,
    val confidence: Double = 1.0,
    /** The player changed the engine's call. */
    val corrected: Boolean = false,
) {
    /** Worth a second look: the ball came out level with an end of the rim, or was lost from sight. */
    val unsure get() = !corrected && confidence < 0.7
}

data class Session(
    val id: Long = 0,
    val startedAt: Long,
    val shots: List<Shot>,
    /** Totals as stored. Old server sessions can have totals without a shot list. */
    val storedMakes: Int = 0,
    val storedMisses: Int = 0,
    val synced: Boolean = false,
) {
    val makes get() = if (shots.isEmpty()) storedMakes else shots.count { it.made }
    val attempts get() = if (shots.isEmpty()) storedMakes + storedMisses else shots.size
    val misses get() = attempts - makes
    val fg: Double get() = if (attempts == 0) 0.0 else 100.0 * makes / attempts
    val longestStreak get() = longestStreak(shots)
    val averageRelease get() = averageAngle(shots)
    val averageMakeRelease get() = averageAngle(shots.filter { it.made })
    val averageMissRelease get() = averageAngle(shots.filterNot { it.made })
}

fun longestStreak(shots: List<Shot>): Int {
    var best = 0
    var run = 0
    for (s in shots) {
        run = if (s.made) run + 1 else 0
        if (run > best) best = run
    }
    return best
}

/** Mean of the angles that were measured. 0 means none were. */
fun averageAngle(shots: List<Shot>): Double {
    val measured = shots.map { it.releaseDeg }.filter { it > 0 }
    return if (measured.isEmpty()) 0.0 else measured.average()
}

fun Double.percent() = "${roundToInt()}%"
fun Double.degrees() = if (this > 0) "${roundToInt()}°" else "n/a"
