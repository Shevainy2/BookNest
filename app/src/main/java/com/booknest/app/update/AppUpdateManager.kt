package com.booknest.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.booknest.app.BuildConfig
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateRelease(
    val tagName: String,
    val versionName: String,
    val notes: String,
    val htmlUrl: String,
    val assetName: String,
    val downloadUrl: String,
    val assetSize: Long
)

sealed interface UpdateCheckResult {
    object UpToDate : UpdateCheckResult
    data class Available(val release: UpdateRelease) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

/**
 * Checks the latest GitHub Release and downloads the APK that matches this application id.
 * No third-party update SDK: only GitHub's public API and Android's package installer.
 */
class AppUpdateManager(private val context: Context) {
    companion object {
        const val OWNER = "Shevainy2"
        const val REPO = "BookNest"
        private const val API_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
        private const val MAX_REDIRECTS = 5
    }

    private val debugApp = BuildConfig.APPLICATION_ID.endsWith(".debug")
    private val currentVersion = BuildConfig.VERSION_NAME.substringBefore('-')

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val connection = open(API_URL, "application/vnd.github+json")
            try {
                val code = connection.responseCode
                if (code == 404) {
                    return@withContext UpdateCheckResult.Failed("На GitHub ещё нет опубликованных релизов BookNest.")
                }
                // Unauthenticated api.github.com is limited to 60 requests/hour per IP.
                // A shared/mobile IP can hit HTTP 403 or 429 even when updates are available.
                if (code == 403 || code == 429) {
                    return@withContext checkViaLatestRedirect()
                        ?: UpdateCheckResult.Failed(
                            "GitHub временно ограничил частоту проверок (HTTP $code). Попробуйте ещё раз через несколько минут."
                        )
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Failed("GitHub вернул HTTP $code.")
                }
                val root = JsonParser.parseString(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }).asJsonObject
                val tag = root.string("tag_name").trim()
                val remoteVersion = versionParts(tag).joinToString(".")
                if (remoteVersion.isBlank() || !isNewer(remoteVersion, currentVersion)) {
                    return@withContext UpdateCheckResult.UpToDate
                }
                val release = buildRelease(root, tag, remoteVersion)
                    ?: return@withContext UpdateCheckResult.Failed(
                        if (debugApp) "В релизе $tag нет APK для debug-сборки." else "В релизе $tag нет APK для release-сборки."
                    )
                UpdateCheckResult.Available(release)
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            checkViaLatestRedirect()
                ?: UpdateCheckResult.Failed("Не удалось проверить обновления: ${e.message ?: "ошибка сети"}")
        }
    }

    /**
     * Fallback that does not use rate-limited api.github.com: GitHub's public
     * /releases/latest redirects to /releases/tag/vX.Y.Z, and our workflow always
     * publishes assets with the same predictable names as the tag.
     */
    private fun checkViaLatestRedirect(): UpdateCheckResult? {
        return try {
            val connection = open("https://github.com/$OWNER/$REPO/releases/latest", "text/html")
            try {
                val code = connection.responseCode
                if (code !in 300..399 && code != 200) return null
                val location = connection.getHeaderField("Location") ?: connection.url.toString()
                val tag = location.substringAfterLast("/releases/tag/", "").substringBefore('?').substringBefore('#').trim('/')
                if (tag.isBlank()) return null
                val version = versionParts(tag).joinToString(".")
                if (version.isBlank()) return null
                if (!isNewer(version, currentVersion)) return UpdateCheckResult.UpToDate
                val assetName = if (debugApp) {
                    "BookNest-$version-debug.apk"
                } else {
                    "BookNest-$version-release-debug-signed.apk"
                }
                val htmlUrl = "https://github.com/$OWNER/$REPO/releases/tag/$tag"
                UpdateCheckResult.Available(
                    UpdateRelease(
                        tagName = tag, versionName = version, notes = "",
                        htmlUrl = htmlUrl, assetName = assetName,
                        downloadUrl = "https://github.com/$OWNER/$REPO/releases/download/$tag/$assetName",
                        assetSize = 0L
                    )
                )
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Downloads and validates the APK; call from a coroutine, it switches to IO internally. */
    suspend fun downloadUpdate(release: UpdateRelease): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val folder = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeName = release.assetName.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
                if (it.endsWith(".apk", true)) it else "$it.apk"
            }
            val target = File(folder, safeName)
            val part = File(folder, "$safeName.part")
            part.delete()
            var connection = open(release.downloadUrl)
            var redirects = 0
            try {
                while (redirects <= MAX_REDIRECTS) {
                    val code = connection.responseCode
                    if (code in 300..399) {
                        val location = connection.getHeaderField("Location")
                            ?: throw IllegalStateException("GitHub не сообщил адрес загрузки APK")
                        connection.disconnect()
                        connection = open(URL(URL(release.downloadUrl), location).toString())
                        redirects++
                        continue
                    }
                    if (code !in 200..299) throw IllegalStateException("Сервер загрузки вернул HTTP $code")
                    val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.assetSize
                    connection.inputStream.use { input ->
                        part.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                    }
                    if (total > 0 && part.length() != total) {
                        throw IllegalStateException("APK загружен не полностью (${part.length()} из $total байт)")
                    }
                    if (!part.renameTo(target)) {
                        target.delete()
                        if (!part.renameTo(target)) throw IllegalStateException("Не удалось сохранить APK обновления")
                    }
                    validateDownloadedApk(target, release.versionName)
                    break
                }
                if (redirects > MAX_REDIRECTS) throw IllegalStateException("Слишком много перенаправлений при загрузке")
            } catch (e: Exception) {
                part.delete()
                throw e
            } finally {
                connection.disconnect()
            }
            target
        }
    }

    /**
     * Opens Android's package installer for the downloaded update. The first time the user
     * may have to allow "install unknown apps" for BookNest and tap the button again.
     */
    fun installDownloaded(file: File): Result<Unit> = runCatching {
        if (!canInstallPackages()) {
            openInstallPermissionSettings()
            throw IllegalStateException("Разрешите установку из этого источника и нажмите «Установить» ещё раз.")
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun validateDownloadedApk(file: File, releaseVersion: String) {
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            ?: throw IllegalStateException("Скачанный файл не является корректным APK")
        if (info.packageName != context.packageName) {
            throw IllegalStateException(
                "APK относится к другому приложению (${info.packageName}), установленная сборка — ${context.packageName}"
            )
        }
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION") info.versionCode.toLong()
        }
        if (code <= BuildConfig.VERSION_CODE || !isNewer(packageVersion(info.versionName.orEmpty(), releaseVersion), BuildConfig.VERSION_NAME.substringBefore('-'))) {
            throw IllegalStateException("APK не новее установленной версии ${BuildConfig.VERSION_NAME}")
        }
    }

    private fun packageVersion(packageVersion: String, fallback: String): String =
        if (versionParts(packageVersion).isEmpty()) fallback else packageVersion

    private fun buildRelease(root: JsonObject, tag: String, remoteVersion: String): UpdateRelease? {
        val assets = root.getAsJsonArray("assets") ?: return null
        val apkAssets = assets.filter { it.isJsonObject }.map { it.asJsonObject }.filter {
            it.string("name").endsWith(".apk", ignoreCase = true)
        }
        val chosen = if (debugApp) {
            apkAssets.firstOrNull { it.string("name").endsWith("-debug.apk", ignoreCase = true) }
        } else {
            apkAssets.firstOrNull {
                val name = it.string("name").lowercase()
                !name.endsWith("-debug.apk") && name.contains("release")
            } ?: apkAssets.firstOrNull { !it.string("name").lowercase().endsWith("-debug.apk") }
        } ?: return null
        val downloadUrl = chosen.string("browser_download_url")
        if (downloadUrl.isBlank()) return null
        return UpdateRelease(
            tagName = tag,
            versionName = remoteVersion,
            notes = root.string("body").trim(),
            htmlUrl = root.string("html_url"),
            assetName = chosen.string("name"),
            downloadUrl = downloadUrl,
            assetSize = chosen.long("size")
        )
    }

    private fun open(url: String, accept: String? = null): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "BookNest-Android/${BuildConfig.VERSION_NAME}")
            if (accept != null) setRequestProperty("Accept", accept)
        }

    private fun isNewer(remote: String, local: String): Boolean {
        val a = versionParts(remote)
        val b = versionParts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun versionParts(value: String): List<Int> =
        Regex("(\\d+(?:\\.\\d+)*)").find(value)?.groupValues?.getOrNull(1)
            ?.split('.')?.mapNotNull { it.toIntOrNull() } ?: emptyList()

    private fun JsonObject.string(key: String): String =
        get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asString }.getOrNull() } ?: ""

    private fun JsonObject.long(key: String): Long =
        get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asLong }.getOrNull() } ?: 0L
}
