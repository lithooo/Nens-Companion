package com.mynotch.companion

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AppReleaseUpdate(
    val versionTag: String,
    val title: String,
    val apkUrl: String,
    val checksumUrl: String?,
    val htmlUrl: String,
)

object UpdateChecker {
    private const val RELEASES_API = "https://api.github.com/repos/lithooo/Nens-Companion/releases"

    fun currentVersionName(ctx: Context): String = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.packageManager.getPackageInfo(
                ctx.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0),
            ).versionName ?: "4.0.0"
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "4.0.0"
        }
    }.getOrDefault("4.0.0")

    fun parseVersionTuple(raw: String): List<Int>? {
        val core = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        if (core.isBlank()) return null
        val nums = core.split('.').map { it.trim().toIntOrNull() ?: return null }
        return listOf(
            nums.getOrElse(0) { 0 },
            nums.getOrElse(1) { 0 },
            nums.getOrElse(2) { 0 },
        )
    }

    fun isNewer(candidateTag: String, runningVersion: String): Boolean {
        val c = parseVersionTuple(candidateTag) ?: return false
        val r = parseVersionTuple(runningVersion) ?: return false
        for (i in 0..2) {
            if (c[i] != r[i]) return c[i] > r[i]
        }
        val candPre = candidateTag.contains('-')
        val runPre = runningVersion.contains('-')
        return !candPre && runPre
    }

    fun checkLatestRelease(ctx: Context): AppReleaseUpdate? {
        val currentVer = currentVersionName(ctx)
        val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Nens-Companion-Android")
        }
        val body = try {
            if (conn.responseCode !in 200..299) {
                error("GitHub API HTTP ${conn.responseCode}")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }

        val arr = JSONArray(body)
        var bestTuple: List<Int>? = null
        var best: AppReleaseUpdate? = null
        for (i in 0 until arr.length()) {
            val rel = arr.optJSONObject(i) ?: continue
            if (rel.optBoolean("draft", false)) continue
            val tag = rel.optString("tag_name", "").trim()
            if (tag.isEmpty() || !isNewer(tag, currentVer)) continue
            val tuple = parseVersionTuple(tag) ?: continue

            val assets = rel.optJSONArray("assets") ?: JSONArray()
            var apkAsset: JSONObject? = null
            var shaAsset: JSONObject? = null
            for (j in 0 until assets.length()) {
                val a = assets.optJSONObject(j) ?: continue
                val name = a.optString("name", "").lowercase()
                if (apkAsset == null && name.endsWith(".apk")) {
                    apkAsset = a
                }
                if (shaAsset == null && (name.endsWith(".sha256") || name == "checksums.txt" || name == "sha256sums.txt")) {
                    shaAsset = a
                }
            }
            val apkUrl = apkAsset?.optString("browser_download_url", "").orEmpty()
            if (apkUrl.isBlank()) continue

            val shouldReplace = bestTuple == null || (0..2).any { idx ->
                if (tuple[idx] != bestTuple!![idx]) tuple[idx] > bestTuple!![idx] else false
            }.let { greater ->
                val eq = (0..2).all { idx -> tuple[idx] == bestTuple!![idx] }
                if (eq) !tag.contains('-') else greater
            }
            if (shouldReplace) {
                bestTuple = tuple
                best = AppReleaseUpdate(
                    versionTag = tag,
                    title = rel.optString("name", tag).ifBlank { tag },
                    apkUrl = apkUrl,
                    checksumUrl = shaAsset?.optString("browser_download_url", "")?.takeIf { it.isNotBlank() },
                    htmlUrl = rel.optString("html_url", "https://github.com/lithooo/Nens-Companion/releases"),
                )
            }
        }
        return best
    }

    fun downloadAndVerifyApk(
        ctx: Context,
        apkUrl: String,
        checksumUrl: String?,
        onProgress: (Float, String) -> Unit,
    ): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val apkFile = File(dir, "NensCompanion-update.apk")
        val tmpFile = File(dir, "NensCompanion-update.apk.part")
        if (tmpFile.exists()) tmpFile.delete()

        onProgress(0.02f, "Downloading APK...")
        val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 12_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "Nens-Companion-Android")
        }
        try {
            if (conn.responseCode !in 200..299) {
                error("Download failed: HTTP ${conn.responseCode}")
            }
            val total = conn.contentLengthLong
            BufferedInputStream(conn.inputStream, 32_768).use { inp ->
                FileOutputStream(tmpFile).use { out ->
                    val buf = ByteArray(32_768)
                    var done = 0L
                    var lastReport = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (total > 0 && now - lastReport >= 120L) {
                            lastReport = now
                            val frac = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            onProgress(frac * 0.9f, "Downloading ${(frac * 100).toInt()}%...")
                        }
                    }
                    out.flush()
                }
            }
            if (tmpFile.length() < 64 * 1024L) {
                error("Downloaded APK unexpectedly small")
            }
        } finally {
            conn.disconnect()
        }

        if (!checksumUrl.isNullOrBlank()) {
            onProgress(0.94f, "Verifying SHA-256...")
            val cConn = (URL(checksumUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "Nens-Companion-Android")
            }
            val txt = try {
                if (cConn.responseCode in 200..299) {
                    cConn.inputStream.bufferedReader().use { it.readText() }
                } else ""
            } finally {
                cConn.disconnect()
            }
            val expected = Regex("[0-9a-fA-F]{64}").find(txt)?.value?.lowercase()
            if (expected != null) {
                val md = MessageDigest.getInstance("SHA-256")
                tmpFile.inputStream().use { inp ->
                    val buf = ByteArray(16_384)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        md.update(buf, 0, n)
                    }
                }
                val actual = md.digest().joinToString("") { "%02x".format(it) }
                if (actual != expected) {
                    tmpFile.delete()
                    error("APK SHA-256 verification failed")
                }
            }
        }

        if (apkFile.exists()) apkFile.delete()
        if (!tmpFile.renameTo(apkFile)) {
            tmpFile.copyTo(apkFile, overwrite = true)
            tmpFile.delete()
        }
        onProgress(1f, "Ready to install")
        return apkFile
    }

    fun launchApkInstaller(ctx: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${ctx.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(permIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(installIntent)
        return true
    }
}
