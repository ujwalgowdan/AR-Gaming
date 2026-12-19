package com.argaming.app

import android.content.Context
import com.argaming.app.core.GameSet

/** One arena the user has played, saved on the device only. */
data class SavedArena(
    val label: String,
    val setId: String,
    val score: Int,
    val count: Int,
    val rolls: Int,
    val savedAt: Long
) {
    fun setOrNull(): GameSet? = GameSet.values().firstOrNull { it.id == setId }
}

/**
 * Local record of played arenas. ARCore anchors do not survive the app closing without a
 * cloud anchor key, so resuming means reopening the same set and placing it again on the
 * surface; the score and rolls are kept so the table can show what happened last time.
 */
class ArenaStore(context: Context) {

    private val prefs = context.getSharedPreferences("arenas", Context.MODE_PRIVATE)

    fun save(set: GameSet, score: Int, rolls: Int) {
        val label = nextLabel()
        val line = listOf(label, set.id, score, set.count, rolls, System.currentTimeMillis())
            .joinToString("|")
        val all = (prefs.getStringSet(KEY, emptySet()) ?: emptySet()).toMutableSet()
        all.add(line)
        prefs.edit().putStringSet(KEY, all).apply()
    }

    fun load(): List<SavedArena> {
        val all = prefs.getStringSet(KEY, emptySet()) ?: emptySet()
        return all.mapNotNull { line ->
            val p = line.split("|")
            if (p.size != 6) return@mapNotNull null
            SavedArena(p[0], p[1], p[2].toIntOrNull() ?: 0, p[3].toIntOrNull() ?: 0,
                p[4].toIntOrNull() ?: 0, p[5].toLongOrNull() ?: 0L)
        }.sortedByDescending { it.savedAt }
    }

    /** best score so far for a set, for the round over card */
    fun recordBest(set: GameSet, score: Int) {
        if (score > best(set)) prefs.edit().putInt("best_${set.id}", score).apply()
    }

    fun best(set: GameSet): Int {
        val stored = prefs.getInt("best_${set.id}", 0)
        val fromHistory = load().filter { it.setId == set.id }.maxOfOrNull { it.score } ?: 0
        return maxOf(stored, fromHistory)
    }

    private fun nextLabel(): String = "Arena ${load().size + 1}"

    companion object { private const val KEY = "saved" }
}
