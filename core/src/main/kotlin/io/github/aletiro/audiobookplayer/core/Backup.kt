package io.github.aletiro.audiobookplayer.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The backup file: everything that can't be read from the audio files again. */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val createdAt: Long,
    val books: List<BackupBook>,
) {
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        const val FORMAT = "audiobook-player-backup"
        const val VERSION = 1
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

        fun decode(text: String): Backup {
            val backup = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
            require(backup != null && backup.format == FORMAT) { "This isn't an audiobook player backup." }
            require(backup.version <= VERSION) { "This backup comes from a newer version of the app." }
            return backup
        }
    }
}

@Serializable
data class BackupBook(
    val id: String,
    val title: String,
    val positionMs: Long,
    val lastPlayedAt: Long? = null,
    val speedPercent: Int = 100,
    val bookmarks: List<BackupBookmark> = emptyList(),
)

@Serializable
data class BackupBookmark(val positionMs: Long, val note: String, val createdAt: Long)
