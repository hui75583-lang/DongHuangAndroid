package com.donghuang.editor.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AppUpdate(
    val versionName: String,
    val apkUrl: String,
    val checksumUrl: String
)

class AppUpdater(context: Context) {
    private val appContext = context.applicationContext
    private val updateDirectory = File(appContext.cacheDir, "app_updates")

    suspend fun checkForUpdate(): AppUpdate? = withContext(Dispatchers.IO) {
        val connection = URL(RELEASE_API_URL).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = NETWORK_TIMEOUT_MS
            connection.readTimeout = NETWORK_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "DongHuangAndroid")
            if (connection.responseCode !in 200..299) {
                error("检查更新失败（HTTP ${connection.responseCode}）")
            }
            val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) return@withContext null

            val assets = release.getJSONArray("assets")
            var apkUrl: String? = null
            var checksumUrl: String? = null
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                val name = asset.optString("name")
                when {
                    name.endsWith(".apk", ignoreCase = true) -> apkUrl = asset.getString("browser_download_url")
                    name.endsWith(".apk.sha256", ignoreCase = true) -> checksumUrl =
                        asset.getString("browser_download_url")
                }
            }
            val versionName = release.optString("tag_name").removePrefix("v")
            require(versionName.matches(Regex("\\d+(\\.\\d+){1,3}"))) {
                "更新版本号格式无效"
            }
            val versionUrl = apkUrl ?: error("最新版本没有可下载的 APK")
            val checksum = checksumUrl ?: error("最新版本缺少 SHA-256 校验文件")
            if (compareVersions(versionName, installedVersionName()) <= 0) return@withContext null
            AppUpdate(
                versionName = versionName,
                apkUrl = versionUrl,
                checksumUrl = checksum
            )
        } finally {
            connection.disconnect()
        }
    }

    suspend fun download(update: AppUpdate, onProgress: suspend (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            if (!updateDirectory.exists() && !updateDirectory.mkdirs()) {
                error("无法创建更新下载目录")
            }
            val expectedHash = readText(update.checksumUrl)
                .trim()
                .substringBefore(' ')
                .lowercase()
            require(expectedHash.matches(Regex("[a-f0-9]{64}"))) {
                "更新包校验文件格式无效"
            }

            val fileVersion = update.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val apkFile = File(updateDirectory, "update-$fileVersion.apk")
            val temporaryFile = File(updateDirectory, "update-$fileVersion.part")
            try {
                downloadToFile(update.apkUrl, temporaryFile, onProgress)
                val actualHash = sha256(temporaryFile)
                require(actualHash == expectedHash) { "更新包校验失败，请重新下载" }
                val archive = appContext.packageManager.getPackageArchiveInfo(
                    temporaryFile.absolutePath,
                    0
                ) ?: error("下载的文件不是有效 Android 安装包")
                require(archive.packageName == appContext.packageName) {
                    "更新包不是東黄剪辑"
                }
                require(archive.versionName == update.versionName) { "更新包版本与发布信息不匹配" }
                apkFile.delete()
                require(temporaryFile.renameTo(apkFile)) { "无法准备安装文件" }
                apkFile
            } catch (exception: Exception) {
                temporaryFile.delete()
                throw exception
            }
        }

    fun install(apkFile: File): Intent {
        require(apkFile.isFile) { "更新安装包不存在，请重新下载" }
        val contentUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || appContext.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(): Intent =
        Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun installedVersionName(): String {
        val packageInfo = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        return packageInfo.versionName.orEmpty()
    }

    private fun readText(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = NETWORK_TIMEOUT_MS
            connection.readTimeout = NETWORK_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "DongHuangAndroid")
            if (connection.responseCode !in 200..299) {
                error("下载校验文件失败（HTTP ${connection.responseCode}）")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun downloadToFile(
        url: String,
        destination: File,
        onProgress: suspend (Float) -> Unit
    ) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = NETWORK_TIMEOUT_MS
            connection.readTimeout = NETWORK_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "DongHuangAndroid")
            if (connection.responseCode !in 200..299) {
                error("下载更新失败（HTTP ${connection.responseCode}）")
            }
            val totalBytes = connection.contentLengthLong
            require(totalBytes in 1..MAX_APK_BYTES) { "安装包大小无效或超过限制" }
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var downloaded = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        downloaded += count
                        require(downloaded <= MAX_APK_BYTES) { "安装包超过大小限制" }
                        output.write(buffer, 0, count)
                        val progress = (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f)
                        withContext(Dispatchers.Main) { onProgress(progress) }
                    }
                    require(downloaded == totalBytes) { "更新包下载不完整" }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }

            private fun compareVersions(left: String, right: String): Int {
                val leftParts = left.split('.').map { it.toIntOrNull() ?: 0 }
                val rightParts = right.split('.').map { it.toIntOrNull() ?: 0 }
                for (index in 0 until maxOf(leftParts.size, rightParts.size)) {
                    val comparison = (leftParts.getOrElse(index) { 0 })
                        .compareTo(rightParts.getOrElse(index) { 0 })
                    if (comparison != 0) return comparison
                }
                return 0
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val NETWORK_TIMEOUT_MS = 30_000
        const val MAX_APK_BYTES = 200L * 1024L * 1024L
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val RELEASE_API_URL =
            "https://api.github.com/repos/hui75583-lang/DongHuangAndroid/releases/latest"
    }
}
