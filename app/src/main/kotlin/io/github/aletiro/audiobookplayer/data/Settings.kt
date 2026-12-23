package io.github.aletiro.audiobookplayer.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import androidx.datastore.dataStore
import io.github.aletiro.audiobookplayer.core.Night
import io.github.aletiro.audiobookplayer.core.NightOverride
import io.github.aletiro.audiobookplayer.core.SleepHours
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

enum class ThemeChoice { SYSTEM, LIGHT, BLACK }

@Serializable
data class AppSettings(
    val folder: String? = null,
    val lastBookId: String? = null,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val barLocked: Boolean = true,
    val autoNight: Boolean = true,
    /** Minutes after midnight. */
    val sleepFrom: Int = 22 * 60,
    val sleepTo: Int = 7 * 60,
    val nightMinutes: Int = 5,
    val fadeSeconds: Int = 30,
    val shake: Boolean = true,
    val walking: Boolean = false,
    val checkUpdates: Boolean = true,
    /** The update that was answered with "Later". */
    val skippedUpdate: Long = 0,
    /** What the moon button last did. */
    val nightOverride: NightOverride? = null,
    /** The current or last night. Kept until its list has been used, also if the app is stopped. */
    val night: Night? = null,
) {
    val sleepHours: SleepHours
        get() = SleepHours(LocalTime.of(sleepFrom / 60, sleepFrom % 60), LocalTime.of(sleepTo / 60, sleepTo % 60))
}

private object SettingsSerializer : Serializer<AppSettings> {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    override val defaultValue = AppSettings()

    override suspend fun readFrom(input: InputStream): AppSettings = try {
        json.decodeFromString(AppSettings.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Can't read the settings", e)
    }

    override suspend fun writeTo(t: AppSettings, output: OutputStream) {
        output.write(json.encodeToString(AppSettings.serializer(), t).encodeToByteArray())
    }
}

val Context.settingsStore: DataStore<AppSettings> by dataStore(
    fileName = "settings.json",
    serializer = SettingsSerializer,
    corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler { AppSettings() },
)
