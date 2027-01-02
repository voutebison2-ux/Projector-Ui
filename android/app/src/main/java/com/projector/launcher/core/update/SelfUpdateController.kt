package com.projector.launcher.core.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.FileProvider
import com.projector.launcher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

class SelfUpdateController(private val context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _rollbacks = MutableStateFlow<List<ReleaseInfo>>(emptyList())
    /** Up to the last 2 older releases available on GitHub for one-tap rollback. */
    val rollbacks: StateFlow<List<ReleaseInfo>> = _rollbacks.asStateFlow()

    fun getConfig(): UpdateConfig {
        val owner = prefs.getString(KEY_OWNER, null)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.GITHUB_OWNER
        val repo = prefs.getString(KEY_REPO, null)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.GITHUB_REPO
        val allowPrerelease = prefs.getBoolean(KEY_ALLOW_PRERELEASE, false)
        return UpdateConfig(owner = owner.trim(), repo = repo.trim(), allowPrerelease = allowPrerelease)
    }

    fun setRepository(owner: String, repo: String, allowPrerelease: Boolean = false) {
        prefs.edit()
            .putString(KEY_OWNER, owner.trim())
            .putString(KEY_REPO, repo.trim())
            .putBoolean(KEY_ALLOW_PRERELEASE, allowPrerelease)
            .apply()
    }

    fun isOnline(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME,
        force: Boolean = false
    ): UpdateState {
        val config = getConfig()
        if (!config.isConfigured) {
            return UpdateState.NotConfigured.also { _state.value = it }
        }
        if (!isOnline()) {
            return UpdateState.Offline.also { _state.value = it }
        }
        if (!force) {
            val lastCheck = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
            if (System.currentTimeMillis() - lastCheck < MIN_AUTO_CHECK_INTERVAL_MS) {
                return _state.value
            }
        }

        _state.value = UpdateState.Checking

        return withContext(Dispatchers.IO) {
            val endpoint = "https://api.github.com/repos/${config.owner}/${config.repo}/releases?per_page=10"
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "ProjectorLauncher/$currentVersion")
                }

                val code = connection.responseCode
                if (code == 404) {
                    val err = UpdateState.Error("No GitHub release published yet for ${config.owner}/${config.repo}")
                    _state.value = err
                    return@withContext err
                }
                if (code !in 200..299) {
                    val err = UpdateState.Error("GitHub API returned HTTP $code")
                    _state.value = err
                    return@withContext err
                }

                prefs.edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()

                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val releases = GitHubReleaseParser.parseReleasesList(body, includePrereleases = config.allowPrerelease)
                if (releases.isEmpty()) {
                    _rollbacks.value = emptyList()
                    val err = UpdateState.Error("No GitHub releases with APK assets yet for ${config.owner}/${config.repo}")
                    _state.value = err
                    return@withContext err
                }

                val currentSemVer = SemVer.parse(currentVersion)
                val filtered = if (config.allowPrerelease) {
                    releases
                } else {
                    releases.filter { SemVer.parse(it.tagName)?.prerelease == null }
                }.ifEmpty { releases }

                // Populate up to the last 2 older releases strictly below currentVersion for rollback.
                val olderTwo = filtered.filter { rel ->
                    val sv = SemVer.parse(rel.tagName)
                    if (currentSemVer != null && sv != null) {
                        currentSemVer.isNewerThan(sv)
                    } else {
                        rel.version != currentVersion
                    }
                }.take(MAX_ROLLBACK_VERSIONS)
                _rollbacks.value = olderTwo

                val latest = filtered.first()
                val remoteSemVer = SemVer.parse(latest.tagName)
                val isNewer = when {
                    currentSemVer != null && remoteSemVer != null -> remoteSemVer.isNewerThan(currentSemVer)
                    else -> latest.version != currentVersion
                }

                val result = if (isNewer) {
                    UpdateState.Available(latest)
                } else {
                    UpdateState.UpToDate(currentVersion)
                }
                _state.value = result
                result
            } catch (e: Exception) {
                val err = UpdateState.Error(e.message ?: "Failed to check for updates")
                _state.value = err
                err
            } finally {
                connection?.disconnect()
            }
        }
    }

    suspend fun downloadUpdate(release: ReleaseInfo): UpdateState {
        if (!isOnline()) {
            return UpdateState.Offline.also { _state.value = it }
        }

        _state.value = UpdateState.Downloading(release, 0)

        return withContext(Dispatchers.IO) {
            val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".apk") || file.name.endsWith(".part")) {
                    file.delete()
                }
            }
            val safeName = release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val targetFile = File(updatesDir, safeName)
            val tempFile = File(updatesDir, "$safeName.part")

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("User-Agent", "ProjectorLauncher/${BuildConfig.VERSION_NAME}")
                }

                val code = connection.responseCode
                if (code !in 200..299) {
                    val err = UpdateState.Error("Download failed with HTTP $code")
                    _state.value = err
                    return@withContext err
                }

                val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastProgress = -1
                val digest = if (release.sha256 != null) MessageDigest.getInstance("SHA-256") else null

                connection.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest?.update(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastProgress) {
                                    lastProgress = pct
                                    _state.value = UpdateState.Downloading(release, pct)
                                }
                            }
                        }
                    }
                }

                if (digest != null && release.sha256 != null) {
                    val actualHex = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
                    if (!actualHex.equals(release.sha256, ignoreCase = true)) {
                        tempFile.delete()
                        val err = UpdateState.Error("SHA-256 checksum mismatch; package discarded")
                        _state.value = err
                        return@withContext err
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                val ready = UpdateState.ReadyToInstall(release, targetFile)
                _state.value = ready
                ready
            } catch (e: Exception) {
                tempFile.delete()
                val err = UpdateState.Error(e.message ?: "Failed to download update")
                _state.value = err
                err
            } finally {
                connection?.disconnect()
            }
        }
    }

    fun installUpdate(apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    companion object {
        const val MAX_ROLLBACK_VERSIONS = 2
        private const val PREFS_NAME = "projector_updater_prefs"
        private const val KEY_OWNER = "github_owner"
        private const val KEY_REPO = "github_repo"
        private const val KEY_ALLOW_PRERELEASE = "allow_prerelease"
        private const val KEY_LAST_CHECK_MS = "last_check_ms"
        private const val MIN_AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val DOWNLOAD_BUFFER_SIZE = 16 * 1024
    }
}
