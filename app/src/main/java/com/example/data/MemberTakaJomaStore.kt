package com.example.data

import android.content.Context
import androidx.core.content.edit
import com.example.model.MemberTakaJoma
import com.example.model.TakaJomaStatus
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class MemberTakaJomaStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun loadAll(): List<MemberTakaJoma> {
        synchronized(storeLock) {
            return loadAllLocked()
        }
    }

    private fun loadAllLocked(): List<MemberTakaJoma> {
        val dirPath = appContext.filesDir.absolutePath
        val rawFromPrefs = if (prefs.contains(KEY_SUBMISSIONS)) prefs.getString(KEY_SUBMISSIONS, null) else null
        if (cachedDirPath == dirPath && rawFromPrefs != null && rawFromPrefs == cachedRawPrefsJson) {
            cachedItems?.let { return it }
        }
        val parsedFromPrefs = rawFromPrefs?.let { parseSubmissionsJson(it) }
        if (parsedFromPrefs != null) {
            updateCacheLocked(dirPath, rawFromPrefs, parsedFromPrefs)
            return parsedFromPrefs
        }
        val rawFromVault = DurableLocalVault.getSection(appContext, VAULT_SECTION)
        val parsedFromVault = rawFromVault?.let { parseSubmissionsJson(it) }
        if (parsedFromVault != null) {
            prefs.edit(commit = true) {
                putString(KEY_SUBMISSIONS, rawFromVault)
            }
            updateCacheLocked(dirPath, rawFromVault, parsedFromVault)
            return parsedFromVault
        }
        updateCacheLocked(dirPath, null, emptyList())
        return emptyList()
    }

    private fun parseSubmissionsJson(raw: String): List<MemberTakaJoma>? {
        return runCatching {
            val array = JSONArray(raw)
            val list = ArrayList<MemberTakaJoma>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() }
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                list.add(
                    MemberTakaJoma(
                        id = id,
                        memberId = obj.optString("memberId", "").trim(),
                        name = name,
                        code = obj.optString("code", "").trim(),
                        depot = obj.optString("depot", "").trim(),
                        designation = obj.optString("designation", "").trim(),
                        area = obj.optString("area", "").trim(),
                        bankName = obj.optString("bankName", "").trim(),
                        amount = obj.optDouble("amount", 0.0).takeIf { !it.isNaN() && it >= 0.0 } ?: 0.0,
                        date = obj.optString("date", "").trim(),
                        note = obj.optString("note", "").trim(),
                        photoPath = obj.optString("photoPath", "").trim(),
                        slipHash = obj.optString("slipHash", "").trim(),
                        submittedByRole = obj.optString("submittedByRole", "MEMBER").ifBlank { "MEMBER" },
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        approvalStatus = TakaJomaStatus.fromRaw(
                            obj.optString("approvalStatus", TakaJomaStatus.APPROVED.wireValue)
                        ).wireValue,
                        reviewedAtMs = obj.optLong("reviewedAtMs", 0L)
                    )
                )
            }
            sortSubmissions(list)
        }.getOrNull()
    }

    fun loadForMember(memberId: String): List<MemberTakaJoma> {
        if (memberId.isBlank()) return emptyList()
        return loadAll().filter { it.memberId == memberId }
    }

    fun saveAll(submissions: List<MemberTakaJoma>) {
        saveAllVerified(submissions)
    }

    fun saveAllVerified(submissions: List<MemberTakaJoma>): Boolean {
        synchronized(storeLock) {
            return saveAllLocked(submissions)
        }
    }

    fun updateAtomic(
        transform: (List<MemberTakaJoma>) -> List<MemberTakaJoma>
    ): Result<List<MemberTakaJoma>> {
        synchronized(storeLock) {
            val current = loadAllLocked()
            val updated = sortSubmissions(transform(current))
            return if (saveAllLocked(updated)) {
                Result.success(updated)
            } else {
                Result.failure(IllegalStateException("Could not save deposit records to device storage."))
            }
        }
    }

    private fun saveAllLocked(submissions: List<MemberTakaJoma>): Boolean {
        val dirPath = appContext.filesDir.absolutePath
        val sorted = sortSubmissions(submissions)
        val array = JSONArray()
        for (item in sorted) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("memberId", item.memberId)
                put("name", item.name)
                put("code", item.code)
                put("depot", item.depot)
                put("designation", item.designation)
                put("area", item.area)
                put("bankName", item.bankName)
                put("amount", item.amount)
                put("date", item.date)
                put("note", item.note)
                put("photoPath", item.photoPath)
                put("slipHash", item.slipHash)
                put("submittedByRole", item.submittedByRole)
                put("createdAtMs", item.createdAtMs)
                put("approvalStatus", item.resolvedStatus.wireValue)
                put("reviewedAtMs", item.reviewedAtMs)
            }
            array.put(obj)
        }
        val json = array.toString()
        val existingPrefsJson = if (prefs.contains(KEY_SUBMISSIONS)) prefs.getString(KEY_SUBMISSIONS, null) else null
        if (existingPrefsJson == json && cachedDirPath == dirPath && cachedRawPrefsJson == json) {
            updateCacheLocked(dirPath, json, sorted)
            return true
        }
        val prefsOk = prefs.edit().putString(KEY_SUBMISSIONS, json).commit()
        val vaultOk = DurableLocalVault.putSection(appContext, VAULT_SECTION, json)
        val ok = prefsOk || vaultOk
        if (ok) {
            updateCacheLocked(dirPath, json, sorted)
        }
        return ok
    }

    fun isDuplicateSlip(slipHash: String, photoPath: String = ""): Boolean {
        val cleanHash = slipHash.trim()
        val cleanPath = photoPath.trim()
        if (cleanHash.isEmpty() && cleanPath.isEmpty()) return false
        return loadAll().any { existing ->
            (cleanHash.isNotEmpty() && existing.slipHash.equals(cleanHash, ignoreCase = true)) ||
                (cleanPath.isNotEmpty() && existing.photoPath == cleanPath)
        }
    }

    fun tryAddSubmission(entry: MemberTakaJoma): Result<List<MemberTakaJoma>> {
        synchronized(storeLock) {
            val current = loadAllLocked()
            if (current.any { it.id == entry.id }) {
                return Result.failure(
                    IllegalStateException("This deposit entry is already saved.")
                )
            }
            val cleanHash = entry.slipHash.trim()
            val cleanPath = entry.photoPath.trim()
            val hasDuplicateSlip = current.any { existing ->
                (cleanHash.isNotEmpty() && existing.slipHash.equals(cleanHash, ignoreCase = true)) ||
                    (cleanPath.isNotEmpty() && existing.photoPath == cleanPath)
            }
            if (hasDuplicateSlip) {
                return Result.failure(
                    IllegalStateException("This slip has already been submitted. Duplicate slips are not allowed.")
                )
            }
            val updated = sortSubmissions(listOf(entry) + current)
            if (!saveAllLocked(updated)) {
                return Result.failure(
                    IllegalStateException("Could not save deposit entry to device storage.")
                )
            }
            return Result.success(updated)
        }
    }

    fun addSubmission(entry: MemberTakaJoma): List<MemberTakaJoma> {
        return tryAddSubmission(entry).getOrElse { loadAll() }
    }

    fun updateApprovalStatus(
        submissionId: String,
        status: TakaJomaStatus,
        reviewedAtMs: Long = System.currentTimeMillis()
    ): List<MemberTakaJoma> {
        synchronized(storeLock) {
            val current = loadAllLocked()
            var changed = false
            val updated = current.map { item ->
                if (item.id == submissionId) {
                    changed = true
                    item.copy(
                        approvalStatus = status.wireValue,
                        reviewedAtMs = reviewedAtMs
                    )
                } else {
                    item
                }
            }
            if (changed) {
                saveAllLocked(updated)
            }
            return sortSubmissions(updated)
        }
    }

    fun deleteSubmission(
        submissionId: String,
        requesterMemberId: String? = null
    ): List<MemberTakaJoma> {
        synchronized(storeLock) {
            val current = loadAllLocked()
            val updated = current.filterNot { item ->
                item.id == submissionId && (requesterMemberId == null || item.memberId == requesterMemberId)
            }
            if (updated.size != current.size) {
                saveAllLocked(updated)
            }
            return if (requesterMemberId != null) {
                updated.filter { it.memberId == requesterMemberId }
            } else {
                updated
            }
        }
    }

    private fun sortSubmissions(list: List<MemberTakaJoma>): List<MemberTakaJoma> {
        return list.sortedWith(
            compareByDescending<MemberTakaJoma> { it.date }
                .thenByDescending { it.createdAtMs }
        )
    }

    private fun updateCacheLocked(dirPath: String, rawJson: String?, items: List<MemberTakaJoma>) {
        cachedDirPath = dirPath
        cachedRawPrefsJson = rawJson
        cachedItems = items
    }

    companion object {
        private val storeLock = Any()
        private var cachedDirPath: String? = null
        private var cachedRawPrefsJson: String? = null
        private var cachedItems: List<MemberTakaJoma>? = null
        private const val PREFS_NAME = "hisab_member_taka_joma_prefs"
        private const val KEY_SUBMISSIONS = "submissions_json"
        private const val VAULT_SECTION = "taka_joma_json"
    }
}
