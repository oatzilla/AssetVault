package com.assetvault.app.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.assetvault.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class ReleaseUpdateInfo(
    val tagName: String,
    val versionClean: String,
    val title: String,
    val releaseNotes: String,
    val publishedAt: String,
    val assetId: Long,
    val assetName: String,
    val assetSizeBytes: Long,
    val directDownloadUrl: String,
    val viaCloudflareProxy: Boolean
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val info: ReleaseUpdateInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String, val latestTag: String) : UpdateCheckResult()
    data class NeedsToken(val message: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * In-App OTA Self-Updater via GitHub Releases (supports Private Repos via Cloudflare Proxy or Fine-Grained GitHub PAT,
 * as well as Public Repos directly).
 */
object GitHubUpdater {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /**
     * Pure semantic version comparator (e.g., "v1.4.1" > "1.4.0", "v2.0" > "1.9.9").
     */
    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val r = parseSemver(remoteTag)
        val c = parseSemver(currentVersion)
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    fun normalizeTag(tag: String): String = tag.trim().removePrefix("v").removePrefix("V")

    private fun parseSemver(ver: String): List<Int> {
        val core = normalizeTag(ver).substringBefore("-")
        return core.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    }

    suspend fun checkLatestRelease(
        repoSlug: String,
        githubToken: String?,
        cloudflareApiUrl: String,
        cloudflareApiToken: String,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cleanRepo = repoSlug.trim().removePrefix("https://github.com/").trim('/')
        val cleanGhToken = githubToken?.trim().orEmpty()

        // 1. If user configured a GitHub Token (fine-grained read-only PAT), query GitHub Releases API directly
        if (cleanGhToken.isNotBlank()) {
            return@withContext checkDirectGitHub(cleanRepo, cleanGhToken, currentVersion)
        }

        // 2. Try Cloudflare Worker Private Proxy (/v1/update/latest) first if configured
        if (cloudflareApiUrl.isNotBlank() && cloudflareApiToken.isNotBlank()) {
            val cfResult = runCatching {
                val req = Request.Builder()
                    .url("${cloudflareApiUrl.trimEnd('/')}/v1/update/latest")
                    .header("Authorization", "Bearer $cloudflareApiToken")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val j = JSONObject(body)
                        val tag = j.optString("tag_name")
                        if (tag.isBlank()) return@use null
                        val info = ReleaseUpdateInfo(
                            tagName = tag,
                            versionClean = normalizeTag(tag),
                            title = j.optString("name", tag),
                            releaseNotes = j.optString("body", ""),
                            publishedAt = j.optString("published_at", ""),
                            assetId = j.optLong("asset_id", 0L),
                            assetName = j.optString("asset_name", "AssetVault.apk"),
                            assetSizeBytes = j.optLong("asset_size", 0L),
                            directDownloadUrl = "${cloudflareApiUrl.trimEnd('/')}/v1/update/download/${j.optLong("asset_id", 0L)}",
                            viaCloudflareProxy = true
                        )
                        if (isNewerVersion(tag, currentVersion) && info.assetId > 0L) {
                            UpdateCheckResult.UpdateAvailable(info)
                        } else {
                            UpdateCheckResult.UpToDate(currentVersion, tag)
                        }
                    } else {
                        null
                    }
                }
            }.getOrNull()
            if (cfResult != null) return@withContext cfResult
        }

        // 3. Fallback to direct GitHub Releases API (works for public repos; prompts for PAT on private repos)
        checkDirectGitHub(cleanRepo, "", currentVersion)
    }

    private fun checkDirectGitHub(
        repoSlug: String,
        ghToken: String,
        currentVersion: String
    ): UpdateCheckResult {
        return try {
            val reqBuilder = Request.Builder()
                .url("https://api.github.com/repos/$repoSlug/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "AssetVault-Android/$currentVersion")
            if (ghToken.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $ghToken")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 404 || resp.code == 401 || resp.code == 403) {
                    return if (ghToken.isBlank()) {
                        UpdateCheckResult.NeedsToken(
                            "Repo เป็นแบบ Private — กรุณาใส่ GitHub Token (สิทธิ์ Contents: Read-only) หรือตั้ง GITHUB_TOKEN บน Cloudflare Worker เพื่อตรวจสอบอัปเดต"
                        )
                    } else {
                        UpdateCheckResult.Error("GitHub ตอบกลับ HTTP ${resp.code} — ตรวจสอบชื่อ Repo หรือสิทธิ์ของ Token")
                    }
                }
                if (!resp.isSuccessful) {
                    return UpdateCheckResult.Error("ตรวจสอบอัปเดตไม่สำเร็จ (HTTP ${resp.code})")
                }
                val j = JSONObject(body)
                val tag = j.optString("tag_name")
                val assets = j.optJSONArray("assets")
                var apkId = 0L
                var apkName = "AssetVault.apk"
                var apkSize = 0L
                var apkApiUrl = ""
                var browserUrl = ""

                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkId = a.optLong("id", 0L)
                            apkName = name
                            apkSize = a.optLong("size", 0L)
                            apkApiUrl = a.optString("url")
                            browserUrl = a.optString("browser_download_url")
                            break
                        }
                    }
                }

                if (!isNewerVersion(tag, currentVersion)) {
                    return UpdateCheckResult.UpToDate(currentVersion, tag)
                }
                if (apkId == 0L && browserUrl.isBlank()) {
                    return UpdateCheckResult.Error("พบเวอร์ชันใหม่ $tag แต่ยังไม่มีไฟล์ .apk แนบใน Release")
                }

                val downloadUrl = if (ghToken.isNotBlank() && apkApiUrl.isNotBlank()) apkApiUrl else browserUrl
                UpdateCheckResult.UpdateAvailable(
                    ReleaseUpdateInfo(
                        tagName = tag,
                        versionClean = normalizeTag(tag),
                        title = j.optString("name", tag),
                        releaseNotes = j.optString("body", ""),
                        publishedAt = j.optString("published_at", ""),
                        assetId = apkId,
                        assetName = apkName,
                        assetSizeBytes = apkSize,
                        directDownloadUrl = downloadUrl,
                        viaCloudflareProxy = false
                    )
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("เชื่อมต่อ GitHub ไม่สำเร็จ: ${e.message ?: "unknown"}")
        }
    }

    /**
     * Streams APK download directly to cacheDir/updates/ while reporting progress (0f..1f).
     */
    suspend fun downloadUpdateApk(
        context: Context,
        info: ReleaseUpdateInfo,
        githubToken: String?,
        cloudflareApiToken: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val reqBuilder = Request.Builder()
                .url(info.directDownloadUrl)
                .header("User-Agent", "AssetVault-Android/${BuildConfig.VERSION_NAME}")

            if (info.viaCloudflareProxy) {
                reqBuilder.header("Authorization", "Bearer $cloudflareApiToken")
            } else if (!githubToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${githubToken.trim()}")
                reqBuilder.header("Accept", "application/octet-stream")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("ดาวน์โหลด APK ไม่สำเร็จ (HTTP ${resp.code})"))
                }
                val body = resp.body ?: return@withContext Result.failure(IllegalStateException("ไม่พบข้อมูลไฟล์ APK"))
                val total = body.contentLength().takeIf { it > 0 } ?: info.assetSizeBytes.coerceAtLeast(1L)

                val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
                // Clean old cached APKs
                updateDir.listFiles()?.forEach { it.delete() }
                val outFile = File(updateDir, "AssetVault_${info.versionClean}.apk")

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var read: Int
                        var lastPct = -1
                        while (input.read(buf).also { read = it } != -1) {
                            output.write(buf, 0, read)
                            downloaded += read
                            val frac = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            val pct = (frac * 100).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(frac)
                            }
                        }
                    }
                }
                onProgress(1f)
                Result.success(outFile)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Triggers Android native Package Installer for the downloaded APK.
     * Returns false if user must first grant "Install unknown apps" permission (and opens the system screen).
     */
    fun triggerApkInstall(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }

        val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }
}
