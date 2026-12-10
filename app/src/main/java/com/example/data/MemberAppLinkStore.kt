package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class MemberAppLinkStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getDownloadUrl(): String {
        synchronized(storeLock) {
            val fromPrefs = if (prefs.contains(KEY_DOWNLOAD_URL)) {
                prefs.getString(KEY_DOWNLOAD_URL, "")?.trim().orEmpty()
            } else {
                ""
            }
            if (fromPrefs.isNotEmpty() && !isBlockedPreviewUrl(fromPrefs)) return normalizeHttpScheme(fromPrefs)
            if (!prefs.contains(KEY_DOWNLOAD_URL)) {
                val fromVault = DurableLocalVault.getSection(appContext, VAULT_SECTION)?.trim().orEmpty()
                if (fromVault.isNotEmpty() && !isBlockedPreviewUrl(fromVault)) {
                    val normalizedVault = normalizeHttpScheme(fromVault)
                    prefs.edit(commit = true) { putString(KEY_DOWNLOAD_URL, normalizedVault) }
                    return normalizedVault
                }
            }
            return ""
        }
    }

    fun getEffectiveMemberLink(): String {
        return getDownloadUrl().ifBlank { DEFAULT_MEMBER_APP_URL }
    }

    fun buildWebsiteLaunchUrl(memberCode: String? = null): String {
        val base = getEffectiveMemberLink()
        val cleanCode = memberCode?.trim().orEmpty()
        if (cleanCode.isEmpty()) return base
        return runCatching {
            base.toUri()
                .buildUpon()
                .appendQueryParameter("member", cleanCode)
                .build()
                .toString()
        }.getOrDefault(base)
    }

    fun buildMemberInviteText(memberCode: String? = null): String {
        val link = buildWebsiteLaunchUrl(memberCode)
        val idLine = if (!memberCode.isNullOrBlank()) {
            "\nLogin ID: ${memberCode.trim()}\nPassword: ${memberCode.trim()} (or your updated password)"
        } else {
            "\nLogin rule: Use your member Code as both Login ID and initial Password."
        }
        return "Website & Mobile App Link: $link$idLine"
    }

    fun saveDownloadUrl(rawUrl: String): Result<String> {
        val cleaned = rawUrl.trim()
        synchronized(storeLock) {
            if (cleaned.isEmpty()) {
                val prefsOk = prefs.edit().remove(KEY_DOWNLOAD_URL).commit()
                val vaultOk = DurableLocalVault.removeSection(appContext, VAULT_SECTION)
                return if (prefsOk || vaultOk) {
                    Result.success("")
                } else {
                    Result.failure(IllegalStateException("Could not update download link in storage."))
                }
            }
            if (cleaned.any { it.isWhitespace() }) {
                return Result.failure(
                    IllegalArgumentException("Please enter a valid http:// or https:// download link.")
                )
            }
            val hasExplicitScheme = HAS_SCHEME_REGEX.matches(cleaned) && !HOST_PORT_REGEX.matches(cleaned)
            val normalizedRaw = if (!hasExplicitScheme) {
                "https://$cleaned"
            } else {
                cleaned
            }
            val normalized = normalizeHttpScheme(normalizedRaw)
            if (!isValidHttpUrl(normalized)) {
                return Result.failure(
                    IllegalArgumentException("Please enter a valid http:// or https:// download link.")
                )
            }
            if (isBlockedPreviewUrl(normalized)) {
                return Result.failure(
                    IllegalArgumentException("Please use your GitHub Pages website link instead of an AI Studio preview link.")
                )
            }
            val prefsOk = prefs.edit().putString(KEY_DOWNLOAD_URL, normalized).commit()
            val vaultOk = DurableLocalVault.putSection(appContext, VAULT_SECTION, normalized)
            if (!prefsOk && !vaultOk) {
                return Result.failure(IllegalStateException("Could not save download link to storage."))
            }
            return Result.success(normalized)
        }
    }

    fun prepareApkShareUri(): Uri? {
        return runCatching {
            val sourcePath = appContext.applicationInfo.sourceDir ?: return null
            val sourceFile = File(sourcePath)
            if (!sourceFile.exists() || !sourceFile.isFile) return null

            val shareDir = File(appContext.cacheDir, SHARE_DIR_NAME).apply {
                if (!exists()) mkdirs()
            }
            val destFile = File(shareDir, APK_SHARE_FILE_NAME).canonicalFile
            val canonicalShareDir = shareDir.canonicalFile
            if (!destFile.path.startsWith(canonicalShareDir.path + File.separator)) {
                return null
            }

            FileInputStream(sourceFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                destFile
            )
        }.getOrNull()
    }

    companion object {
        private val storeLock = Any()
        const val DEFAULT_MEMBER_APP_URL = "https://netaichandroroy-droid.github.io/Netai-/"
        const val DEFAULT_WEBSITE_URL = DEFAULT_MEMBER_APP_URL
        private const val PREFS_NAME = "hisab_member_app_link_prefs"
        private const val KEY_DOWNLOAD_URL = "member_app_download_url"
        private const val VAULT_SECTION = "member_app_download_url"
        private const val SHARE_DIR_NAME = "share"
        private const val APK_SHARE_FILE_NAME = "Member_Mobile_App.apk"
        private val HAS_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")
        private val HOST_PORT_REGEX = Regex("^[a-zA-Z0-9.-]+:\\d+(/.*)?$")

        fun isBlockedPreviewUrl(url: String): Boolean {
            val host = runCatching { url.trim().toUri().host?.lowercase() }.getOrNull().orEmpty()
            if (host.isEmpty()) return false
            return (host.startsWith("ais-dev-") || host.startsWith("ais-pre-")) &&
                host.endsWith(".run.app")
        }

        fun resolveDisplayUrl(customUrl: String): String {
            val trimmed = customUrl.trim()
            return trimmed.takeIf { isValidHttpUrl(it) && !isBlockedPreviewUrl(it) } ?: DEFAULT_MEMBER_APP_URL
        }

        fun normalizeHttpScheme(url: String): String {
            val trimmed = url.trim()
            return when {
                trimmed.startsWith("https://", ignoreCase = true) -> "https://" + trimmed.substring(8)
                trimmed.startsWith("http://", ignoreCase = true) -> "http://" + trimmed.substring(7)
                else -> trimmed
            }
        }

        fun isValidHttpUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
            val parsed = runCatching { trimmed.toUri() }.getOrNull() ?: return false
            val scheme = parsed.scheme?.lowercase() ?: return false
            val host = parsed.host?.trim() ?: return false
            return (scheme == "https" || scheme == "http") &&
                host.isNotEmpty() &&
                !host.contains(':') &&
                (host.contains('.') || host.equals("localhost", ignoreCase = true))
        }

        fun openUrlSafely(context: Context, url: String): Boolean {
            val cleaned = url.trim()
            if (!isValidHttpUrl(cleaned)) return false
            return runCatching {
                val intent = Intent(Intent.ACTION_VIEW, cleaned.toUri()).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        fun shareApkOrLink(context: Context, apkUri: Uri?, downloadUrl: String): Boolean {
            val effectiveUrl = resolveDisplayUrl(downloadUrl)
            return runCatching {
                val intent = if (apkUri != null) {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_STREAM, apkUri)
                        putExtra(
                            Intent.EXTRA_SUBJECT,
                            "Member Mobile App (APK)"
                        )
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "Member Mobile App & Login Link: $effectiveUrl\nLogin rule: Use your member Code as both Login ID and initial Password."
                        )
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "Member Mobile App & Login Link: $effectiveUrl\nLogin rule: Use your member Code as both Login ID and initial Password."
                        )
                    }
                }
                val chooser = Intent.createChooser(intent, "Share Member Mobile App").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                true
            }.getOrDefault(false)
        }
    }
}
