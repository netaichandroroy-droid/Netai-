package com.example.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

class CloudSyncPrefsStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val pendingLock = Any()

    fun isAutoSyncEnabled(): Boolean {
        return prefs.getBoolean(KEY_AUTO_SYNC_ENABLED, true)
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        prefs.edit(commit = true) {
            putBoolean(KEY_AUTO_SYNC_ENABLED, enabled)
        }
    }

    private fun ensureAuthSessionHydratedLocked() {
        val hasPrefs = prefs.contains(KEY_EXPLICIT_GOOGLE_SIGN_OUT) ||
            prefs.contains(KEY_HAS_GOOGLE_SESSION) ||
            prefs.contains(KEY_GOOGLE_EMAIL)
        if (hasPrefs) return
        val raw = DurableLocalVault.getSection(appContext, VAULT_SECTION_AUTH_SESSION) ?: return
        runCatching {
            val obj = JSONObject(raw)
            prefs.edit(commit = true) {
                putBoolean(
                    KEY_EXPLICIT_GOOGLE_SIGN_OUT,
                    obj.optBoolean(KEY_EXPLICIT_GOOGLE_SIGN_OUT, false)
                )
                putBoolean(
                    KEY_HAS_GOOGLE_SESSION,
                    obj.optBoolean(KEY_HAS_GOOGLE_SESSION, false)
                )
                val email = obj.optString(KEY_GOOGLE_EMAIL, "").trim()
                if (email.isNotEmpty()) putString(KEY_GOOGLE_EMAIL, email)
                val name = obj.optString(KEY_GOOGLE_NAME, "").trim()
                if (name.isNotEmpty()) putString(KEY_GOOGLE_NAME, name)
                val uid = obj.optString(KEY_GOOGLE_UID, "").trim()
                if (uid.isNotEmpty()) putString(KEY_GOOGLE_UID, uid)
            }
        }
    }

    private fun mirrorAuthSessionToVaultLocked() {
        val obj = JSONObject().apply {
            put(KEY_EXPLICIT_GOOGLE_SIGN_OUT, prefs.getBoolean(KEY_EXPLICIT_GOOGLE_SIGN_OUT, false))
            put(KEY_HAS_GOOGLE_SESSION, prefs.getBoolean(KEY_HAS_GOOGLE_SESSION, false))
            put(KEY_GOOGLE_EMAIL, prefs.getString(KEY_GOOGLE_EMAIL, "").orEmpty())
            put(KEY_GOOGLE_NAME, prefs.getString(KEY_GOOGLE_NAME, "").orEmpty())
            put(KEY_GOOGLE_UID, prefs.getString(KEY_GOOGLE_UID, "").orEmpty())
        }
        DurableLocalVault.putSection(appContext, VAULT_SECTION_AUTH_SESSION, obj.toString())
    }

    fun isExplicitGoogleSignOut(): Boolean {
        synchronized(pendingLock) {
            ensureAuthSessionHydratedLocked()
            return prefs.getBoolean(KEY_EXPLICIT_GOOGLE_SIGN_OUT, false)
        }
    }

    fun setExplicitGoogleSignOut(signedOut: Boolean) {
        synchronized(pendingLock) {
            ensureAuthSessionHydratedLocked()
            prefs.edit(commit = true) {
                putBoolean(KEY_EXPLICIT_GOOGLE_SIGN_OUT, signedOut)
                if (signedOut) {
                    putBoolean(KEY_HAS_GOOGLE_SESSION, false)
                }
            }
            mirrorAuthSessionToVaultLocked()
        }
    }

    fun saveSignedInGoogleAccount(
        email: String,
        displayName: String = "",
        uid: String = ""
    ) {
        synchronized(pendingLock) {
            ensureAuthSessionHydratedLocked()
            val cleanEmail = email.trim()
            val cleanName = displayName.trim()
            val cleanUid = uid.trim()
            prefs.edit(commit = true) {
                putBoolean(KEY_EXPLICIT_GOOGLE_SIGN_OUT, false)
                putBoolean(KEY_HAS_GOOGLE_SESSION, true)
                if (cleanEmail.isNotEmpty()) {
                    putString(KEY_GOOGLE_EMAIL, cleanEmail)
                }
                if (cleanName.isNotEmpty()) {
                    putString(KEY_GOOGLE_NAME, cleanName)
                }
                if (cleanUid.isNotEmpty()) {
                    putString(KEY_GOOGLE_UID, cleanUid)
                }
            }
            mirrorAuthSessionToVaultLocked()
        }
    }

    fun markExplicitGoogleSignOut() {
        synchronized(pendingLock) {
            ensureAuthSessionHydratedLocked()
            prefs.edit(commit = true) {
                putBoolean(KEY_EXPLICIT_GOOGLE_SIGN_OUT, true)
                putBoolean(KEY_HAS_GOOGLE_SESSION, false)
                remove(KEY_GOOGLE_EMAIL)
                remove(KEY_GOOGLE_NAME)
                remove(KEY_GOOGLE_UID)
            }
            mirrorAuthSessionToVaultLocked()
        }
    }

    fun hasSavedGoogleSession(): Boolean {
        synchronized(pendingLock) {
            ensureAuthSessionHydratedLocked()
            return !prefs.getBoolean(KEY_EXPLICIT_GOOGLE_SIGN_OUT, false) &&
                prefs.getBoolean(KEY_HAS_GOOGLE_SESSION, false)
        }
    }

    fun getSavedGoogleEmail(): String {
        synchronized(pendingLock) {
            ensureAuthSessionHydratedLocked()
            return prefs.getString(KEY_GOOGLE_EMAIL, "")?.trim().orEmpty()
        }
    }

    fun getSavedGoogleName(): String {
        synchronized(pendingLock) {
            ensureAuthSessionHydratedLocked()
            return prefs.getString(KEY_GOOGLE_NAME, "")?.trim().orEmpty()
        }
    }

    fun getSavedGoogleUid(): String {
        synchronized(pendingLock) {
            ensureAuthSessionHydratedLocked()
            return prefs.getString(KEY_GOOGLE_UID, "")?.trim().orEmpty()
        }
    }

    fun getLastSyncedAtMs(): Long {
        return prefs.getLong(KEY_LAST_SYNCED_AT_MS, 0L)
    }

    fun setLastSyncedAtMs(timestampMs: Long) {
        prefs.edit(commit = true) {
            putLong(KEY_LAST_SYNCED_AT_MS, timestampMs)
        }
    }

    fun getLastRestoredAtMs(): Long {
        return prefs.getLong(KEY_LAST_RESTORED_AT_MS, 0L)
    }

    fun setLastRestoredAtMs(timestampMs: Long) {
        prefs.edit(commit = true) {
            putLong(KEY_LAST_RESTORED_AT_MS, timestampMs)
        }
    }

    fun getLastRestoreSummary(): String {
        return prefs.getString(KEY_LAST_RESTORE_SUMMARY, "").orEmpty()
    }

    fun setLastRestoreSummary(summary: String) {
        prefs.edit(commit = true) {
            putString(KEY_LAST_RESTORE_SUMMARY, summary)
        }
    }

    fun isSeededForUid(uid: String): Boolean {
        if (uid.isBlank()) return false
        return prefs.getBoolean("$KEY_SEEDED_PREFIX$uid", false)
    }

    fun markSeededForUid(uid: String) {
        if (uid.isBlank()) return
        prefs.edit(commit = true) {
            putBoolean("$KEY_SEEDED_PREFIX$uid", true)
        }
    }

    fun markPendingUpsert(collection: String, docId: String) {
        val col = collection.trim()
        val id = docId.trim()
        if (col.isEmpty() || id.isEmpty()) return
        synchronized(pendingLock) {
            val upserts = readMapLocked(KEY_PENDING_UPSERTS)
            upserts.getOrPut(col) { LinkedHashSet() }.add(id)
            val deletes = readMapLocked(KEY_PENDING_DELETES)
            deletes[col]?.remove(id)
            if (deletes[col]?.isEmpty() == true) deletes.remove(col)
            writeMapsLocked(upserts, deletes)
        }
    }

    fun clearPendingUpsert(collection: String, docId: String) {
        val col = collection.trim()
        val id = docId.trim()
        if (col.isEmpty() || id.isEmpty()) return
        synchronized(pendingLock) {
            val upserts = readMapLocked(KEY_PENDING_UPSERTS)
            val removed = upserts[col]?.remove(id) == true
            if (upserts[col]?.isEmpty() == true) upserts.remove(col)
            if (removed) {
                writeSingleMapLocked(KEY_PENDING_UPSERTS, upserts)
            }
        }
    }

    fun getPendingUpserts(collection: String): Set<String> {
        val col = collection.trim()
        if (col.isEmpty()) return emptySet()
        synchronized(pendingLock) {
            return readMapLocked(KEY_PENDING_UPSERTS)[col]?.toSet() ?: emptySet()
        }
    }

    fun markPendingDelete(collection: String, docId: String) {
        val col = collection.trim()
        val id = docId.trim()
        if (col.isEmpty() || id.isEmpty()) return
        synchronized(pendingLock) {
            val deletes = readMapLocked(KEY_PENDING_DELETES)
            deletes.getOrPut(col) { LinkedHashSet() }.add(id)
            val upserts = readMapLocked(KEY_PENDING_UPSERTS)
            upserts[col]?.remove(id)
            if (upserts[col]?.isEmpty() == true) upserts.remove(col)
            writeMapsLocked(upserts, deletes)
        }
    }

    fun clearPendingDelete(collection: String, docId: String) {
        val col = collection.trim()
        val id = docId.trim()
        if (col.isEmpty() || id.isEmpty()) return
        synchronized(pendingLock) {
            val deletes = readMapLocked(KEY_PENDING_DELETES)
            val removed = deletes[col]?.remove(id) == true
            if (deletes[col]?.isEmpty() == true) deletes.remove(col)
            if (removed) {
                writeSingleMapLocked(KEY_PENDING_DELETES, deletes)
            }
        }
    }

    fun getPendingDeletes(collection: String): Set<String> {
        val col = collection.trim()
        if (col.isEmpty()) return emptySet()
        synchronized(pendingLock) {
            return readMapLocked(KEY_PENDING_DELETES)[col]?.toSet() ?: emptySet()
        }
    }

    fun hasPendingMutations(): Boolean {
        return getPendingMutationCount() > 0
    }

    fun getPendingMutationCount(): Int {
        synchronized(pendingLock) {
            val upserts = readMapLocked(KEY_PENDING_UPSERTS).values.sumOf { it.size }
            val deletes = readMapLocked(KEY_PENDING_DELETES).values.sumOf { it.size }
            return upserts + deletes
        }
    }

    fun getConfirmedServerIds(uid: String, collection: String): Set<String> {
        val cleanUid = uid.trim()
        val col = collection.trim()
        if (cleanUid.isEmpty() || col.isEmpty()) return emptySet()
        synchronized(pendingLock) {
            return readStringSetLocked(confirmedKey(cleanUid, col))
        }
    }

    fun addConfirmedServerIds(uid: String, collection: String, docIds: Collection<String>) {
        val cleanUid = uid.trim()
        val col = collection.trim()
        if (cleanUid.isEmpty() || col.isEmpty() || docIds.isEmpty()) return
        synchronized(pendingLock) {
            val key = confirmedKey(cleanUid, col)
            val current = readStringSetLocked(key).toMutableSet()
            var changed = false
            docIds.forEach { raw ->
                val clean = raw.trim()
                if (clean.isNotEmpty() && current.add(clean)) {
                    changed = true
                }
            }
            if (changed) {
                writeStringSetLocked(key, current)
            }
        }
    }

    fun removeConfirmedServerId(uid: String, collection: String, docId: String) {
        val cleanUid = uid.trim()
        val col = collection.trim()
        val id = docId.trim()
        if (cleanUid.isEmpty() || col.isEmpty() || id.isEmpty()) return
        synchronized(pendingLock) {
            val key = confirmedKey(cleanUid, col)
            val current = readStringSetLocked(key).toMutableSet()
            if (current.remove(id)) {
                writeStringSetLocked(key, current)
            }
        }
    }

    fun replaceConfirmedServerIds(uid: String, collection: String, docIds: Collection<String>) {
        val cleanUid = uid.trim()
        val col = collection.trim()
        if (cleanUid.isEmpty() || col.isEmpty()) return
        synchronized(pendingLock) {
            val cleanSet = docIds.mapNotNullTo(LinkedHashSet()) { it.trim().takeIf { s -> s.isNotEmpty() } }
            writeStringSetLocked(confirmedKey(cleanUid, col), cleanSet)
        }
    }

    private fun confirmedKey(uid: String, collection: String): String =
        "${KEY_CONFIRMED_PREFIX}${uid}_$collection"

    private fun readStringSetLocked(key: String): Set<String> {
        val raw = prefs.getString(key, null).orEmpty()
        if (raw.isBlank()) return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            val set = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty()) set.add(item)
            }
            set
        }.getOrElse { emptySet() }
    }

    private fun writeStringSetLocked(key: String, ids: Set<String>) {
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        prefs.edit(commit = true) {
            putString(key, arr.toString())
        }
    }

    private fun readMapLocked(key: String): MutableMap<String, MutableSet<String>> {
        val raw = prefs.getString(key, null).orEmpty()
        if (raw.isBlank()) return LinkedHashMap()
        return runCatching {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, MutableSet<String>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val col = keys.next()
                val arr = obj.optJSONArray(col) ?: continue
                val set = LinkedHashSet<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (item.isNotEmpty()) set.add(item)
                }
                if (set.isNotEmpty()) {
                    out[col] = set
                }
            }
            out
        }.getOrElse { LinkedHashMap() }
    }

    private fun serializeMap(map: Map<String, Set<String>>): String {
        val obj = JSONObject()
        map.forEach { (col, ids) ->
            if (ids.isNotEmpty()) {
                val arr = JSONArray()
                ids.forEach { arr.put(it) }
                obj.put(col, arr)
            }
        }
        return obj.toString()
    }

    private fun writeSingleMapLocked(key: String, map: Map<String, Set<String>>) {
        val encoded = serializeMap(map)
        prefs.edit(commit = true) {
            putString(key, encoded)
        }
    }

    private fun writeMapsLocked(
        upserts: Map<String, Set<String>>,
        deletes: Map<String, Set<String>>
    ) {
        val encodedUpserts = serializeMap(upserts)
        val encodedDeletes = serializeMap(deletes)
        prefs.edit(commit = true) {
            putString(KEY_PENDING_UPSERTS, encodedUpserts)
            putString(KEY_PENDING_DELETES, encodedDeletes)
        }
    }

    companion object {
        private const val PREFS_NAME = "hisab_cloud_sync_prefs"
        private const val VAULT_SECTION_AUTH_SESSION = "cloud_google_auth_session_json"
        private const val KEY_AUTO_SYNC_ENABLED = "auto_sync_enabled"
        private const val KEY_EXPLICIT_GOOGLE_SIGN_OUT = "explicit_google_sign_out"
        private const val KEY_HAS_GOOGLE_SESSION = "has_google_session"
        private const val KEY_GOOGLE_EMAIL = "saved_google_email"
        private const val KEY_GOOGLE_NAME = "saved_google_name"
        private const val KEY_GOOGLE_UID = "saved_google_uid"
        private const val KEY_LAST_SYNCED_AT_MS = "last_synced_at_ms"
        private const val KEY_LAST_RESTORED_AT_MS = "last_restored_at_ms"
        private const val KEY_LAST_RESTORE_SUMMARY = "last_restore_summary"
        private const val KEY_SEEDED_PREFIX = "seeded_uid_"
        private const val KEY_CONFIRMED_PREFIX = "confirmed_ids_"
        private const val KEY_PENDING_UPSERTS = "pending_upserts_json"
        private const val KEY_PENDING_DELETES = "pending_deletes_json"
    }
}
