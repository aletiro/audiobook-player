package io.github.aletiro.audiobookplayer.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import io.github.aletiro.audiobookplayer.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Updates from this repository's "apk" GitHub release, in the same way as the IPTV player (MIT-0):
 * the workflow writes "version N" in the release notes, and a higher N than the installed version
 * code is an update. The download is checked and handed to Android's installer, which asks first.
 */

data class Release(val versionCode: Long, val versionName: String, val apkUrl: String, val sha256: String?)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float?) : UpdateState
    data class NeedsPermission(val release: Release) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val release: Release?, val message: String) : UpdateState
}

@Serializable
private data class GitHubRelease(val body: String? = null, val assets: List<Asset> = emptyList()) {
    @Serializable
    data class Asset(
        val name: String = "",
        @SerialName("browser_download_url") val url: String? = null,
        val digest: String? = null,
        val state: String = "uploaded",
    )
}

object ReleaseReader {
    const val APK = "audiobook-player.apk"
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /** Null if the release has no version in its notes or no finished APK. */
    fun parse(text: String): Release? {
        val r = json.decodeFromString(GitHubRelease.serializer(), text)
        val body = r.body.orEmpty()
        val code = Regex("""\bversion (\d+)\b""").find(body)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val asset = r.assets.firstOrNull { it.name == APK && it.state == "uploaded" } ?: return null
        val url = asset.url?.takeIf { it.startsWith("https://") } ?: return null
        val name = Regex("""\bAudiobook Player (\d+(?:\.\d+)+)""").find(body)?.groupValues?.get(1) ?: "build $code"
        val sha = asset.digest?.let { Regex("""^sha256:([0-9a-fA-F]{64})$""").find(it)?.groupValues?.get(1) }
        return Release(code, name, url, sha)
    }
}

class Updater(private val context: Context) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** An automatic check stays quiet if it fails. */
    suspend fun check(automatic: Boolean) {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading || _state.value is UpdateState.Ready) return
        _state.value = UpdateState.Checking
        _state.value = try {
            val release = withContext(Dispatchers.IO) {
                val c = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/tags/apk")
                try {
                    if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
                    ReleaseReader.parse(c.inputStream.use { it.readBytes().decodeToString() })
                } finally {
                    c.disconnect()
                }
            }
            if (release != null && release.versionCode > BuildConfig.VERSION_CODE) UpdateState.Available(release) else UpdateState.Current
        } catch (e: CancellationException) {
            _state.value = UpdateState.Idle
            throw e
        } catch (e: Exception) {
            if (automatic) UpdateState.Idle else UpdateState.Failed(null, "Couldn't check for updates. Try again later.")
        }
    }

    suspend fun download(release: Release) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(release)
            return
        }
        _state.value = UpdateState.Downloading(release, 0f)
        _state.value = try {
            val file = withContext(Dispatchers.IO) { fetch(release) }
            when (verdict(file)) {
                Verdict.OK -> UpdateState.Ready(release, file)
                Verdict.NOT_NEWER -> UpdateState.Failed(release, "The new version is still being published. Try again in a few minutes.")
                Verdict.OTHER_APP -> UpdateState.Failed(release, "The download isn't an update of this app.")
                Verdict.OTHER_KEY -> UpdateState.Failed(
                    release,
                    "This version is signed with a different key, so Android can't install it over this one. " +
                        "Save a backup, uninstall the app, install the new version and restore the backup.",
                )
            }
        } catch (e: CancellationException) {
            _state.value = UpdateState.Available(release)
            throw e
        } catch (e: Exception) {
            UpdateState.Failed(release, "The download failed. Check the connection and try again.")
        }
    }

    fun openPermission(activity: Activity) = activity.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()),
    )

    fun install(activity: Activity, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        activity.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    private fun fetch(release: Release): File {
        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
        folder.listFiles()?.forEach { it.delete() }
        val target = File(folder, "update.apk")
        val c = open(release.apkUrl)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            c.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        _state.value = UpdateState.Downloading(release, if (total > 0) done.toFloat() / total else null)
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256 != null && !sha.equals(release.sha256, ignoreCase = true)) throw IOException("Damaged download")
            return target
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
    }

    private enum class Verdict { OK, NOT_NEWER, OTHER_APP, OTHER_KEY }

    private fun verdict(file: File): Verdict {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val new = pm.getPackageArchiveInfo(file.path, flags) ?: return Verdict.OTHER_APP
        if (new.packageName != context.packageName) return Verdict.OTHER_APP
        val installed = pm.getPackageInfo(context.packageName, flags)
        if (PackageInfoCompat.getLongVersionCode(new) <= PackageInfoCompat.getLongVersionCode(installed)) return Verdict.NOT_NEWER
        val keys = keys(new)
        return if (keys.isEmpty() || keys == keys(installed)) Verdict.OK else Verdict.OTHER_KEY
    }

    private fun keys(info: PackageInfo) = info.signingInfo
        ?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        .orEmpty().map { it.toCharsString() }.toSet()
}
