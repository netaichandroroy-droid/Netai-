package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.example.R
import com.example.auth.AppLockCredentialStore
import com.example.auth.awaitGmsTask
import com.example.auth.ensureFirebaseApp
import com.example.model.AccountType
import com.example.model.BanglaFormatters
import com.example.model.HisabTransaction
import com.example.model.Member
import com.example.model.MemberTakaJoma
import com.example.model.MonthlySalesRecord
import com.example.model.OnlinePaymentAccount
import com.example.model.OnlinePaymentConfig
import com.example.model.PaymentChannel
import com.example.model.TakaJomaStatus
import com.example.model.TxType
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class CloudSyncUiState(
    val autoSyncEnabled: Boolean = true,
    val isConnected: Boolean = false,
    val accountEmail: String = "",
    val accountName: String = "",
    val isSyncing: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val lastRestoredAtMs: Long = 0L,
    val lastRestoreSummary: String = "",
    val pendingMutationsCount: Int = 0,
    val isFromCache: Boolean = false,
    val errorMessage: String? = null,
    val lastErrorCode: String? = null
)

class CloudAutoSyncRepository(
    context: Context,
    private val db: FirebaseFirestore = resolveFirestore(context)
) {
    private val appContext = context.applicationContext
    private val auth = run {
        ensureFirebaseInitialized(appContext)
        Firebase.auth
    }
    private val syncPrefs = CloudSyncPrefsStore(appContext)
    private val localTxStore = LocalTransactionStore(appContext)
    private val memberStore = MemberStore(appContext)
    private val takaJomaStore = MemberTakaJomaStore(appContext)
    private val monthlySalesStore = MonthlySalesStore(appContext)
    private val onlinePaymentStore = OnlinePaymentStore(appContext)
    private val memberAppLinkStore = MemberAppLinkStore(appContext)
    private val credentialStore = AppLockCredentialStore(appContext)
    private val driveBackupStore = GoogleDriveBackupStore(appContext)

    private val localWriteLock = Any()
    private val knownDocIds = ConcurrentHashMap.newKeySet<String>()
    private val isFlushingPending = AtomicBoolean(false)
    private val initialObserversPending = AtomicInteger(0)

    private var syncScope: CoroutineScope? = null
    private var activeSyncJob: Job? = null
    private var retryJob: Job? = null
    private var activeUid: String? = null
    private var retryAttemptCount: Int = 0
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val _syncState = MutableStateFlow(
        CloudSyncUiState(
            autoSyncEnabled = syncPrefs.isAutoSyncEnabled(),
            isConnected = auth.currentUser != null,
            accountEmail = auth.currentUser?.email.orEmpty(),
            accountName = auth.currentUser?.displayName.orEmpty(),
            lastSyncedAtMs = syncPrefs.getLastSyncedAtMs(),
            lastRestoredAtMs = syncPrefs.getLastRestoredAtMs(),
            lastRestoreSummary = syncPrefs.getLastRestoreSummary(),
            pendingMutationsCount = syncPrefs.getPendingMutationCount()
        )
    )
    val syncState: StateFlow<CloudSyncUiState> = _syncState.asStateFlow()

    private val _remoteUpdates = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val remoteUpdates: SharedFlow<Unit> = _remoteUpdates.asSharedFlow()

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google Sign-In is required for cloud sync.")
    }

    fun isAutoSyncActive(): Boolean {
        return _syncState.value.autoSyncEnabled && auth.currentUser != null
    }

    fun refreshAuthMetadata() {
        val user = auth.currentUser
        _syncState.update {
            it.copy(
                isConnected = user != null,
                accountEmail = user?.email.orEmpty(),
                accountName = user?.displayName.orEmpty(),
                lastRestoredAtMs = syncPrefs.getLastRestoredAtMs(),
                lastRestoreSummary = syncPrefs.getLastRestoreSummary(),
                pendingMutationsCount = syncPrefs.getPendingMutationCount()
            )
        }
    }

    fun refreshPendingState() {
        _syncState.update {
            it.copy(pendingMutationsCount = syncPrefs.getPendingMutationCount())
        }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        syncPrefs.setAutoSyncEnabled(enabled)
        _syncState.update { it.copy(autoSyncEnabled = enabled, errorMessage = null, lastErrorCode = null) }
        val uid = auth.currentUser?.uid
        if (enabled && !uid.isNullOrBlank()) {
            startAutoSync(uid)
        } else if (!enabled) {
            stopAutoSync()
        }
    }

    fun startAutoSync(uid: String) {
        if (uid.isBlank() || auth.currentUser?.uid != uid) return
        refreshAuthMetadata()
        if (!syncPrefs.isAutoSyncEnabled()) return
        if (activeUid == uid && activeSyncJob?.isActive == true) return

        stopAutoSync()
        activeUid = uid
        retryAttemptCount = 0
        knownDocIds.clear()
        if (credentialStore.needsCloudCredentialPush()) {
            syncPrefs.markPendingUpsert(COL_APP_CONFIG, DOC_ADMIN_AUTH)
        }

        val job = SupervisorJob()
        val scope = CoroutineScope(Dispatchers.IO + job)
        syncScope = scope
        registerNetworkCallback(uid)

        activeSyncJob = scope.launch {
            initialObserversPending.set(4)
            _syncState.update { it.copy(isSyncing = true, errorMessage = null, lastErrorCode = null) }
            try {
                seedLocalToCloudIfNeeded(uid)
                if (auth.currentUser?.uid != uid || !syncPrefs.isAutoSyncEnabled()) {
                    initialObserversPending.set(0)
                    _syncState.update { it.copy(isSyncing = false) }
                    return@launch
                }

                launch { observeTransactions(uid) }
                launch { observeMembers(uid) }
                launch { observeTakaJoma(uid) }
                launch { observeMonthlySales(uid) }
                launch { observeAppConfig(uid) }
                launch {
                    delay(3_500L)
                    if (initialObserversPending.getAndSet(0) > 0) {
                        _syncState.update { it.copy(isSyncing = false) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                initialObserversPending.set(0)
                val classified = classifyFirestoreError(t)
                Log.w("CloudAutoSync", "Auto-sync initialization error [${classified.codeLabel}]: ${t.message}")
                _syncState.update {
                    it.copy(
                        isSyncing = false,
                        errorMessage = classified.userMessage,
                        lastErrorCode = classified.codeLabel
                    )
                }
                if (syncPrefs.hasPendingMutations() && classified.isRetryableOffline) {
                    schedulePendingRetry(uid)
                }
            }
        }
    }

    fun stopAutoSync() {
        unregisterNetworkCallback()
        retryJob?.cancel()
        retryJob = null
        activeSyncJob?.cancel()
        activeSyncJob = null
        syncScope = null
        activeUid = null
        initialObserversPending.set(0)
        _syncState.update { it.copy(isSyncing = false) }
    }

    private fun registerNetworkCallback(uid: String) {
        unregisterNetworkCallback()
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (activeUid == uid && auth.currentUser?.uid == uid && syncPrefs.isAutoSyncEnabled()) {
                        retryAttemptCount = 0
                        if (syncPrefs.hasPendingMutations()) {
                            triggerPendingFlushIfNeeded(uid)
                        }
                    }
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        }.onFailure { err ->
            Log.d("CloudAutoSync", "NetworkCallback registration skipped: ${err.message}")
        }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.unregisterNetworkCallback(cb)
        }
    }

    private fun schedulePendingRetry(uid: String) {
        if (!syncPrefs.hasPendingMutations()) return
        if (auth.currentUser?.uid != uid || !syncPrefs.isAutoSyncEnabled()) return
        val scope = syncScope ?: return
        if (retryJob?.isActive == true) return
        val attempt = retryAttemptCount.coerceIn(0, 5)
        val delayMs = (3_000L shl attempt).coerceAtMost(60_000L)
        retryJob = scope.launch {
            delay(delayMs)
            if (!isActive || auth.currentUser?.uid != uid || !syncPrefs.isAutoSyncEnabled()) return@launch
            retryAttemptCount = (retryAttemptCount + 1).coerceAtMost(5)
            flushPendingMutations(uid)
        }
    }

    suspend fun syncAllNow(): Result<Unit> = withContext(Dispatchers.IO) {
        var currentPath = "users"
        return@withContext try {
            val uid = requireUserId()
            currentPath = "users/$uid"
            _syncState.update { it.copy(isSyncing = true, errorMessage = null, lastErrorCode = null) }
            pushMissingLocalRecords(uid, overwriteExisting = true)
            markSyncedNow()
            _syncState.update { it.copy(isSyncing = false, errorMessage = null, lastErrorCode = null) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val unwrapped = (e as? BatchSyncException)?.let {
                currentPath = it.path
                it.cause
            } ?: e
            handleFirestoreError(unwrapped, OperationType.WRITE, currentPath)
            val classified = classifyFirestoreError(unwrapped, currentPath)
            _syncState.update {
                it.copy(
                    isSyncing = false,
                    pendingMutationsCount = syncPrefs.getPendingMutationCount(),
                    errorMessage = classified.userMessage,
                    lastErrorCode = classified.codeLabel
                )
            }
            Result.failure(unwrapped)
        }
    }

    suspend fun restoreFromCloudNow(): Result<String> = withContext(Dispatchers.IO) {
        var currentPath = "users"
        return@withContext try {
            val uid = requireUserId()
            currentPath = "users/$uid"
            _syncState.update { it.copy(isSyncing = true, errorMessage = null, lastErrorCode = null) }
            val userDoc = db.collection("users").document(uid)

            val (txSnap, memberSnap, takaSnap, salesSnap, configSnap) = coroutineScope {
                val txDeferred = async { userDoc.collection(COL_TRANSACTIONS).get(Source.SERVER).awaitGmsTask() }
                val memberDeferred = async { userDoc.collection(COL_MEMBERS).get(Source.SERVER).awaitGmsTask() }
                val takaDeferred = async { userDoc.collection(COL_TAKA_JOMA).get(Source.SERVER).awaitGmsTask() }
                val salesDeferred = async { userDoc.collection(COL_MONTHLY_SALES).get(Source.SERVER).awaitGmsTask() }
                val configDeferred = async { userDoc.collection(COL_APP_CONFIG).get(Source.SERVER).awaitGmsTask() }
                Tuple5(
                    txDeferred.await(),
                    memberDeferred.await(),
                    takaDeferred.await(),
                    salesDeferred.await(),
                    configDeferred.await()
                )
            }

            var txCount = 0
            var memberCount = 0
            var takaCount = 0
            var salesCount = 0
            val txNewlyQueued = LinkedHashSet<String>()
            val memberNewlyQueued = LinkedHashSet<String>()
            val takaNewlyQueued = LinkedHashSet<String>()
            val salesNewlyQueued = LinkedHashSet<String>()

            synchronized(localWriteLock) {
                // 1. Transactions
                val txDeletes = syncPrefs.getPendingDeletes(COL_TRANSACTIONS)
                val txUpserts = syncPrefs.getPendingUpserts(COL_TRANSACTIONS)
                val txConfirmed = syncPrefs.getConfirmedServerIds(uid, COL_TRANSACTIONS)
                val remoteTxIds = txSnap.documents.mapTo(LinkedHashSet()) { it.id }
                remoteTxIds.forEach { knownDocIds.add("$COL_TRANSACTIONS/$it") }
                val remoteTx = txSnap.documents.mapNotNull { doc ->
                    if (doc.id in txDeletes) null else doc.toHisabTransactionOrNull()
                }
                localTxStore.updateAtomic { existingLocal ->
                    mergeRemoteAndLocal(
                        remote = remoteTx,
                        local = existingLocal,
                        idSelector = { sanitizeId(it.id) },
                        pendingUpserts = txUpserts,
                        pendingDeletes = txDeletes,
                        confirmedServerIds = txConfirmed,
                        isFromCache = false,
                        onDiscoveredUnsyncedLocalId = { txNewlyQueued.add(it) }
                    )
                }.onSuccess { txCount = it.size }
                syncPrefs.replaceConfirmedServerIds(uid, COL_TRANSACTIONS, remoteTxIds)

                // 2. Members
                val memberDeletes = syncPrefs.getPendingDeletes(COL_MEMBERS)
                val memberUpserts = syncPrefs.getPendingUpserts(COL_MEMBERS)
                val memberConfirmed = syncPrefs.getConfirmedServerIds(uid, COL_MEMBERS)
                val remoteMemberIds = memberSnap.documents.mapTo(LinkedHashSet()) { it.id }
                remoteMemberIds.forEach { knownDocIds.add("$COL_MEMBERS/$it") }
                memberStore.updateAtomic { existingLocal ->
                    val existingPhotos = existingLocal.associate { it.id to it.profilePhotoPath }
                    val remoteMembers = memberSnap.documents.mapNotNull { doc ->
                        if (doc.id in memberDeletes) null
                        else doc.toMemberOrNull(existingPhotos[doc.id].orEmpty())
                    }
                    mergeRemoteAndLocal(
                        remote = remoteMembers,
                        local = existingLocal,
                        idSelector = { sanitizeId(it.id) },
                        pendingUpserts = memberUpserts,
                        pendingDeletes = memberDeletes,
                        confirmedServerIds = memberConfirmed,
                        isFromCache = false,
                        onDiscoveredUnsyncedLocalId = { memberNewlyQueued.add(it) }
                    ).sortedBy { it.createdAtMs }
                }.onSuccess { memberCount = it.size }
                syncPrefs.replaceConfirmedServerIds(uid, COL_MEMBERS, remoteMemberIds)

                // 3. Taka Joma
                val takaDeletes = syncPrefs.getPendingDeletes(COL_TAKA_JOMA)
                val takaUpserts = syncPrefs.getPendingUpserts(COL_TAKA_JOMA)
                val takaConfirmed = syncPrefs.getConfirmedServerIds(uid, COL_TAKA_JOMA)
                val remoteTakaIds = takaSnap.documents.mapTo(LinkedHashSet()) { it.id }
                remoteTakaIds.forEach { knownDocIds.add("$COL_TAKA_JOMA/$it") }
                takaJomaStore.updateAtomic { existingLocal ->
                    val existingPhotos = existingLocal.associate { it.id to it.photoPath }
                    val remoteTaka = takaSnap.documents.mapNotNull { doc ->
                        if (doc.id in takaDeletes) null
                        else doc.toMemberTakaJomaOrNull(existingPhotos[doc.id].orEmpty())
                    }
                    mergeRemoteAndLocal(
                        remote = remoteTaka,
                        local = existingLocal,
                        idSelector = { sanitizeId(it.id) },
                        pendingUpserts = takaUpserts,
                        pendingDeletes = takaDeletes,
                        confirmedServerIds = takaConfirmed,
                        isFromCache = false,
                        onDiscoveredUnsyncedLocalId = { takaNewlyQueued.add(it) }
                    )
                }.onSuccess { takaCount = it.size }
                syncPrefs.replaceConfirmedServerIds(uid, COL_TAKA_JOMA, remoteTakaIds)

                // 4. Monthly Sales
                val salesDeletes = syncPrefs.getPendingDeletes(COL_MONTHLY_SALES)
                val salesUpserts = syncPrefs.getPendingUpserts(COL_MONTHLY_SALES)
                val salesConfirmed = syncPrefs.getConfirmedServerIds(uid, COL_MONTHLY_SALES)
                val remoteSalesIds = salesSnap.documents.mapTo(LinkedHashSet()) { it.id }
                remoteSalesIds.forEach { knownDocIds.add("$COL_MONTHLY_SALES/$it") }
                monthlySalesStore.updateAtomic { existingLocal ->
                    val remoteSales = salesSnap.documents.mapNotNull { doc ->
                        if (doc.id in salesDeletes) null else doc.toMonthlySalesOrNull()
                    }
                    mergeRemoteAndLocal(
                        remote = remoteSales,
                        local = existingLocal,
                        idSelector = { sanitizeId(it.id) },
                        pendingUpserts = salesUpserts,
                        pendingDeletes = salesDeletes,
                        confirmedServerIds = salesConfirmed,
                        isFromCache = false,
                        onDiscoveredUnsyncedLocalId = { salesNewlyQueued.add(it) }
                    )
                }.onSuccess { salesCount = it.size }
                syncPrefs.replaceConfirmedServerIds(uid, COL_MONTHLY_SALES, remoteSalesIds)

                // 5. App Config
                val pendingConfigUpserts = syncPrefs.getPendingUpserts(COL_APP_CONFIG)
                val remoteConfigIds = configSnap.documents.mapTo(LinkedHashSet()) { it.id }
                configSnap.documents.forEach { doc ->
                    knownDocIds.add("$COL_APP_CONFIG/${doc.id}")
                    if (doc.id !in pendingConfigUpserts) {
                        applyConfigDocument(doc)
                    }
                }
                syncPrefs.replaceConfirmedServerIds(uid, COL_APP_CONFIG, remoteConfigIds)
            }

            txNewlyQueued.forEach { syncPrefs.markPendingUpsert(COL_TRANSACTIONS, it) }
            memberNewlyQueued.forEach { syncPrefs.markPendingUpsert(COL_MEMBERS, it) }
            takaNewlyQueued.forEach { syncPrefs.markPendingUpsert(COL_TAKA_JOMA, it) }
            salesNewlyQueued.forEach { syncPrefs.markPendingUpsert(COL_MONTHLY_SALES, it) }

            val nowMs = System.currentTimeMillis()
            val summary = "$txCount ledger, $memberCount members, $takaCount deposits, $salesCount sales"
            syncPrefs.markSeededForUid(uid)
            syncPrefs.setLastRestoredAtMs(nowMs)
            syncPrefs.setLastRestoreSummary(summary)
            if (syncPrefs.hasPendingMutations()) {
                triggerPendingFlushIfNeeded(uid)
            } else {
                syncPrefs.setLastSyncedAtMs(nowMs)
            }
            _syncState.update {
                it.copy(
                    isSyncing = false,
                    isFromCache = false,
                    lastSyncedAtMs = if (syncPrefs.hasPendingMutations()) it.lastSyncedAtMs else nowMs,
                    lastRestoredAtMs = nowMs,
                    lastRestoreSummary = summary,
                    pendingMutationsCount = syncPrefs.getPendingMutationCount(),
                    errorMessage = null,
                    lastErrorCode = null
                )
            }
            _remoteUpdates.tryEmit(Unit)
            Result.success("Cloud data restored ($summary)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, currentPath)
            val classified = classifyFirestoreError(e)
            _syncState.update {
                it.copy(
                    isSyncing = false,
                    errorMessage = classified.userMessage,
                    lastErrorCode = classified.codeLabel
                )
            }
            Result.failure(e)
        }
    }

    private suspend fun seedLocalToCloudIfNeeded(uid: String) {
        if (!syncPrefs.isSeededForUid(uid)) {
            pushMissingLocalRecords(uid, overwriteExisting = false)
            syncPrefs.markSeededForUid(uid)
            markSyncedIfClean()
        } else if (syncPrefs.hasPendingMutations()) {
            flushPendingMutations(uid)
        } else {
            _syncState.update {
                it.copy(
                    pendingMutationsCount = syncPrefs.getPendingMutationCount()
                )
            }
        }
    }

    private fun triggerPendingFlushIfNeeded(uid: String) {
        if (!syncPrefs.hasPendingMutations()) return
        if (auth.currentUser?.uid != uid || !syncPrefs.isAutoSyncEnabled()) return
        val scope = syncScope ?: return
        if (isFlushingPending.get()) return
        scope.launch {
            flushPendingMutations(uid)
        }
    }

    private suspend fun <T> runChunkedParallel(
        items: List<T>,
        chunkSize: Int = 12,
        action: suspend (T) -> Unit
    ) {
        if (items.isEmpty()) return
        items.chunked(chunkSize).forEach { chunk ->
            coroutineScope {
                chunk.map { item -> async { action(item) } }.awaitAll()
            }
        }
    }

    private suspend fun fetchCollectionWithOfflineFallback(
        collection: com.google.firebase.firestore.CollectionReference
    ): com.google.firebase.firestore.QuerySnapshot {
        return try {
            collection.get(Source.SERVER).awaitGmsTask()
        } catch (e: Exception) {
            val classified = classifyFirestoreError(e)
            if (classified.isRetryableOffline) {
                runCatching { collection.get().awaitGmsTask() }.getOrElse {
                    handleFirestoreError(e, OperationType.LIST, collection.path)
                    throw e
                }
            } else {
                handleFirestoreError(e, OperationType.LIST, collection.path)
                throw e
            }
        }
    }

    private suspend fun flushPendingMutations(uid: String) {
        if (auth.currentUser?.uid != uid) return
        if (!isFlushingPending.compareAndSet(false, true)) return
        var lastRetryableError: ClassifiedFirestoreError? = null
        var firstNonRetryableError: ClassifiedFirestoreError? = null
        val errorLock = Any()
        try {
            fun track(path: String, res: Result<Unit>) {
                res.onFailure { err ->
                    val classified = classifyFirestoreError(err, path)
                    synchronized(errorLock) {
                        if (classified.isRetryableOffline) {
                            lastRetryableError = classified
                        } else if (firstNonRetryableError == null) {
                            firstNonRetryableError = classified
                        }
                    }
                }
            }

            // Transactions
            runChunkedParallel(syncPrefs.getPendingDeletes(COL_TRANSACTIONS).toList()) { id ->
                track("users/$uid/$COL_TRANSACTIONS/$id", deleteTransactionInternal(id, publishSyncState = false))
            }
            val pendingTxUpserts = syncPrefs.getPendingUpserts(COL_TRANSACTIONS)
            if (pendingTxUpserts.isNotEmpty()) {
                val localTxById = localTxStore.loadAll().associateBy { sanitizeId(it.id) }
                runChunkedParallel(pendingTxUpserts.toList()) { id ->
                    val tx = localTxById[id]
                    if (tx != null) {
                        track("users/$uid/$COL_TRANSACTIONS/$id", upsertTransactionInternal(tx, publishSyncState = false))
                    } else {
                        syncPrefs.clearPendingUpsert(COL_TRANSACTIONS, id)
                    }
                }
            }

            // Members
            runChunkedParallel(syncPrefs.getPendingDeletes(COL_MEMBERS).toList()) { id ->
                track("users/$uid/$COL_MEMBERS/$id", deleteMemberInternal(id, publishSyncState = false))
            }
            val pendingMemberUpserts = syncPrefs.getPendingUpserts(COL_MEMBERS)
            if (pendingMemberUpserts.isNotEmpty()) {
                val localMembersById = memberStore.loadAll().associateBy { sanitizeId(it.id) }
                runChunkedParallel(pendingMemberUpserts.toList()) { id ->
                    val member = localMembersById[id]
                    if (member != null) {
                        track("users/$uid/$COL_MEMBERS/$id", upsertMemberInternal(member, publishSyncState = false))
                    } else {
                        syncPrefs.clearPendingUpsert(COL_MEMBERS, id)
                    }
                }
            }

            // Taka Joma
            runChunkedParallel(syncPrefs.getPendingDeletes(COL_TAKA_JOMA).toList()) { id ->
                track("users/$uid/$COL_TAKA_JOMA/$id", deleteTakaJomaInternal(id, publishSyncState = false))
            }
            val pendingTakaUpserts = syncPrefs.getPendingUpserts(COL_TAKA_JOMA)
            if (pendingTakaUpserts.isNotEmpty()) {
                val localTakaById = takaJomaStore.loadAll().associateBy { sanitizeId(it.id) }
                runChunkedParallel(pendingTakaUpserts.toList()) { id ->
                    val entry = localTakaById[id]
                    if (entry != null) {
                        track("users/$uid/$COL_TAKA_JOMA/$id", upsertTakaJomaInternal(entry, publishSyncState = false))
                    } else {
                        syncPrefs.clearPendingUpsert(COL_TAKA_JOMA, id)
                    }
                }
            }

            // Monthly Sales
            runChunkedParallel(syncPrefs.getPendingDeletes(COL_MONTHLY_SALES).toList()) { id ->
                track("users/$uid/$COL_MONTHLY_SALES/$id", deleteMonthlySalesInternal(id, publishSyncState = false))
            }
            val pendingSalesUpserts = syncPrefs.getPendingUpserts(COL_MONTHLY_SALES)
            if (pendingSalesUpserts.isNotEmpty()) {
                val localSalesById = monthlySalesStore.loadAll().associateBy { sanitizeId(it.id) }
                runChunkedParallel(pendingSalesUpserts.toList()) { id ->
                    val record = localSalesById[id]
                    if (record != null) {
                        track("users/$uid/$COL_MONTHLY_SALES/$id", upsertMonthlySalesInternal(record, publishSyncState = false))
                    } else {
                        syncPrefs.clearPendingUpsert(COL_MONTHLY_SALES, id)
                    }
                }
            }

            // App Config
            runChunkedParallel(syncPrefs.getPendingUpserts(COL_APP_CONFIG).toList()) { docId ->
                val cfgPath = "users/$uid/$COL_APP_CONFIG/$docId"
                when (docId) {
                    DOC_ONLINE_PAYMENT -> track(cfgPath, syncOnlinePaymentConfigInternal(onlinePaymentStore.load(), publishSyncState = false))
                    DOC_MEMBER_APP_LINK -> track(cfgPath, syncMemberAppLinkInternal(memberAppLinkStore.getDownloadUrl(), publishSyncState = false))
                    DOC_ADMIN_AUTH -> track(
                        cfgPath,
                        syncAdminCredentialsInternal(
                            loginId = credentialStore.getLoginId(),
                            passwordHash = credentialStore.getPasswordHash(),
                            isDefaultPassword = credentialStore.isUsingDefaultPassword(),
                            publishSyncState = false
                        )
                    )
                    DOC_DRIVE_BACKUP -> track(cfgPath, syncDriveBackupConfigInternal(driveBackupStore.loadStatus(), publishSyncState = false))
                    else -> syncPrefs.clearPendingUpsert(COL_APP_CONFIG, docId)
                }
            }

            if (!syncPrefs.hasPendingMutations() && firstNonRetryableError == null && lastRetryableError == null) {
                retryAttemptCount = 0
                markSyncedIfClean()
            } else {
                val surfaced = firstNonRetryableError ?: lastRetryableError
                _syncState.update {
                    it.copy(
                        pendingMutationsCount = syncPrefs.getPendingMutationCount(),
                        errorMessage = surfaced?.userMessage ?: it.errorMessage,
                        lastErrorCode = surfaced?.codeLabel ?: it.lastErrorCode
                    )
                }
                if (lastRetryableError != null) {
                    schedulePendingRetry(uid)
                }
            }
        } finally {
            isFlushingPending.set(false)
        }
    }

    private suspend fun pushMissingLocalRecords(uid: String, overwriteExisting: Boolean) {
        val userDoc = db.collection("users").document(uid)
        val failureLock = Any()
        var firstFailure: Throwable? = null
        var firstFailurePath: String = "users/$uid"
        fun recordResult(path: String, res: Result<Unit>) {
            res.onFailure { err ->
                synchronized(failureLock) {
                    if (firstFailure == null) {
                        firstFailure = err
                        firstFailurePath = path
                    }
                }
            }
        }

        // Apply any queued deletes first in parallel chunks so local removals stay deleted
        coroutineScope {
            launch {
                runChunkedParallel(syncPrefs.getPendingDeletes(COL_TRANSACTIONS).toList()) { id ->
                    recordResult("users/$uid/$COL_TRANSACTIONS/$id", deleteTransactionInternal(id, publishSyncState = false))
                }
            }
            launch {
                runChunkedParallel(syncPrefs.getPendingDeletes(COL_MEMBERS).toList()) { id ->
                    recordResult("users/$uid/$COL_MEMBERS/$id", deleteMemberInternal(id, publishSyncState = false))
                }
            }
            launch {
                runChunkedParallel(syncPrefs.getPendingDeletes(COL_TAKA_JOMA).toList()) { id ->
                    recordResult("users/$uid/$COL_TAKA_JOMA/$id", deleteTakaJomaInternal(id, publishSyncState = false))
                }
            }
            launch {
                runChunkedParallel(syncPrefs.getPendingDeletes(COL_MONTHLY_SALES).toList()) { id ->
                    recordResult("users/$uid/$COL_MONTHLY_SALES/$id", deleteMonthlySalesInternal(id, publishSyncState = false))
                }
            }
        }

        val pendingTxUpserts = syncPrefs.getPendingUpserts(COL_TRANSACTIONS)
        val pendingMemberUpserts = syncPrefs.getPendingUpserts(COL_MEMBERS)
        val pendingTakaUpserts = syncPrefs.getPendingUpserts(COL_TAKA_JOMA)
        val pendingSalesUpserts = syncPrefs.getPendingUpserts(COL_MONTHLY_SALES)
        val pendingConfigUpserts = syncPrefs.getPendingUpserts(COL_APP_CONFIG)

        // Fetch all 5 cloud snapshots concurrently
        val (cloudTxSnap, cloudMemberSnap, cloudTakaSnap, cloudSalesSnap, cloudConfigSnap) = coroutineScope {
            val txDeferred = async { fetchCollectionWithOfflineFallback(userDoc.collection(COL_TRANSACTIONS)) }
            val memberDeferred = async { fetchCollectionWithOfflineFallback(userDoc.collection(COL_MEMBERS)) }
            val takaDeferred = async { fetchCollectionWithOfflineFallback(userDoc.collection(COL_TAKA_JOMA)) }
            val salesDeferred = async { fetchCollectionWithOfflineFallback(userDoc.collection(COL_MONTHLY_SALES)) }
            val configDeferred = async { fetchCollectionWithOfflineFallback(userDoc.collection(COL_APP_CONFIG)) }
            Tuple5(
                txDeferred.await(),
                memberDeferred.await(),
                takaDeferred.await(),
                salesDeferred.await(),
                configDeferred.await()
            )
        }

        // 1. Transactions
        val cloudTxIds = cloudTxSnap.documents.mapTo(HashSet()) { it.id }
        cloudTxIds.forEach { knownDocIds.add("$COL_TRANSACTIONS/$it") }
        syncPrefs.addConfirmedServerIds(uid, COL_TRANSACTIONS, cloudTxIds)
        val txToPush = localTxStore.loadAll().filter { tx ->
            val docId = sanitizeId(tx.id)
            overwriteExisting || !cloudTxIds.contains(docId) || pendingTxUpserts.contains(docId)
        }
        runChunkedParallel(txToPush) { tx ->
            val docId = sanitizeId(tx.id)
            recordResult("users/$uid/$COL_TRANSACTIONS/$docId", upsertTransactionInternal(tx, publishSyncState = false))
        }

        // 2. Members
        val cloudMemberIds = cloudMemberSnap.documents.mapTo(HashSet()) { it.id }
        cloudMemberIds.forEach { knownDocIds.add("$COL_MEMBERS/$it") }
        syncPrefs.addConfirmedServerIds(uid, COL_MEMBERS, cloudMemberIds)
        val membersToPush = memberStore.loadAll().filter { member ->
            val docId = sanitizeId(member.id)
            overwriteExisting || !cloudMemberIds.contains(docId) || pendingMemberUpserts.contains(docId)
        }
        runChunkedParallel(membersToPush) { member ->
            val docId = sanitizeId(member.id)
            recordResult("users/$uid/$COL_MEMBERS/$docId", upsertMemberInternal(member, publishSyncState = false))
        }

        // 3. Taka Joma
        val cloudTakaIds = cloudTakaSnap.documents.mapTo(HashSet()) { it.id }
        cloudTakaIds.forEach { knownDocIds.add("$COL_TAKA_JOMA/$it") }
        syncPrefs.addConfirmedServerIds(uid, COL_TAKA_JOMA, cloudTakaIds)
        val takaToPush = takaJomaStore.loadAll().filter { entry ->
            val docId = sanitizeId(entry.id)
            overwriteExisting || !cloudTakaIds.contains(docId) || pendingTakaUpserts.contains(docId)
        }
        runChunkedParallel(takaToPush) { entry ->
            val docId = sanitizeId(entry.id)
            recordResult("users/$uid/$COL_TAKA_JOMA/$docId", upsertTakaJomaInternal(entry, publishSyncState = false))
        }

        // 4. Monthly Sales
        val cloudSalesIds = cloudSalesSnap.documents.mapTo(HashSet()) { it.id }
        cloudSalesIds.forEach { knownDocIds.add("$COL_MONTHLY_SALES/$it") }
        syncPrefs.addConfirmedServerIds(uid, COL_MONTHLY_SALES, cloudSalesIds)
        val salesToPush = monthlySalesStore.loadAll().filter { record ->
            val docId = sanitizeId(record.id)
            overwriteExisting || !cloudSalesIds.contains(docId) || pendingSalesUpserts.contains(docId)
        }
        runChunkedParallel(salesToPush) { record ->
            val docId = sanitizeId(record.id)
            recordResult("users/$uid/$COL_MONTHLY_SALES/$docId", upsertMonthlySalesInternal(record, publishSyncState = false))
        }

        // 5. App Config
        val cloudConfigIds = cloudConfigSnap.documents.mapTo(HashSet()) { it.id }
        cloudConfigIds.forEach { knownDocIds.add("$COL_APP_CONFIG/$it") }
        syncPrefs.addConfirmedServerIds(uid, COL_APP_CONFIG, cloudConfigIds)
        coroutineScope {
            if (overwriteExisting || !cloudConfigIds.contains(DOC_ONLINE_PAYMENT) || pendingConfigUpserts.contains(DOC_ONLINE_PAYMENT)) {
                launch {
                    recordResult(
                        "users/$uid/$COL_APP_CONFIG/$DOC_ONLINE_PAYMENT",
                        syncOnlinePaymentConfigInternal(onlinePaymentStore.load(), publishSyncState = false)
                    )
                }
            }
            if (overwriteExisting || !cloudConfigIds.contains(DOC_MEMBER_APP_LINK) || pendingConfigUpserts.contains(DOC_MEMBER_APP_LINK)) {
                launch {
                    recordResult(
                        "users/$uid/$COL_APP_CONFIG/$DOC_MEMBER_APP_LINK",
                        syncMemberAppLinkInternal(memberAppLinkStore.getDownloadUrl(), publishSyncState = false)
                    )
                }
            }
            if (overwriteExisting ||
                !cloudConfigIds.contains(DOC_ADMIN_AUTH) ||
                pendingConfigUpserts.contains(DOC_ADMIN_AUTH) ||
                credentialStore.needsCloudCredentialPush()
            ) {
                launch {
                    recordResult(
                        "users/$uid/$COL_APP_CONFIG/$DOC_ADMIN_AUTH",
                        syncAdminCredentialsInternal(
                            loginId = credentialStore.getLoginId(),
                            passwordHash = credentialStore.getPasswordHash(),
                            isDefaultPassword = credentialStore.isUsingDefaultPassword(),
                            publishSyncState = false
                        )
                    )
                }
            }
            val driveStatus = driveBackupStore.loadStatus()
            if ((driveStatus.oauthConnected && (overwriteExisting || !cloudConfigIds.contains(DOC_DRIVE_BACKUP))) ||
                pendingConfigUpserts.contains(DOC_DRIVE_BACKUP)
            ) {
                launch {
                    recordResult(
                        "users/$uid/$COL_APP_CONFIG/$DOC_DRIVE_BACKUP",
                        syncDriveBackupConfigInternal(driveStatus, publishSyncState = false)
                    )
                }
            }
        }

        firstFailure?.let { throw BatchSyncException(firstFailurePath, it) }
    }

    private fun markInitialObserverComplete() {
        var current = initialObserversPending.get()
        while (current > 0) {
            if (initialObserversPending.compareAndSet(current, current - 1)) {
                break
            }
            current = initialObserversPending.get()
        }
    }

    private suspend fun observeTransactions(uid: String) {
        val path = "users/$uid/$COL_TRANSACTIONS"
        var initialEmissionReported = false
        db.collection("users").document(uid).collection(COL_TRANSACTIONS)
            .snapshots()
            .catch { error ->
                if (!initialEmissionReported) {
                    initialEmissionReported = true
                    markInitialObserverComplete()
                }
                handleStreamError(error, uid, path)
            }
            .collect { snapshot ->
                if (snapshot.metadata.isFromCache && snapshot.isEmpty && !syncPrefs.isSeededForUid(uid)) {
                    return@collect
                }
                val isFromCache = snapshot.metadata.isFromCache
                val confirmedIds = syncPrefs.getConfirmedServerIds(uid, COL_TRANSACTIONS)
                val remoteIds = LinkedHashSet<String>(snapshot.documents.size)
                val newlyQueuedIds = LinkedHashSet<String>()
                var dataChanged = false
                synchronized(localWriteLock) {
                    localTxStore.updateAtomic { existingLocal ->
                        val pendingDeletes = syncPrefs.getPendingDeletes(COL_TRANSACTIONS)
                        val pendingUpserts = syncPrefs.getPendingUpserts(COL_TRANSACTIONS)
                        remoteIds.clear()
                        newlyQueuedIds.clear()
                        val remote = snapshot.documents.mapNotNull { doc ->
                            knownDocIds.add("$COL_TRANSACTIONS/${doc.id}")
                            remoteIds.add(doc.id)
                            if (doc.id in pendingDeletes) null else doc.toHisabTransactionOrNull()
                        }
                        val merged = mergeRemoteAndLocal(
                            remote = remote,
                            local = existingLocal,
                            idSelector = { sanitizeId(it.id) },
                            pendingUpserts = pendingUpserts,
                            pendingDeletes = pendingDeletes,
                            confirmedServerIds = confirmedIds,
                            isFromCache = isFromCache,
                            onDiscoveredUnsyncedLocalId = { newlyQueuedIds.add(it) }
                        )
                        dataChanged = merged != existingLocal
                        merged
                    }
                }
                if (!initialEmissionReported) {
                    initialEmissionReported = true
                    markInitialObserverComplete()
                }
                newlyQueuedIds.forEach { syncPrefs.markPendingUpsert(COL_TRANSACTIONS, it) }
                if (!isFromCache) {
                    syncPrefs.replaceConfirmedServerIds(uid, COL_TRANSACTIONS, remoteIds)
                    triggerPendingFlushIfNeeded(uid)
                    markSyncedIfClean()
                } else {
                    markCacheSnapshotReceived()
                }
                if (dataChanged) {
                    _remoteUpdates.tryEmit(Unit)
                }
            }
    }

    private suspend fun observeMembers(uid: String) {
        val path = "users/$uid/$COL_MEMBERS"
        var initialEmissionReported = false
        db.collection("users").document(uid).collection(COL_MEMBERS)
            .snapshots()
            .catch { error ->
                if (!initialEmissionReported) {
                    initialEmissionReported = true
                    markInitialObserverComplete()
                }
                handleStreamError(error, uid, path)
            }
            .collect { snapshot ->
                if (snapshot.metadata.isFromCache && snapshot.isEmpty && !syncPrefs.isSeededForUid(uid)) {
                    return@collect
                }
                val isFromCache = snapshot.metadata.isFromCache
                val confirmedIds = syncPrefs.getConfirmedServerIds(uid, COL_MEMBERS)
                val remoteIds = LinkedHashSet<String>(snapshot.documents.size)
                val newlyQueuedIds = LinkedHashSet<String>()
                var dataChanged = false
                synchronized(localWriteLock) {
                    memberStore.updateAtomic { existingLocal ->
                        val pendingDeletes = syncPrefs.getPendingDeletes(COL_MEMBERS)
                        val pendingUpserts = syncPrefs.getPendingUpserts(COL_MEMBERS)
                        val existingPhotos = existingLocal.associate { it.id to it.profilePhotoPath }
                        remoteIds.clear()
                        newlyQueuedIds.clear()
                        val remote = snapshot.documents.mapNotNull { doc ->
                            knownDocIds.add("$COL_MEMBERS/${doc.id}")
                            remoteIds.add(doc.id)
                            if (doc.id in pendingDeletes) null else doc.toMemberOrNull(existingPhotos[doc.id].orEmpty())
                        }
                        val merged = mergeRemoteAndLocal(
                            remote = remote,
                            local = existingLocal,
                            idSelector = { sanitizeId(it.id) },
                            pendingUpserts = pendingUpserts,
                            pendingDeletes = pendingDeletes,
                            confirmedServerIds = confirmedIds,
                            isFromCache = isFromCache,
                            onDiscoveredUnsyncedLocalId = { newlyQueuedIds.add(it) }
                        ).sortedBy { it.createdAtMs }
                        dataChanged = merged != existingLocal
                        merged
                    }
                }
                if (!initialEmissionReported) {
                    initialEmissionReported = true
                    markInitialObserverComplete()
                }
                newlyQueuedIds.forEach { syncPrefs.markPendingUpsert(COL_MEMBERS, it) }
                if (!isFromCache) {
                    syncPrefs.replaceConfirmedServerIds(uid, COL_MEMBERS, remoteIds)
                    triggerPendingFlushIfNeeded(uid)
                    markSyncedIfClean()
                } else {
                    markCacheSnapshotReceived()
                }
                if (dataChanged) {
                    _remoteUpdates.tryEmit(Unit)
                }
            }
    }

    private suspend fun observeTakaJoma(uid: String) {
        val path = "users/$uid/$COL_TAKA_JOMA"
        var initialEmissionReported = false
        db.collection("users").document(uid).collection(COL_TAKA_JOMA)
            .snapshots()
            .catch { error ->
                if (!initialEmissionReported) {
                    initialEmissionReported = true
                    markInitialObserverComplete()
                }
                handleStreamError(error, uid, path)
            }
            .collect { snapshot ->
                if (snapshot.metadata.isFromCache && snapshot.isEmpty && !syncPrefs.isSeededForUid(uid)) {
                    return@collect
                }
                val isFromCache = snapshot.metadata.isFromCache
                val confirmedIds = syncPrefs.getConfirmedServerIds(uid, COL_TAKA_JOMA)
                val remoteIds = LinkedHashSet<String>(snapshot.documents.size)
                val newlyQueuedIds = LinkedHashSet<String>()
                var dataChanged = false
                synchronized(localWriteLock) {
                    takaJomaStore.updateAtomic { existingLocal ->
                        val pendingDeletes = syncPrefs.getPendingDeletes(COL_TAKA_JOMA)
                        val pendingUpserts = syncPrefs.getPendingUpserts(COL_TAKA_JOMA)
                        val existingPhotos = existingLocal.associate { it.id to it.photoPath }
                        remoteIds.clear()
                        newlyQueuedIds.clear()
                        val remote = snapshot.documents.mapNotNull { doc ->
                            knownDocIds.add("$COL_TAKA_JOMA/${doc.id}")
                            remoteIds.add(doc.id)
                            if (doc.id in pendingDeletes) null else doc.toMemberTakaJomaOrNull(existingPhotos[doc.id].orEmpty())
                        }
                        val merged = mergeRemoteAndLocal(
                            remote = remote,
                            local = existingLocal,
                            idSelector = { sanitizeId(it.id) },
                            pendingUpserts = pendingUpserts,
                            pendingDeletes = pendingDeletes,
                            confirmedServerIds = confirmedIds,
                            isFromCache = isFromCache,
                            onDiscoveredUnsyncedLocalId = { newlyQueuedIds.add(it) }
                        )
                        dataChanged = merged != existingLocal
                        merged
                    }
                }
                if (!initialEmissionReported) {
                    initialEmissionReported = true
                    markInitialObserverComplete()
                }
                newlyQueuedIds.forEach { syncPrefs.markPendingUpsert(COL_TAKA_JOMA, it) }
                if (!isFromCache) {
                    syncPrefs.replaceConfirmedServerIds(uid, COL_TAKA_JOMA, remoteIds)
                    triggerPendingFlushIfNeeded(uid)
                    markSyncedIfClean()
                } else {
                    markCacheSnapshotReceived()
                }
                if (dataChanged) {
                    _remoteUpdates.tryEmit(Unit)
                }
            }
    }

    private suspend fun observeMonthlySales(uid: String) {
        val path = "users/$uid/$COL_MONTHLY_SALES"
        var initialEmissionReported = false
        db.collection("users").document(uid).collection(COL_MONTHLY_SALES)
            .snapshots()
            .catch { error ->
                if (!initialEmissionReported) {
                    initialEmissionReported = true
                    markInitialObserverComplete()
                }
                handleStreamError(error, uid, path)
            }
            .collect { snapshot ->
                if (snapshot.metadata.isFromCache && snapshot.isEmpty && !syncPrefs.isSeededForUid(uid)) {
                    return@collect
                }
                val isFromCache = snapshot.metadata.isFromCache
                val confirmedIds = syncPrefs.getConfirmedServerIds(uid, COL_MONTHLY_SALES)
                val remoteIds = LinkedHashSet<String>(snapshot.documents.size)
                val newlyQueuedIds = LinkedHashSet<String>()
                var dataChanged = false
                synchronized(localWriteLock) {
                    monthlySalesStore.updateAtomic { existingLocal ->
                        val pendingDeletes = syncPrefs.getPendingDeletes(COL_MONTHLY_SALES)
                        val pendingUpserts = syncPrefs.getPendingUpserts(COL_MONTHLY_SALES)
                        remoteIds.clear()
                        newlyQueuedIds.clear()
                        val remote = snapshot.documents.mapNotNull { doc ->
                            knownDocIds.add("$COL_MONTHLY_SALES/${doc.id}")
                            remoteIds.add(doc.id)
                            if (doc.id in pendingDeletes) null else doc.toMonthlySalesOrNull()
                        }
                        val merged = mergeRemoteAndLocal(
                            remote = remote,
                            local = existingLocal,
                            idSelector = { sanitizeId(it.id) },
                            pendingUpserts = pendingUpserts,
                            pendingDeletes = pendingDeletes,
                            confirmedServerIds = confirmedIds,
                            isFromCache = isFromCache,
                            onDiscoveredUnsyncedLocalId = { newlyQueuedIds.add(it) }
                        )
                        dataChanged = merged != existingLocal
                        merged
                    }
                }
                if (!initialEmissionReported) {
                    initialEmissionReported = true
                    markInitialObserverComplete()
                }
                newlyQueuedIds.forEach { syncPrefs.markPendingUpsert(COL_MONTHLY_SALES, it) }
                if (!isFromCache) {
                    syncPrefs.replaceConfirmedServerIds(uid, COL_MONTHLY_SALES, remoteIds)
                    triggerPendingFlushIfNeeded(uid)
                    markSyncedIfClean()
                } else {
                    markCacheSnapshotReceived()
                }
                if (dataChanged) {
                    _remoteUpdates.tryEmit(Unit)
                }
            }
    }

    private suspend fun observeAppConfig(uid: String) {
        val path = "users/$uid/$COL_APP_CONFIG"
        db.collection("users").document(uid).collection(COL_APP_CONFIG)
            .snapshots()
            .catch { error ->
                handleStreamError(error, uid, path)
            }
            .collect { snapshot ->
                if (snapshot.metadata.isFromCache && snapshot.isEmpty) {
                    return@collect
                }
                val isFromCache = snapshot.metadata.isFromCache
                val pendingConfigUpserts = syncPrefs.getPendingUpserts(COL_APP_CONFIG)
                var changed = false
                synchronized(localWriteLock) {
                    snapshot.documents.forEach { doc ->
                        knownDocIds.add("$COL_APP_CONFIG/${doc.id}")
                        if (doc.id in pendingConfigUpserts) return@forEach
                        if (applyConfigDocument(doc)) {
                            changed = true
                        }
                    }
                }
                if (!isFromCache) {
                    triggerPendingFlushIfNeeded(uid)
                    if (changed) {
                        markSyncedIfClean()
                    }
                } else {
                    markCacheSnapshotReceived()
                }
                if (changed) {
                    _remoteUpdates.tryEmit(Unit)
                }
            }
    }

    private fun applyConfigDocument(doc: DocumentSnapshot): Boolean {
        val data = doc.data ?: return false
        return when (doc.id) {
            DOC_ONLINE_PAYMENT -> {
                val enabled = data["onlinePaymentEnabled"] as? Boolean ?: true
                val accountsJson = data["accountsJson"] as? String ?: "[]"
                val accounts = parseAccountsJson(accountsJson)
                onlinePaymentStore.save(
                    OnlinePaymentConfig(
                        isOnlinePaymentEnabled = enabled,
                        accounts = accounts
                    )
                )
                true
            }

            DOC_MEMBER_APP_LINK -> {
                val url = (data["downloadUrl"] as? String)?.trim().orEmpty()
                if (url.isEmpty() || MemberAppLinkStore.isValidHttpUrl(url)) {
                    memberAppLinkStore.saveDownloadUrl(url)
                    true
                } else {
                    false
                }
            }

            DOC_ADMIN_AUTH -> {
                if (credentialStore.needsCloudCredentialPush()) {
                    syncPrefs.markPendingUpsert(COL_APP_CONFIG, DOC_ADMIN_AUTH)
                    return false
                }
                val loginId = (data["loginId"] as? String)?.trim().orEmpty()
                val passwordHash = (data["passwordHash"] as? String)?.trim().orEmpty()
                val isDefault = data["defaultPassword"] as? Boolean ?: true
                if (loginId.isNotBlank() && passwordHash.isNotBlank()) {
                    credentialStore.applySyncedCredentials(
                        loginId = loginId,
                        passwordHash = passwordHash,
                        isDefaultPassword = isDefault
                    )
                    true
                } else {
                    false
                }
            }

            DOC_DRIVE_BACKUP -> {
                val driveConnected = data["driveConnected"] as? Boolean ?: false
                val driveEmail = (data["driveEmail"] as? String)?.trim().orEmpty()
                val driveFileId = (data["driveFileId"] as? String)?.trim().orEmpty()
                val driveAutoBackup = data["driveAutoBackupEnabled"] as? Boolean ?: true
                val lastBackupAtMs = (data["lastBackupAtMs"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                val lastBackupSummary = (data["lastBackupSummary"] as? String)?.trim().orEmpty()
                driveBackupStore.applySyncedDriveConfig(
                    isConnected = driveConnected,
                    connectedEmail = driveEmail,
                    driveFileId = driveFileId,
                    autoBackupEnabled = driveAutoBackup,
                    lastBackupAtMs = lastBackupAtMs,
                    lastBackupSummary = lastBackupSummary
                )
                true
            }

            else -> false
        }
    }

    private fun handleStreamError(error: Throwable, uid: String, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) {
            throw error
        }
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
            val classified = classifyFirestoreError(exceptionToLog)
            _syncState.update {
                it.copy(
                    isSyncing = false,
                    errorMessage = classified.userMessage,
                    lastErrorCode = classified.codeLabel
                )
            }
        }
    }

    private fun markCacheSnapshotReceived() {
        val pendingCount = syncPrefs.getPendingMutationCount()
        val stillWaitingInitial = initialObserversPending.get() > 0
        _syncState.update {
            it.copy(
                isSyncing = stillWaitingInitial,
                isFromCache = true,
                pendingMutationsCount = pendingCount
            )
        }
    }

    private fun markSyncedIfClean() {
        val pendingCount = syncPrefs.getPendingMutationCount()
        val stillWaitingInitial = initialObserversPending.get() > 0
        if (pendingCount > 0) {
            _syncState.update {
                it.copy(
                    isSyncing = stillWaitingInitial,
                    isFromCache = false,
                    pendingMutationsCount = pendingCount
                )
            }
        } else {
            markSyncedNow()
        }
    }

    private fun markSyncedNow() {
        val now = System.currentTimeMillis()
        val pendingCount = syncPrefs.getPendingMutationCount()
        val stillWaitingInitial = initialObserversPending.get() > 0
        syncPrefs.setLastSyncedAtMs(now)
        _syncState.update {
            it.copy(
                isSyncing = stillWaitingInitial,
                lastSyncedAtMs = now,
                pendingMutationsCount = pendingCount,
                isFromCache = false,
                errorMessage = null,
                lastErrorCode = null
            )
        }
    }

    suspend fun upsertTransaction(tx: HisabTransaction): Result<Unit> =
        upsertTransactionInternal(tx, publishSyncState = true)

    private suspend fun upsertTransactionInternal(
        tx: HisabTransaction,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val docId = sanitizeId(tx.id)
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("Google Sign-In is not active."))
        }
        val boundedAmount = tx.amount
        if (boundedAmount.isNaN() || boundedAmount <= 0.0 || boundedAmount > MAX_AMOUNT) {
            return@withContext Result.failure(IllegalArgumentException("Invalid transaction amount."))
        }
        val cleanCategory = tx.category.trim().ifBlank { "Other" }.take(60)
        val cleanNote = tx.note.trim().take(200)
        val cleanDate = if (ISO_DATE_REGEX.matches(tx.date.trim())) {
            tx.date.trim()
        } else {
            BanglaFormatters.todayIso()
        }
        val cleanScope = sanitizeId(tx.userId.ifBlank { LocalTransactionStore.LOCAL_USER_ID })
        val wireType = TxType.fromRaw(tx.type).wireValue
        val wireAccount = AccountType.fromRaw(tx.account).wireValue

        val updateMap = mapOf(
            "ownerScope" to cleanScope,
            "type" to wireType,
            "amount" to boundedAmount,
            "category" to cleanCategory,
            "note" to cleanNote,
            "date" to cleanDate,
            "account" to wireAccount,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createMap = updateMap + mapOf(
            "userId" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return@withContext upsertDoc(COL_TRANSACTIONS, docId, createMap, updateMap, publishSyncState)
    }

    suspend fun deleteTransaction(transactionId: String): Result<Unit> =
        deleteTransactionInternal(transactionId, publishSyncState = true)

    private suspend fun deleteTransactionInternal(
        transactionId: String,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val docId = sanitizeId(transactionId)
        deleteDoc(COL_TRANSACTIONS, docId, publishSyncState)
    }

    suspend fun upsertMember(member: Member): Result<Unit> =
        upsertMemberInternal(member, publishSyncState = true)

    private suspend fun upsertMemberInternal(
        member: Member,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val docId = sanitizeId(member.id)
        val uid = auth.currentUser?.uid
            ?: return@withContext Result.failure(IllegalStateException("Google Sign-In is not active."))
        val cleanName = member.name.trim().take(100)
        if (cleanName.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Member name is required."))
        }
        val cleanHash = member.passwordHash.trim().takeIf {
            it.isEmpty() || PBKDF2_REGEX.matches(it)
        }.orEmpty()
        val boundedSales = member.salesAmount.takeIf { !it.isNaN() }?.coerceIn(0.0, MAX_AMOUNT) ?: 0.0

        val updateMap = mapOf(
            "name" to cleanName,
            "designation" to member.designation.trim().take(100),
            "phone" to member.phone.trim().take(40),
            "depot" to member.depot.trim().take(100),
            "code" to member.code.trim().take(50),
            "area" to member.area.trim().take(100),
            "active" to member.isActive,
            "clientCreatedAtMs" to member.createdAtMs.coerceAtLeast(0L),
            "passwordHash" to cleanHash,
            "defaultPassword" to member.isDefaultPassword,
            "email" to member.email.trim().take(120),
            "address" to member.address.trim().take(250),
            "joiningDate" to member.joiningDate.trim().take(40),
            "salesAmount" to boundedSales,
            "memberCategory" to member.resolvedCategory,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createMap = updateMap + mapOf(
            "userId" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return@withContext upsertDoc(COL_MEMBERS, docId, createMap, updateMap, publishSyncState)
    }

    suspend fun deleteMember(memberId: String): Result<Unit> =
        deleteMemberInternal(memberId, publishSyncState = true)

    private suspend fun deleteMemberInternal(
        memberId: String,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        deleteDoc(COL_MEMBERS, sanitizeId(memberId), publishSyncState)
    }

    suspend fun upsertTakaJoma(entry: MemberTakaJoma): Result<Unit> =
        upsertTakaJomaInternal(entry, publishSyncState = true)

    private suspend fun upsertTakaJomaInternal(
        entry: MemberTakaJoma,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val docId = sanitizeId(entry.id)
        val uid = auth.currentUser?.uid
            ?: return@withContext Result.failure(IllegalStateException("Google Sign-In is not active."))
        val cleanName = entry.name.trim().take(100)
        val cleanMemberId = entry.memberId.trim().ifBlank { "admin_manual" }.take(128)
        if (cleanName.isEmpty() || entry.amount.isNaN() || entry.amount <= 0.0 || entry.amount > MAX_AMOUNT) {
            return@withContext Result.failure(IllegalArgumentException("Invalid deposit entry."))
        }
        val cleanRole = if (entry.submittedByRole.equals("ADMIN", ignoreCase = true)) "ADMIN" else "MEMBER"
        val cleanDate = entry.date.trim().ifBlank { BanglaFormatters.todayIso() }.take(40)

        val updateMap = mapOf(
            "memberId" to cleanMemberId,
            "name" to cleanName,
            "code" to entry.code.trim().take(50),
            "depot" to entry.depot.trim().take(100),
            "designation" to entry.designation.trim().take(100),
            "area" to entry.area.trim().take(100),
            "bankName" to entry.bankName.trim().take(120),
            "amount" to entry.amount,
            "date" to cleanDate,
            "note" to entry.note.trim().take(300),
            "slipHash" to entry.slipHash.trim().take(128),
            "submittedByRole" to cleanRole,
            "clientCreatedAtMs" to entry.createdAtMs.coerceAtLeast(0L),
            "approvalStatus" to entry.resolvedStatus.wireValue,
            "reviewedAtMs" to entry.reviewedAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createMap = updateMap + mapOf(
            "userId" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return@withContext upsertDoc(COL_TAKA_JOMA, docId, createMap, updateMap, publishSyncState)
    }

    suspend fun deleteTakaJoma(submissionId: String): Result<Unit> =
        deleteTakaJomaInternal(submissionId, publishSyncState = true)

    private suspend fun deleteTakaJomaInternal(
        submissionId: String,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        deleteDoc(COL_TAKA_JOMA, sanitizeId(submissionId), publishSyncState)
    }

    suspend fun upsertMonthlySales(record: MonthlySalesRecord): Result<Unit> =
        upsertMonthlySalesInternal(record, publishSyncState = true)

    private suspend fun upsertMonthlySalesInternal(
        record: MonthlySalesRecord,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val docId = sanitizeId(record.id)
        val uid = auth.currentUser?.uid
            ?: return@withContext Result.failure(IllegalStateException("Google Sign-In is not active."))
        val cleanMonth = record.yearMonth.trim()
        val cleanCode = record.code.trim().take(50)
        val cleanName = record.name.trim().ifBlank { cleanCode }.take(120)
        if (!YEAR_MONTH_REGEX.matches(cleanMonth) || cleanName.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid sales month or member name."))
        }
        val cleanTp = record.tpSales.takeIf { !it.isNaN() }?.coerceIn(0.0, MAX_AMOUNT) ?: 0.0
        val cleanVat = record.tpPlusVat.takeIf { !it.isNaN() }?.coerceIn(0.0, MAX_AMOUNT) ?: 0.0

        val updateMap = mapOf(
            "yearMonth" to cleanMonth,
            "code" to cleanCode,
            "name" to cleanName,
            "tpSales" to cleanTp,
            "tpPlusVat" to cleanVat,
            "clientCreatedAtMs" to record.createdAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createMap = updateMap + mapOf(
            "userId" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return@withContext upsertDoc(COL_MONTHLY_SALES, docId, createMap, updateMap, publishSyncState)
    }

    suspend fun deleteMonthlySales(recordId: String): Result<Unit> =
        deleteMonthlySalesInternal(recordId, publishSyncState = true)

    private suspend fun deleteMonthlySalesInternal(
        recordId: String,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        deleteDoc(COL_MONTHLY_SALES, sanitizeId(recordId), publishSyncState)
    }

    suspend fun syncOnlinePaymentConfig(config: OnlinePaymentConfig): Result<Unit> =
        syncOnlinePaymentConfigInternal(config, publishSyncState = true)

    private suspend fun syncOnlinePaymentConfigInternal(
        config: OnlinePaymentConfig,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = auth.currentUser?.uid
            ?: return@withContext Result.failure(IllegalStateException("Google Sign-In is not active."))
        val accountsJson = serializeAccountsJson(config.accounts)
        if (accountsJson.length > 10000) {
            return@withContext Result.failure(
                IllegalArgumentException("Online payment configuration exceeds cloud size limit.")
            )
        }
        val updateMap = mapOf(
            "onlinePaymentEnabled" to config.isOnlinePaymentEnabled,
            "accountsJson" to accountsJson,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createMap = updateMap + mapOf(
            "userId" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return@withContext upsertDoc(COL_APP_CONFIG, DOC_ONLINE_PAYMENT, createMap, updateMap, publishSyncState)
    }

    suspend fun syncMemberAppLink(downloadUrl: String): Result<Unit> =
        syncMemberAppLinkInternal(downloadUrl, publishSyncState = true)

    private suspend fun syncMemberAppLinkInternal(
        downloadUrl: String,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = auth.currentUser?.uid
            ?: return@withContext Result.failure(IllegalStateException("Google Sign-In is not active."))
        val cleaned = MemberAppLinkStore.normalizeHttpScheme(downloadUrl).take(500)
        if (cleaned.isNotEmpty() && !MemberAppLinkStore.isValidHttpUrl(cleaned)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid link URL."))
        }
        val updateMap = mapOf(
            "downloadUrl" to cleaned,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createMap = updateMap + mapOf(
            "userId" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return@withContext upsertDoc(COL_APP_CONFIG, DOC_MEMBER_APP_LINK, createMap, updateMap, publishSyncState)
    }

    suspend fun syncAdminCredentials(
        loginId: String,
        passwordHash: String,
        isDefaultPassword: Boolean
    ): Result<Unit> = syncAdminCredentialsInternal(
        loginId = loginId,
        passwordHash = passwordHash,
        isDefaultPassword = isDefaultPassword,
        publishSyncState = true
    )

    private suspend fun syncAdminCredentialsInternal(
        loginId: String,
        passwordHash: String,
        isDefaultPassword: Boolean,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = auth.currentUser?.uid
            ?: return@withContext Result.failure(IllegalStateException("Google Sign-In is not active."))
        val cleanId = loginId.trim()
        val cleanHash = passwordHash.trim()
        if (!LOGIN_ID_REGEX.matches(cleanId) || !PBKDF2_REGEX.matches(cleanHash)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid credential sync format."))
        }
        val updateMap = mapOf(
            "loginId" to cleanId,
            "passwordHash" to cleanHash,
            "defaultPassword" to isDefaultPassword,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createMap = updateMap + mapOf(
            "userId" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return@withContext upsertDoc(COL_APP_CONFIG, DOC_ADMIN_AUTH, createMap, updateMap, publishSyncState)
            .onSuccess {
                credentialStore.clearNeedsCloudCredentialPush()
            }
    }

    suspend fun syncDriveBackupConfig(status: GoogleDriveBackupStatus): Result<Unit> =
        syncDriveBackupConfigInternal(status, publishSyncState = true)

    private suspend fun syncDriveBackupConfigInternal(
        status: GoogleDriveBackupStatus,
        publishSyncState: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = auth.currentUser?.uid
            ?: return@withContext Result.failure(IllegalStateException("Google Sign-In is not active."))
        val cleanEmail = status.connectedEmail.trim().take(120)
        val cleanFileId = status.driveFileId.trim().take(200)
        val cleanSummary = status.lastBackupSummary.trim().take(250)
        val cleanBackupMs = status.lastBackupAtMs.coerceAtLeast(0L)
        val updateMap = mapOf(
            "driveConnected" to status.oauthConnected,
            "driveEmail" to cleanEmail,
            "driveFileId" to cleanFileId,
            "driveAutoBackupEnabled" to status.autoBackupEnabled,
            "lastBackupAtMs" to cleanBackupMs,
            "lastBackupSummary" to cleanSummary,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createMap = updateMap + mapOf(
            "userId" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return@withContext upsertDoc(COL_APP_CONFIG, DOC_DRIVE_BACKUP, createMap, updateMap, publishSyncState)
    }

    private fun shouldRepairLegacyServerDoc(
        snap: DocumentSnapshot,
        uid: String,
        collectionName: String,
        expectedCreateKeys: Set<String>
    ): Boolean {
        val data = snap.data ?: return false
        val docUserId = (data["userId"] as? String)?.trim().orEmpty()
        val hasCreatedAt = runCatching { snap.getTimestamp("createdAt") != null }.getOrDefault(false)
        if (docUserId != uid || !hasCreatedAt) return true
        if (collectionName == COL_APP_CONFIG && data.keys != expectedCreateKeys) return true
        return false
    }

    private suspend fun upsertDoc(
        collectionName: String,
        docId: String,
        createData: Map<String, Any>,
        updateData: Map<String, Any>,
        publishSyncState: Boolean = true
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/$collectionName/$docId"
        var isUpdate = false
        syncPrefs.markPendingUpsert(collectionName, docId)
        if (publishSyncState) {
            refreshPendingState()
        }
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection(collectionName).document(docId)
            docPath = docRef.path
            val key = "$collectionName/$docId"
            val confirmedRemoteIds = syncPrefs.getConfirmedServerIds(uid, collectionName)
            val alreadyExists = if (knownDocIds.contains(key) || docId in confirmedRemoteIds) {
                true
            } else {
                val existsRemoteOrCached = try {
                    docRef.get(Source.SERVER).awaitGmsTask().exists()
                } catch (_: Exception) {
                    runCatching { docRef.get(Source.CACHE).awaitGmsTask().exists() }.getOrDefault(false)
                }
                if (existsRemoteOrCached) knownDocIds.add(key)
                existsRemoteOrCached
            }
            if (alreadyExists) {
                isUpdate = true
                try {
                    docRef.update(updateData).awaitGmsTask()
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                        isUpdate = false
                        docRef.set(createData).awaitGmsTask()
                    } else if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        runCatching { auth.currentUser?.getIdToken(true)?.awaitGmsTask() }
                        val serverSnap = runCatching { docRef.get(Source.SERVER).awaitGmsTask() }.getOrNull()
                        if (serverSnap != null && !serverSnap.exists()) {
                            isUpdate = false
                            docRef.set(createData).awaitGmsTask()
                        } else {
                            try {
                                docRef.update(updateData).awaitGmsTask()
                            } catch (retryErr: FirebaseFirestoreException) {
                                if (retryErr.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                                    isUpdate = false
                                    docRef.set(createData).awaitGmsTask()
                                } else if (retryErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                                    serverSnap != null &&
                                    shouldRepairLegacyServerDoc(serverSnap, uid, collectionName, createData.keys)
                                ) {
                                    Log.w("CloudAutoSync", "Repairing legacy Firestore doc schema at $docPath")
                                    docRef.delete().awaitGmsTask()
                                    isUpdate = false
                                    docRef.set(createData).awaitGmsTask()
                                } else {
                                    throw retryErr
                                }
                            }
                        }
                    } else {
                        throw e
                    }
                }
            } else {
                try {
                    docRef.set(createData).awaitGmsTask()
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        runCatching { auth.currentUser?.getIdToken(true)?.awaitGmsTask() }
                        val serverSnap = runCatching { docRef.get(Source.SERVER).awaitGmsTask() }.getOrNull()
                        if (serverSnap != null && serverSnap.exists()) {
                            if (shouldRepairLegacyServerDoc(serverSnap, uid, collectionName, createData.keys)) {
                                Log.w("CloudAutoSync", "Repairing existing legacy Firestore doc at $docPath")
                                docRef.delete().awaitGmsTask()
                                docRef.set(createData).awaitGmsTask()
                            } else {
                                isUpdate = true
                                docRef.update(updateData).awaitGmsTask()
                            }
                        } else {
                            docRef.set(createData).awaitGmsTask()
                        }
                    } else {
                        throw e
                    }
                }
            }
            knownDocIds.add(key)
            syncPrefs.addConfirmedServerIds(uid, collectionName, listOf(docId))
            syncPrefs.clearPendingUpsert(collectionName, docId)
            retryAttemptCount = 0
            if (publishSyncState) {
                markSyncedIfClean()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (isUpdate) OperationType.UPDATE else OperationType.CREATE,
                docPath
            )
            val classified = classifyFirestoreError(e, docPath)
            if (publishSyncState) {
                _syncState.update {
                    it.copy(
                        pendingMutationsCount = syncPrefs.getPendingMutationCount(),
                        errorMessage = classified.userMessage,
                        lastErrorCode = classified.codeLabel
                    )
                }
            }
            auth.currentUser?.uid?.takeIf { classified.isRetryableOffline }?.let { active ->
                schedulePendingRetry(active)
            }
            Result.failure(e)
        }
    }

    private suspend fun deleteDoc(
        collectionName: String,
        docId: String,
        publishSyncState: Boolean = true
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/$collectionName/$docId"
        syncPrefs.markPendingDelete(collectionName, docId)
        if (publishSyncState) {
            refreshPendingState()
        }
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection(collectionName).document(docId)
            docPath = docRef.path
            docRef.delete().awaitGmsTask()
            knownDocIds.remove("$collectionName/$docId")
            syncPrefs.removeConfirmedServerId(uid, collectionName, docId)
            syncPrefs.clearPendingDelete(collectionName, docId)
            retryAttemptCount = 0
            if (publishSyncState) {
                markSyncedIfClean()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            val classified = classifyFirestoreError(e, docPath)
            if (publishSyncState) {
                _syncState.update {
                    it.copy(
                        pendingMutationsCount = syncPrefs.getPendingMutationCount(),
                        errorMessage = classified.userMessage,
                        lastErrorCode = classified.codeLabel
                    )
                }
            }
            auth.currentUser?.uid?.takeIf { classified.isRetryableOffline }?.let { active ->
                schedulePendingRetry(active)
            }
            Result.failure(e)
        }
    }

    private fun DocumentSnapshot.toHisabTransactionOrNull(): HisabTransaction? {
        val data = data ?: return null
        val amount = (data["amount"] as? Number)?.toDouble() ?: return null
        if (amount <= 0.0) return null
        val ownerScope = (data["ownerScope"] as? String)?.trim().orEmpty()
            .ifBlank { LocalTransactionStore.LOCAL_USER_ID }
        val estBehavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        val createdTs = getTimestamp("createdAt", estBehavior)
        val updatedTs = getTimestamp("updatedAt", estBehavior)
        return HisabTransaction(
            id = id,
            userId = ownerScope,
            type = TxType.fromRaw(data["type"] as? String).wireValue,
            amount = amount,
            category = (data["category"] as? String).orEmpty(),
            note = (data["note"] as? String).orEmpty(),
            date = (data["date"] as? String).orEmpty(),
            account = AccountType.fromRaw(data["account"] as? String).wireValue,
            createdAt = createdTs,
            updatedAt = updatedTs
        )
    }

    private fun DocumentSnapshot.toMemberOrNull(localPhotoPath: String): Member? {
        val data = data ?: return null
        val name = (data["name"] as? String)?.trim().orEmpty()
        if (name.isEmpty()) return null
        val estBehavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        val fallbackMs = getTimestamp("createdAt", estBehavior)?.toDate()?.time ?: System.currentTimeMillis()
        return Member(
            id = id,
            name = name,
            designation = (data["designation"] as? String).orEmpty(),
            phone = (data["phone"] as? String).orEmpty(),
            depot = (data["depot"] as? String).orEmpty(),
            code = (data["code"] as? String).orEmpty(),
            area = (data["area"] as? String).orEmpty(),
            isActive = data["active"] as? Boolean ?: true,
            createdAtMs = (data["clientCreatedAtMs"] as? Number)?.toLong() ?: fallbackMs,
            passwordHash = (data["passwordHash"] as? String).orEmpty(),
            isDefaultPassword = data["defaultPassword"] as? Boolean ?: true,
            email = (data["email"] as? String).orEmpty(),
            address = (data["address"] as? String).orEmpty(),
            joiningDate = (data["joiningDate"] as? String).orEmpty(),
            profilePhotoPath = localPhotoPath,
            salesAmount = (data["salesAmount"] as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
            memberCategory = Member.normalizeCategory(data["memberCategory"] as? String)
        )
    }

    private fun DocumentSnapshot.toMemberTakaJomaOrNull(localPhotoPath: String): MemberTakaJoma? {
        val data = data ?: return null
        val name = (data["name"] as? String)?.trim().orEmpty()
        val amount = (data["amount"] as? Number)?.toDouble() ?: return null
        if (name.isEmpty() || amount <= 0.0) return null
        val estBehavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        val fallbackMs = getTimestamp("createdAt", estBehavior)?.toDate()?.time ?: System.currentTimeMillis()
        val role = (data["submittedByRole"] as? String)?.trim().orEmpty().ifBlank { "MEMBER" }
        return MemberTakaJoma(
            id = id,
            memberId = (data["memberId"] as? String).orEmpty(),
            name = name,
            code = (data["code"] as? String).orEmpty(),
            depot = (data["depot"] as? String).orEmpty(),
            designation = (data["designation"] as? String).orEmpty(),
            area = (data["area"] as? String).orEmpty(),
            bankName = (data["bankName"] as? String).orEmpty(),
            amount = amount,
            date = (data["date"] as? String).orEmpty(),
            note = (data["note"] as? String).orEmpty(),
            photoPath = localPhotoPath,
            slipHash = (data["slipHash"] as? String).orEmpty(),
            submittedByRole = role,
            createdAtMs = (data["clientCreatedAtMs"] as? Number)?.toLong() ?: fallbackMs,
            approvalStatus = TakaJomaStatus.fromRaw(data["approvalStatus"] as? String).wireValue,
            reviewedAtMs = (data["reviewedAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun DocumentSnapshot.toMonthlySalesOrNull(): MonthlySalesRecord? {
        val data = data ?: return null
        val yearMonth = (data["yearMonth"] as? String)?.trim().orEmpty()
        val code = (data["code"] as? String)?.trim().orEmpty()
        val name = (data["name"] as? String)?.trim().orEmpty()
        if (yearMonth.isEmpty() || (code.isEmpty() && name.isEmpty())) return null
        val estBehavior = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        val fallbackMs = getTimestamp("createdAt", estBehavior)?.toDate()?.time ?: System.currentTimeMillis()
        return MonthlySalesRecord(
            id = id,
            yearMonth = yearMonth,
            code = code,
            name = name.ifBlank { code },
            tpSales = (data["tpSales"] as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
            tpPlusVat = (data["tpPlusVat"] as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
            createdAtMs = (data["clientCreatedAtMs"] as? Number)?.toLong() ?: fallbackMs
        )
    }

    private fun serializeAccountsJson(accounts: List<OnlinePaymentAccount>): String {
        val array = JSONArray()
        accounts.forEach { acc ->
            array.put(
                JSONObject().apply {
                    put("id", acc.id)
                    put("channel", acc.channel.name)
                    put("accountNumber", acc.accountNumber)
                    put("accountType", acc.accountType)
                    put("isEnabled", acc.isEnabled)
                }
            )
        }
        return array.toString()
    }

    private fun parseAccountsJson(rawJson: String): List<OnlinePaymentAccount> {
        return runCatching {
            val array = JSONArray(rawJson)
            val byId = LinkedHashMap<String, OnlinePaymentAccount>()
            OnlinePaymentConfig.defaultAccounts().forEach { byId[it.id] = it }
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val channel = PaymentChannel.entries.firstOrNull {
                    it.name == obj.optString("channel", "")
                } ?: continue
                if (id.isEmpty()) continue
                byId[id] = OnlinePaymentAccount(
                    id = id,
                    channel = channel,
                    accountNumber = obj.optString("accountNumber", "").trim(),
                    accountType = obj.optString("accountType", "Personal").trim().ifBlank { "Personal" },
                    isEnabled = obj.optBoolean("isEnabled", false)
                )
            }
            byId.values.toList()
        }.getOrElse { OnlinePaymentConfig.defaultAccounts() }
    }

    companion object {
        const val COL_TRANSACTIONS = "transactions"
        const val COL_MEMBERS = "members"
        const val COL_TAKA_JOMA = "takaJoma"
        const val COL_MONTHLY_SALES = "monthlySales"
        const val COL_APP_CONFIG = "appConfig"
        const val DOC_ONLINE_PAYMENT = "online_payment"
        const val DOC_MEMBER_APP_LINK = "member_app_link"
        const val DOC_ADMIN_AUTH = "admin_auth"
        const val DOC_DRIVE_BACKUP = "drive_backup"
        private const val MAX_AMOUNT = 1_000_000_000.0
        private val ISO_DATE_REGEX = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
        private val YEAR_MONTH_REGEX = Regex("^[0-9]{4}-[0-9]{2}$")
        private val LOGIN_ID_REGEX = Regex("^[a-zA-Z0-9_.-]{3,30}$")
        private val PBKDF2_REGEX = Regex("^pbkdf2_sha256\\$[0-9]+\\$[A-Za-z0-9+/=]+\\$[A-Za-z0-9+/=]+$")

        private fun ensureFirebaseInitialized(context: Context) {
            ensureFirebaseApp(context)
        }

        private fun resolveFirestore(context: Context): FirebaseFirestore {
            val appCtx = context.applicationContext
            ensureFirebaseInitialized(appCtx)
            val firestore = FirebaseFirestore.getInstance(
                appCtx.getString(R.string.firestore_database_id)
            )
            runCatching {
                val cacheSettings = PersistentCacheSettings.newBuilder()
                    .setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                    .build()
                val settings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(cacheSettings)
                    .build()
                firestore.firestoreSettings = settings
            }
            return firestore
        }

        fun sanitizeId(rawId: String): String {
            val cleaned = rawId.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
            return cleaned.ifBlank { UUID.randomUUID().toString() }
        }

        internal fun <T> mergeRemoteAndLocal(
            remote: List<T>,
            local: List<T>,
            idSelector: (T) -> String,
            pendingUpserts: Set<String>,
            pendingDeletes: Set<String>,
            confirmedServerIds: Set<String>,
            isFromCache: Boolean,
            onDiscoveredUnsyncedLocalId: (String) -> Unit = {}
        ): List<T> {
            val byId = LinkedHashMap<String, T>(remote.size + local.size)
            remote.forEach { item ->
                val key = idSelector(item)
                if (key !in pendingDeletes) {
                    byId[key] = item
                }
            }
            local.forEach { localItem ->
                val key = idSelector(localItem)
                if (key in pendingDeletes) return@forEach
                when {
                    key in pendingUpserts -> {
                        byId[key] = localItem
                    }
                    key !in byId && (isFromCache || key !in confirmedServerIds) -> {
                        // Preserve any local-only Admin/Member entry not yet present on the server
                        byId[key] = localItem
                        onDiscoveredUnsyncedLocalId(key)
                    }
                }
            }
            return byId.values.toList()
        }
        private class BatchSyncException(
            val path: String,
            override val cause: Throwable
        ) : Exception(cause.message, cause)

        private data class Tuple5<A, B, C, D, E>(
            val first: A,
            val second: B,
            val third: C,
            val fourth: D,
            val fifth: E
        )
    }
}
