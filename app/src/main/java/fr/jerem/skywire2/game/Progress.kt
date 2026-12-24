package fr.jerem.skywire2.game

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val BOARD_SIZE = 100

/** Holds one document across launches. */
interface Store {
    fun read(): String?
    fun write(document: String)
}

@Serializable
data class Score(val name: String, val score: Int)

@Serializable
data class SaveData(
    val unlocked: Set<Int> = emptySet(),
    val lastSavedScore: Int = 0,
    val cars: List<Int> = listOf(1, 4),
    val musicOn: Boolean = true,
    val sfxOn: Boolean = true,
    val scores: List<Score> = emptyList(),
)

/** Everything that outlives the session: unlocked levels, options and the local score table. */
class Progress(private val store: Store) {
    private val json = Json { ignoreUnknownKeys = true }
    private var data = store.read()?.let { json.decodeFromString<SaveData>(it) } ?: SaveData()
        set(v) {
            field = v
            store.write(json.encodeToString(v))
        }

    fun isUnlocked(level: Int) = level == 1 || level in data.unlocked
    fun unlock(level: Int) {
        data = data.copy(unlocked = data.unlocked + level)
    }

    var lastSavedScore
        get() = data.lastSavedScore
        set(v) {
            data = data.copy(lastSavedScore = v)
        }

    /** @param playerId 1 or 2 */
    fun getCar(playerId: Int) = data.cars[playerId - 1]
    fun setCar(playerId: Int, car: Int) {
        data = data.copy(cars = data.cars.mapIndexed { i, old -> if (i == playerId - 1) car else old })
    }

    var musicOn
        get() = data.musicOn
        set(v) {
            data = data.copy(musicOn = v)
        }
    var sfxOn
        get() = data.sfxOn
        set(v) {
            data = data.copy(sfxOn = v)
        }

    /** Nitrome's online table is gone; scores are ranked on this device, best first. */
    val scores get() = data.scores
    fun addScore(name: String, score: Int) {
        data = data.copy(scores = (data.scores + Score(name, score)).sortedByDescending { it.score }.take(BOARD_SIZE))
    }
}
