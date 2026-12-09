package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiCallCenterEngine
import com.example.ai.AiCallQueueItem
import com.example.ai.AiVoiceResult
import com.example.ai.AiVoiceScope
import com.example.ai.AiVoiceStatus
import com.example.ai.BanglaAiVoiceAssistant
import com.example.ai.FemaleAiVoiceOption
import com.example.auth.AppLockCredentialStore
import com.example.auth.PasswordHasher
import com.example.data.AiCallCenterPrefsStore
import com.example.data.AiCallRecord
import com.example.data.AiCallScheduleConfig
import com.example.data.AiCallStatus
import com.example.data.CallScheduleDay
import java.util.Calendar
import com.example.data.BackupExporter
import com.example.data.CloudAutoSyncRepository
import com.example.data.CloudSyncPrefsStore
import com.example.data.CloudSyncUiState
import com.example.data.DriveBackupCoordinator
import com.example.data.DriveUnauthorizedException
import com.example.data.FirestoreErrorCategory
import com.example.data.GoogleDriveBackupClient
import com.example.data.GoogleDriveBackupStatus
import com.example.data.GoogleDriveBackupStore
import com.example.data.LocalTransactionStore
import com.example.data.MemberAppLinkStore
import com.example.data.MemberStore
import com.example.data.MemberTakaJomaStore
import com.example.data.MonthlySalesStore
import com.example.data.OnlinePaymentStore
import com.example.data.classifyFirestoreError
import com.example.model.AccountType
import com.example.model.AreaManagerRoleFilter
import com.example.model.AsmNameReportScope
import com.example.model.BanglaFormatters
import com.example.model.BangladeshBankDirectory
import com.example.model.HisabTransaction
import com.example.model.MemberSalesDuesCalculator
import com.example.model.Member
import com.example.model.MemberTakaJoma
import com.example.model.MonthlySalesRecord
import com.example.model.OnlinePaymentConfig
import com.example.model.PaymentChannel
import com.example.model.ReportCategory
import com.example.model.ReportPeriodScope
import com.example.model.TakaJomaStatus
import com.example.model.TxFilter
import com.example.model.TxType
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

enum class HisabTab(val label: String) {
    HOME("Home"),
    TRANSACTIONS("Ledger"),
    REPORTS("Reports"),
    ACCOUNTS("Accounts"),
    SETTINGS("Settings")
}

enum class SettingsSubPage {
    MAIN,
    MEMBER_LIST,
    DISTRIBUTION_MEMBERS,
    ONLINE_PAYMENT,
    MEMBER_TAKA_JOMA,
    SALES_UPLOAD,
    AI_CALL_CENTER
}

data class HisabUiControls(
    val selectedTab: HisabTab = HisabTab.HOME,
    val settingsSubPage: SettingsSubPage = SettingsSubPage.MAIN,
    val selectedReportCategory: ReportCategory = ReportCategory.MONTHLY,
    val isReportDetailOpen: Boolean = false,
    val reportPeriodScope: ReportPeriodScope = ReportPeriodScope.SELECTED_MONTH,
    val asmNameScope: AsmNameReportScope = AsmNameReportScope.DEPOT_TEAM,
    val areaRoleFilter: AreaManagerRoleFilter = AreaManagerRoleFilter.ALL,
    val filter: TxFilter = TxFilter.ALL,
    val reportMonth: String = BanglaFormatters.currentYearMonth(),
    val salesMonth: String = BanglaFormatters.currentYearMonth(),
    val isSaving: Boolean = false,
    val lastSaveError: String? = null,
    val snackbarMessage: String? = null,
    val feedbackSequence: Long = 0L
)

data class DriveUiState(
    val isConnected: Boolean = false,
    val connectedEmail: String = "",
    val driveFileId: String = "",
    val lastBackupAtMs: Long = 0L,
    val lastBackupSummary: String = "",
    val autoBackupEnabled: Boolean = true,
    val isSyncing: Boolean = false,
    val oauthConnected: Boolean = false,
    val safDocumentUri: String = "",
    val safDisplayName: String = "",
    val needsReauth: Boolean = false
)

data class AiVoiceUiState(
    val status: AiVoiceStatus = AiVoiceStatus.Idle,
    val selectedVoice: FemaleAiVoiceOption = FemaleAiVoiceOption.AOEDE,
    val selectedScope: AiVoiceScope = AiVoiceScope.ALL_MEMBERS,
    val selectedMemberId: String? = null,
    val lastScript: String = "",
    val hasCachedAudio: Boolean = false
) {
    val isBusy: Boolean
        get() = status is AiVoiceStatus.ComposingScript || status is AiVoiceStatus.GeneratingAudio

    val isPlaying: Boolean
        get() = status is AiVoiceStatus.Playing
}

data class AiCallCenterUiState(
    val autoCallMondayEnabled: Boolean = true,
    val enabledDays: Set<Int> = setOf(Calendar.MONDAY),
    val scheduledHour: Int = 10,
    val scheduledMinute: Int = 0,
    val autoVoiceGreeting: Boolean = true,
    val alsoDialPhoneNumber: Boolean = false,
    val selectedVoice: FemaleAiVoiceOption = FemaleAiVoiceOption.AOEDE,
    val isMondayToday: Boolean = AiCallCenterPrefsStore.isDayEnabled(setOf(Calendar.MONDAY)),
    val nextScheduleLabel: String = AiCallCenterPrefsStore.formatNextScheduleLabel(setOf(Calendar.MONDAY), 10, 0),
    val dueQueue: List<AiCallQueueItem> = emptyList(),
    val activeMemberId: String? = null,
    val activeCallScript: String = "",
    val isAutoCallingQueue: Boolean = false,
    val activeCallIndex: Int = 0,
    val activeCallTotalCount: Int = 0,
    val activeCallMemberName: String = "",
    val activeCallMemberPhone: String = "",
    val activeCallDuesAmount: Double = 0.0,
    val activeCallPhaseLabel: String = "",
    val isGeneratingVoice: Boolean = false,
    val isPlayingVoice: Boolean = false,
    val progressMessage: String = "",
    val errorMessage: String? = null,
    val pendingDialNumber: String? = null,
    val pendingDialMemberName: String? = null
) {
    val totalDuesAmount: Double
        get() = dueQueue.sumOf { it.duesAmount }

    val calledCount: Int
        get() = dueQueue.count { it.callStatus == AiCallStatus.CALLED }

    val pendingCount: Int
        get() = dueQueue.count { it.callStatus == AiCallStatus.PENDING || it.callStatus == AiCallStatus.NO_PHONE }

    val isCallActive: Boolean
        get() = isAutoCallingQueue || isGeneratingVoice || isPlayingVoice
}

class LocalHisabViewModel(
    private val localStore: LocalTransactionStore,
    private val memberStore: MemberStore,
    private val onlinePaymentStore: OnlinePaymentStore,
    private val takaJomaStore: MemberTakaJomaStore? = null,
    private val monthlySalesStore: MonthlySalesStore? = null,
    private val ownerUserId: String = DEFAULT_ADMIN_OWNER_ID,
    private val reservedAdminLoginId: String = AppLockCredentialStore.DEFAULT_LOGIN_ID,
    private val memberAppLinkStore: MemberAppLinkStore? = null,
    private val driveBackupStore: GoogleDriveBackupStore? = null,
    private val cloudSyncRepository: CloudAutoSyncRepository? = null,
    private val cloudSyncPrefs: CloudSyncPrefsStore? = null,
    private val aiCallCenterPrefs: AiCallCenterPrefsStore? = null
) : ViewModel() {

    private var allTransactions: List<HisabTransaction> = localStore.loadAll()
    private val _transactions = MutableStateFlow(filterForOwner(allTransactions))
    val transactions: StateFlow<List<HisabTransaction>> = _transactions.asStateFlow()

    private val isAdminSession = ownerUserId == DEFAULT_ADMIN_OWNER_ID
    private val scopedMemberId: String? = if (isAdminSession) {
        null
    } else {
        ownerUserId.removePrefix("member_").takeIf { it.isNotBlank() }
    }
    private val _members = MutableStateFlow(if (isAdminSession) memberStore.loadAll() else emptyList())
    val members: StateFlow<List<Member>> = _members.asStateFlow()

    private val _onlinePaymentConfig = MutableStateFlow(onlinePaymentStore.load())
    val onlinePaymentConfig: StateFlow<OnlinePaymentConfig> = _onlinePaymentConfig.asStateFlow()

    private val _takaJomaList = MutableStateFlow(loadScopedTakaJoma())
    val takaJomaList: StateFlow<List<MemberTakaJoma>> = _takaJomaList.asStateFlow()

    private val _monthlySales = MutableStateFlow(monthlySalesStore?.loadAll().orEmpty())
    val monthlySales: StateFlow<List<MonthlySalesRecord>> = _monthlySales.asStateFlow()

    private val _controls = MutableStateFlow(HisabUiControls())
    val controls: StateFlow<HisabUiControls> = _controls.asStateFlow()

    private val _driveState = MutableStateFlow(
        driveBackupStore?.loadStatus()?.let { status ->
            DriveUiState(
                isConnected = status.isConnected,
                connectedEmail = status.connectedEmail,
                driveFileId = status.driveFileId,
                lastBackupAtMs = status.lastBackupAtMs,
                lastBackupSummary = status.lastBackupSummary,
                autoBackupEnabled = status.autoBackupEnabled,
                oauthConnected = status.oauthConnected,
                safDocumentUri = status.safDocumentUri,
                safDisplayName = status.safDisplayName
            )
        } ?: DriveUiState()
    )
    val driveState: StateFlow<DriveUiState> = _driveState.asStateFlow()

    private val _autoBackupRevision = MutableStateFlow(0)
    val autoBackupRevision: StateFlow<Int> = _autoBackupRevision.asStateFlow()

    private val aiVoiceAssistant by lazy { BanglaAiVoiceAssistant() }
    private var aiVoiceJob: Job? = null
    private var cachedVoiceResult: AiVoiceResult? = null
    private val _aiVoiceState = MutableStateFlow(AiVoiceUiState())
    val aiVoiceState: StateFlow<AiVoiceUiState> = _aiVoiceState.asStateFlow()

    private val aiCallCenterEngine by lazy { AiCallCenterEngine() }
    private var aiCallVoiceJob: Job? = null
    private val _aiCallCenterState = MutableStateFlow(AiCallCenterUiState())
    val aiCallCenterState: StateFlow<AiCallCenterUiState> = _aiCallCenterState.asStateFlow()

    @Volatile
    private var activeCloudRepo: CloudAutoSyncRepository? = cloudSyncRepository
    private val _cloudSyncState = MutableStateFlow(
        cloudSyncRepository?.syncState?.value ?: CloudSyncUiState(
            autoSyncEnabled = cloudSyncPrefs?.isAutoSyncEnabled() ?: true,
            pendingMutationsCount = cloudSyncPrefs?.getPendingMutationCount() ?: 0
        )
    )
    val cloudSyncState: StateFlow<CloudSyncUiState> = _cloudSyncState.asStateFlow()
    private val _isFetchingLocal = MutableStateFlow(false)
    val isFetchingData: StateFlow<Boolean> = combine(_isFetchingLocal, _cloudSyncState) { localFetching, cloud ->
        localFetching || (cloud.isConnected && cloud.isSyncing)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private var syncStateCollectJob: Job? = null
    private var remoteUpdatesCollectJob: Job? = null
    private var refreshAsyncJob: Job? = null

    private var lastSyncedDataSignature: String = ""
    private var lastAutoBackupTriggeredSignature: String = ""
    private var attemptedAutoRestoreFromDrive: Boolean = false
    private var attemptedAutoRestoreFromSaf: Boolean = false
    @Volatile
    private var cachedAppContext: Context? = null

    init {
        if (isAdminSession) {
            lastSyncedDataSignature = computeDomainSignatureFromLoaded(
                txs = allTransactions,
                members = _members.value,
                takaJomas = _takaJomaList.value,
                sales = _monthlySales.value
            )
            refreshAiCallCenterQueue()
            maybeQueuePendingAutoBackup()
        } else {
            lastSyncedDataSignature = computeDomainSignatureFromLoaded(
                txs = allTransactions,
                members = emptyList(),
                takaJomas = _takaJomaList.value,
                sales = _monthlySales.value
            )
        }
        attachCloudSyncRepository(cloudSyncRepository)
    }

    fun attachCloudSyncRepository(repo: CloudAutoSyncRepository?) {
        val sameInstance = repo === activeCloudRepo
        activeCloudRepo = repo
        if (repo == null) {
            syncStateCollectJob?.cancel()
            remoteUpdatesCollectJob?.cancel()
            syncStateCollectJob = null
            remoteUpdatesCollectJob = null
            _cloudSyncState.value = CloudSyncUiState(
                autoSyncEnabled = cloudSyncPrefs?.isAutoSyncEnabled() ?: true,
                pendingMutationsCount = cloudSyncPrefs?.getPendingMutationCount() ?: 0
            )
            return
        }
        repo.refreshAuthMetadata()
        _cloudSyncState.value = repo.syncState.value
        if (sameInstance && syncStateCollectJob?.isActive == true && remoteUpdatesCollectJob?.isActive == true) {
            return
        }
        syncStateCollectJob?.cancel()
        remoteUpdatesCollectJob?.cancel()
        syncStateCollectJob = viewModelScope.launch {
            repo.syncState.collect { state ->
                _cloudSyncState.value = state
            }
        }
        remoteUpdatesCollectJob = viewModelScope.launch {
            repo.remoteUpdates.collectLatest {
                delay(100)
                refreshSharedDataAsync(notifyOnSigChange = true)
            }
        }
    }

    private fun computeDomainSignatureFromLoaded(
        txs: List<HisabTransaction>,
        members: List<Member>,
        takaJomas: List<MemberTakaJoma>,
        sales: List<MonthlySalesRecord>
    ): String {
        val txPart = txs.joinToString(",") { "${it.id}:${it.updatedAt?.seconds ?: 0}:${it.amount}:${it.date}" }
        val memberPart = members.joinToString(",") { "${it.id}:${it.isActive}:${it.code}:${it.passwordHash.hashCode()}" }
        val takaPart = takaJomas.joinToString(",") { "${it.id}:${it.approvalStatus}:${it.reviewedAtMs}:${it.amount}" }
        val salesPart = sales.joinToString(",") { "${it.id}:${it.tpSales}:${it.tpPlusVat}" }
        return "${txPart.hashCode()}|${memberPart.hashCode()}|${takaPart.hashCode()}|${salesPart.hashCode()}"
    }

    private fun computeDomainSignature(): String {
        return computeDomainSignatureFromLoaded(
            txs = localStore.loadAll(),
            members = memberStore.loadAll(),
            takaJomas = takaJomaStore?.loadAll().orEmpty(),
            sales = monthlySalesStore?.loadAll() ?: _monthlySales.value
        )
    }

    fun isLocalDataEmpty(): Boolean {
        return localStore.loadAll().isEmpty() &&
            memberStore.loadAll().isEmpty() &&
            takaJomaStore?.loadAll().isNullOrEmpty() &&
            (monthlySalesStore?.loadAll() ?: _monthlySales.value).isEmpty()
    }

    fun hasPendingDriveBackup(): Boolean {
        val status = driveBackupStore?.loadStatus() ?: return false
        if (!status.isConnected) return false
        if (status.backupPending) return true
        if (isLocalDataEmpty()) return false
        if (status.lastBackupAtMs <= 0L) return true
        val lastSig = status.lastBackedUpSignature
        return lastSig.isBlank() || lastSig != computeDomainSignature()
    }

    fun attachContext(context: Context) {
        val appContext = context.applicationContext
        val wasNull = cachedAppContext == null
        cachedAppContext = appContext
        if (wasNull && isAdminSession) {
            flushPendingDriveBackup(appContext)
        }
    }

    fun flushPendingDriveBackup(context: Context) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        if (!isAdminSession) return
        val status = driveBackupStore?.loadStatus() ?: return
        if (status.isConnected && status.autoBackupEnabled && hasPendingDriveBackup()) {
            if (status.safDocumentUri.isNotBlank()) {
                backupAllToSafUri(
                    context = appContext,
                    uriString = status.safDocumentUri,
                    silent = true,
                    emailHint = status.connectedEmail
                )
            }
        }
    }

    private fun maybeQueuePendingAutoBackup() {
        if (!isAdminSession) return
        val status = driveBackupStore?.loadStatus() ?: return
        if (!status.isConnected || !status.autoBackupEnabled) return
        if (!hasPendingDriveBackup()) return
        val sig = computeDomainSignature()
        if (sig != lastAutoBackupTriggeredSignature || status.backupPending) {
            lastAutoBackupTriggeredSignature = sig
            _autoBackupRevision.update { it + 1 }
        }
        val appCtx = cachedAppContext
        if (appCtx != null && status.safDocumentUri.isNotBlank()) {
            backupAllToSafUri(
                context = appCtx,
                uriString = status.safDocumentUri,
                silent = true,
                emailHint = status.connectedEmail
            )
        }
    }

    fun markDriveNeedsReauth(needsReauth: Boolean) {
        _driveState.update { state ->
            if (state.needsReauth == needsReauth) state else state.copy(needsReauth = needsReauth)
        }
    }

    private sealed interface CloudWriteOutcome {
        data object NotActive : CloudWriteOutcome
        data object Confirmed : CloudWriteOutcome
        data class QueuedOffline(val message: String) : CloudWriteOutcome
        data class Rejected(val message: String) : CloudWriteOutcome
    }

    private suspend fun awaitCloudWrite(
        block: suspend CloudAutoSyncRepository.() -> Result<Unit>
    ): CloudWriteOutcome {
        val repo = activeCloudRepo
        if (repo == null || !repo.isAutoSyncActive()) {
            return CloudWriteOutcome.NotActive
        }
        repo.refreshPendingState()
        val res = withTimeoutOrNull(8_000L) {
            repo.block()
        }
        repo.refreshPendingState()
        if (res == null) {
            return CloudWriteOutcome.QueuedOffline(
                "Cloud connection timed out — queued offline to sync automatically."
            )
        }
        return res.fold(
            onSuccess = { CloudWriteOutcome.Confirmed },
            onFailure = { err ->
                val classified = classifyFirestoreError(err)
                if (classified.isRetryableOffline || classified.category == FirestoreErrorCategory.UNAVAILABLE) {
                    CloudWriteOutcome.QueuedOffline(
                        "Queued offline (${classified.codeLabel}) — waiting for internet to sync."
                    )
                } else {
                    CloudWriteOutcome.Rejected(classified.userMessage)
                }
            }
        )
    }

    private fun pushCloudMutation(block: suspend CloudAutoSyncRepository.() -> Unit) {
        val repo = activeCloudRepo ?: return
        repo.refreshPendingState()
        if (!repo.isAutoSyncActive()) return
        viewModelScope.launch {
            repo.block()
        }
    }

    fun setCloudAutoSyncEnabled(enabled: Boolean) {
        val repo = activeCloudRepo ?: return
        repo.setAutoSyncEnabled(enabled)
        showMessage(
            if (enabled) "Auto cloud sync enabled"
            else "Auto cloud sync paused"
        )
    }

    fun syncCloudNow() {
        val repo = activeCloudRepo ?: return
        viewModelScope.launch {
            val res = repo.syncAllNow()
            res.onSuccess {
                refreshSharedData()
                showMessage("All data synced to cloud successfully")
            }.onFailure { err ->
                val classified = classifyFirestoreError(err)
                _controls.update { it.copy(lastSaveError = classified.userMessage) }
                showMessage(classified.userMessage)
            }
        }
    }

    fun restoreCloudNow() {
        val repo = activeCloudRepo ?: return
        viewModelScope.launch {
            val res = repo.restoreFromCloudNow()
            res.onSuccess { summary ->
                refreshSharedData()
                showMessage(summary)
            }.onFailure { err ->
                val classified = classifyFirestoreError(err)
                _controls.update { it.copy(lastSaveError = classified.userMessage) }
                showMessage(classified.userMessage)
            }
        }
    }

    fun syncAdminCredentialsToCloud(
        loginId: String,
        passwordHash: String,
        isDefaultPassword: Boolean
    ) {
        cloudSyncPrefs?.markPendingUpsert(
            CloudAutoSyncRepository.COL_APP_CONFIG,
            CloudAutoSyncRepository.DOC_ADMIN_AUTH
        )
        pushCloudMutation {
            syncAdminCredentials(
                loginId = loginId,
                passwordHash = passwordHash,
                isDefaultPassword = isDefaultPassword
            )
        }
    }

    fun syncMemberToCloud(member: Member) {
        driveBackupStore?.markBackupPending()
        cloudSyncPrefs?.markPendingUpsert(
            CloudAutoSyncRepository.COL_MEMBERS,
            CloudAutoSyncRepository.sanitizeId(member.id)
        )
        pushCloudMutation {
            upsertMember(member)
        }
    }

    private fun notifyAdminDataChanged() {
        lastSyncedDataSignature = computeDomainSignature()
        driveBackupStore?.markBackupPending()
        refreshAiCallCenterQueue()
        val status = driveBackupStore?.loadStatus()
        val isAutoActive = isAdminSession && (status?.isConnected == true || _driveState.value.isConnected) &&
            (status?.autoBackupEnabled ?: _driveState.value.autoBackupEnabled)
        if (isAutoActive) {
            lastAutoBackupTriggeredSignature = lastSyncedDataSignature
            _autoBackupRevision.update { it + 1 }
            val appCtx = cachedAppContext
            val safUri = status?.safDocumentUri?.takeIf { it.isNotBlank() } ?: _driveState.value.safDocumentUri
            if (appCtx != null && safUri.isNotBlank()) {
                backupAllToSafUri(
                    context = appCtx,
                    uriString = safUri,
                    silent = true,
                    emailHint = status?.connectedEmail.orEmpty()
                )
            }
        }
    }

    fun notifyMemberAppLinkUpdated() {
        notifyAdminDataChanged()
        val url = memberAppLinkStore?.getDownloadUrl().orEmpty()
        cloudSyncPrefs?.markPendingUpsert(
            CloudAutoSyncRepository.COL_APP_CONFIG,
            CloudAutoSyncRepository.DOC_MEMBER_APP_LINK
        )
        pushCloudMutation {
            syncMemberAppLink(url)
        }
    }

    private fun loadScopedTakaJoma(): List<MemberTakaJoma> {
        val store = takaJomaStore ?: return emptyList()
        return if (isAdminSession) {
            store.loadAll()
        } else {
            val targetId = scopedMemberId ?: return emptyList()
            val scopedMember = memberStore.loadAll().firstOrNull { it.id == targetId }
            if (scopedMember != null) {
                store.loadAll().filter { entry ->
                    MemberSalesDuesCalculator.matchesSubmissionToMember(entry, scopedMember)
                }
            } else {
                store.loadForMember(targetId)
            }
        }
    }

    private fun filterForOwner(list: List<HisabTransaction>): List<HisabTransaction> {
        return list.filter { tx ->
            if (ownerUserId == DEFAULT_ADMIN_OWNER_ID) {
                tx.userId == DEFAULT_ADMIN_OWNER_ID || tx.userId.isBlank()
            } else {
                tx.userId == ownerUserId
            }
        }
    }

    fun refreshSharedData() {
        allTransactions = localStore.loadAll()
        _transactions.value = filterForOwner(allTransactions)
        _takaJomaList.value = loadScopedTakaJoma()
        _monthlySales.value = monthlySalesStore?.loadAll().orEmpty()
        _onlinePaymentConfig.value = onlinePaymentStore.load()
        if (isAdminSession) {
            _members.value = memberStore.loadAll()
            driveBackupStore?.loadStatus()?.let { persisted ->
                _driveState.update { current ->
                    current.copy(
                        isConnected = persisted.isConnected,
                        connectedEmail = persisted.connectedEmail,
                        driveFileId = persisted.driveFileId,
                        lastBackupAtMs = persisted.lastBackupAtMs,
                        lastBackupSummary = persisted.lastBackupSummary,
                        autoBackupEnabled = persisted.autoBackupEnabled,
                        oauthConnected = persisted.oauthConnected,
                        safDocumentUri = persisted.safDocumentUri,
                        safDisplayName = persisted.safDisplayName
                    )
                }
            }
            maybeQueuePendingAutoBackup()
        }
        refreshAiCallCenterQueue()
    }

    fun refreshSharedDataAsync(notifyOnSigChange: Boolean = false) {
        refreshAsyncJob?.cancel()
        refreshAsyncJob = viewModelScope.launch {
            _isFetchingLocal.value = true
            try {
                val beforeSig = lastSyncedDataSignature
                val loadedAllTx = withContext(Dispatchers.IO) { localStore.loadAll() }
                val filteredTx = withContext(Dispatchers.Default) { filterForOwner(loadedAllTx) }
                val loadedTaka = withContext(Dispatchers.IO) { loadScopedTakaJoma() }
                val loadedSales = withContext(Dispatchers.IO) { monthlySalesStore?.loadAll().orEmpty() }
                val loadedPayment = withContext(Dispatchers.IO) { onlinePaymentStore.load() }
                val loadedMembers = if (isAdminSession) {
                    withContext(Dispatchers.IO) { memberStore.loadAll() }
                } else {
                    emptyList()
                }
                val loadedDriveStatus = if (isAdminSession) {
                    withContext(Dispatchers.IO) { driveBackupStore?.loadStatus() }
                } else {
                    null
                }
                val loadedAllTakaForSig = if (notifyOnSigChange || isAdminSession) {
                    withContext(Dispatchers.IO) { takaJomaStore?.loadAll().orEmpty() }
                } else {
                    loadedTaka
                }
                val loadedAllMembersForSig = if (isAdminSession) {
                    loadedMembers
                } else if (notifyOnSigChange) {
                    withContext(Dispatchers.IO) { memberStore.loadAll() }
                } else {
                    emptyList()
                }
                val afterSig = if (notifyOnSigChange) {
                    withContext(Dispatchers.Default) {
                        computeDomainSignatureFromLoaded(
                            txs = loadedAllTx,
                            members = loadedAllMembersForSig,
                            takaJomas = loadedAllTakaForSig,
                            sales = loadedSales
                        )
                    }
                } else {
                    beforeSig
                }

                val aiSnapshot = if (isAdminSession) {
                    val cfg = withContext(Dispatchers.IO) { aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig() }
                    val recs = withContext(Dispatchers.IO) { aiCallCenterPrefs?.loadCallRecordsForCurrentCycle().orEmpty() }
                    val queue = withContext(Dispatchers.Default) {
                        AiCallCenterEngine.buildDueQueue(
                            members = loadedMembers,
                            monthlySales = loadedSales,
                            submissions = loadedTaka,
                            savedRecords = recs
                        )
                    }
                    cfg to queue
                } else {
                    null
                }

                allTransactions = loadedAllTx
                _transactions.value = filteredTx
                _takaJomaList.value = loadedTaka
                _monthlySales.value = loadedSales
                _onlinePaymentConfig.value = loadedPayment
                if (isAdminSession) {
                    _members.value = loadedMembers
                    loadedDriveStatus?.let { persisted ->
                        _driveState.update { current ->
                            current.copy(
                                isConnected = persisted.isConnected,
                                connectedEmail = persisted.connectedEmail,
                                driveFileId = persisted.driveFileId,
                                lastBackupAtMs = persisted.lastBackupAtMs,
                                lastBackupSummary = persisted.lastBackupSummary,
                                autoBackupEnabled = persisted.autoBackupEnabled,
                                oauthConnected = persisted.oauthConnected,
                                safDocumentUri = persisted.safDocumentUri,
                                safDisplayName = persisted.safDisplayName
                            )
                        }
                    }
                    aiSnapshot?.let { (cfg, queue) ->
                        applyAiCallCenterSnapshot(cfg, queue)
                    }
                    maybeQueuePendingAutoBackup()
                }
                if (notifyOnSigChange && afterSig != beforeSig) {
                    lastSyncedDataSignature = afterSig
                    notifyAdminDataChanged()
                }
            } finally {
                _isFetchingLocal.value = false
            }
        }
    }

    fun selectTab(tab: HisabTab) {
        _controls.update {
            it.copy(
                selectedTab = tab,
                settingsSubPage = if (tab == HisabTab.SETTINGS) it.settingsSubPage else SettingsSubPage.MAIN,
                isReportDetailOpen = if (tab == HisabTab.REPORTS) false else it.isReportDetailOpen
            )
        }
        refreshSharedDataAsync()
    }

    fun openReportCategory(category: ReportCategory) {
        _controls.update {
            it.copy(
                selectedTab = HisabTab.REPORTS,
                settingsSubPage = SettingsSubPage.MAIN,
                selectedReportCategory = category,
                isReportDetailOpen = true
            )
        }
        refreshSharedDataAsync()
    }

    fun closeReportDetail() {
        _controls.update {
            it.copy(isReportDetailOpen = false)
        }
    }

    fun setReportPeriodScope(scope: ReportPeriodScope) {
        _controls.update { it.copy(reportPeriodScope = scope) }
    }

    fun setAsmNameScope(scope: AsmNameReportScope) {
        _controls.update { it.copy(asmNameScope = scope) }
    }

    fun setAreaRoleFilter(filter: AreaManagerRoleFilter) {
        _controls.update { it.copy(areaRoleFilter = filter) }
    }

    fun openSettingsSubPage(page: SettingsSubPage) {
        _controls.update { it.copy(settingsSubPage = page) }
    }

    fun setFilter(filter: TxFilter) {
        _controls.update { it.copy(filter = filter) }
    }

    fun shiftReportMonth(delta: Int) {
        _controls.update { state ->
            state.copy(reportMonth = BanglaFormatters.shiftYearMonth(state.reportMonth, delta))
        }
    }

    fun shiftSalesMonth(delta: Int) {
        _controls.update { state ->
            state.copy(salesMonth = BanglaFormatters.shiftYearMonth(state.salesMonth, delta))
        }
    }

    fun clearSnackbar() {
        _controls.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(message: String) {
        _controls.update {
            it.copy(
                snackbarMessage = message,
                feedbackSequence = it.feedbackSequence + 1L
            )
        }
    }

    fun clearSaveError() {
        _controls.update { it.copy(lastSaveError = null) }
    }

    fun saveTransaction(
        editingId: String?,
        type: TxType,
        amount: Double,
        category: String,
        note: String,
        date: String,
        account: AccountType,
        onComplete: (Boolean) -> Unit
    ) {
        if (_controls.value.isSaving) return
        if (!isAdminSession && editingId != null) {
            val msg = "Members are not allowed to edit transactions"
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }
        _controls.update { it.copy(isSaving = true, lastSaveError = null) }
        val cleanCategory = category.trim()
        val cleanNote = note.trim().ifBlank { cleanCategory }
        val now = Timestamp.now()

        val targetTxId = editingId ?: UUID.randomUUID().toString()
        val syncDocId = CloudAutoSyncRepository.sanitizeId(targetTxId)
        val wasAlreadyPending = cloudSyncPrefs?.getPendingUpserts(CloudAutoSyncRepository.COL_TRANSACTIONS)
            ?.contains(syncDocId) == true
        cloudSyncPrefs?.markPendingUpsert(CloudAutoSyncRepository.COL_TRANSACTIONS, syncDocId)

        var savedTx: HisabTransaction? = null
        val writeResult = localStore.updateAtomic { currentAll ->
            if (editingId == null) {
                val created = HisabTransaction(
                    id = targetTxId,
                    userId = ownerUserId,
                    type = type.wireValue,
                    amount = amount,
                    category = cleanCategory,
                    note = cleanNote,
                    date = date,
                    account = account.wireValue,
                    createdAt = now,
                    updatedAt = now
                )
                savedTx = created
                listOf(created) + currentAll
            } else {
                currentAll.map { existing ->
                    val isOwned = if (isAdminSession) {
                        existing.userId == DEFAULT_ADMIN_OWNER_ID || existing.userId.isBlank()
                    } else {
                        existing.userId == ownerUserId
                    }
                    if (existing.id == editingId && isOwned) {
                        existing.copy(
                            type = type.wireValue,
                            amount = amount,
                            category = cleanCategory,
                            note = cleanNote,
                            date = date,
                            account = account.wireValue,
                            updatedAt = now
                        ).also { savedTx = it }
                    } else {
                        existing
                    }
                }
            }
        }

        val persistedTx = savedTx
        val updatedAll = writeResult.getOrNull()
        if (editingId != null && persistedTx == null) {
            if (!wasAlreadyPending) {
                cloudSyncPrefs?.clearPendingUpsert(CloudAutoSyncRepository.COL_TRANSACTIONS, syncDocId)
            }
            val msg = "Transaction not found or could not be edited."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }

        if (writeResult.isFailure || updatedAll == null || persistedTx == null) {
            if (!wasAlreadyPending) {
                cloudSyncPrefs?.clearPendingUpsert(CloudAutoSyncRepository.COL_TRANSACTIONS, syncDocId)
            }
            val msg = "Could not save transaction to device storage. Please try again."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }

        allTransactions = updatedAll
        _transactions.value = filterForOwner(updatedAll)
        notifyAdminDataChanged()
        val submittedName = cleanNote.ifBlank { cleanCategory }.ifBlank { type.bnLabel }

        if (activeCloudRepo?.isAutoSyncActive() == true) {
            viewModelScope.launch {
                try {
                    when (val outcome = awaitCloudWrite { upsertTransaction(persistedTx) }) {
                        CloudWriteOutcome.Confirmed -> {
                            _controls.update {
                                it.copy(
                                    isSaving = false,
                                    lastSaveError = null,
                                    snackbarMessage = if (editingId == null) {
                                        "$submittedName saved & synced to cloud"
                                    } else {
                                        "$submittedName updated & synced to cloud"
                                    },
                                    feedbackSequence = it.feedbackSequence + 1L
                                )
                            }
                            onComplete(true)
                        }
                        is CloudWriteOutcome.QueuedOffline -> {
                            _controls.update {
                                it.copy(
                                    isSaving = false,
                                    lastSaveError = null,
                                    snackbarMessage = "$submittedName queued offline — waiting for internet to sync",
                                    feedbackSequence = it.feedbackSequence + 1L
                                )
                            }
                            onComplete(true)
                        }
                        is CloudWriteOutcome.Rejected -> {
                            _controls.update {
                                it.copy(
                                    isSaving = false,
                                    lastSaveError = outcome.message,
                                    snackbarMessage = outcome.message,
                                    feedbackSequence = it.feedbackSequence + 1L
                                )
                            }
                            onComplete(false)
                        }
                        CloudWriteOutcome.NotActive -> {
                            _controls.update {
                                it.copy(
                                    isSaving = false,
                                    lastSaveError = null,
                                    snackbarMessage = if (editingId == null) {
                                        "$submittedName submitted successfully"
                                    } else {
                                        "$submittedName updated successfully"
                                    },
                                    feedbackSequence = it.feedbackSequence + 1L
                                )
                            }
                            onComplete(true)
                        }
                    }
                } finally {
                    if (_controls.value.isSaving) {
                        _controls.update { it.copy(isSaving = false) }
                    }
                }
            }
        } else {
            _controls.update {
                it.copy(
                    isSaving = false,
                    lastSaveError = null,
                    snackbarMessage = if (editingId == null) {
                        "$submittedName submitted successfully"
                    } else {
                        "$submittedName updated successfully"
                    },
                    feedbackSequence = it.feedbackSequence + 1L
                )
            }
            onComplete(true)
        }
    }

    fun deleteTransaction(transaction: HisabTransaction) {
        if (!isAdminSession) {
            showMessage("Members are not allowed to delete transactions")
            return
        }
        val isOwned = transaction.userId == DEFAULT_ADMIN_OWNER_ID || transaction.userId.isBlank()
        if (!isOwned) return
        val syncDocId = CloudAutoSyncRepository.sanitizeId(transaction.id)
        cloudSyncPrefs?.markPendingDelete(CloudAutoSyncRepository.COL_TRANSACTIONS, syncDocId)
        val writeResult = localStore.updateAtomic { currentAll ->
            currentAll.filterNot { it.id == transaction.id }
        }
        val updatedAll = writeResult.getOrNull()
        if (writeResult.isFailure || updatedAll == null) {
            cloudSyncPrefs?.clearPendingDelete(CloudAutoSyncRepository.COL_TRANSACTIONS, syncDocId)
            showMessage("Could not delete transaction from device storage.")
            return
        }
        allTransactions = updatedAll
        _transactions.value = filterForOwner(updatedAll)
        pushCloudMutation { deleteTransaction(transaction.id) }
        notifyAdminDataChanged()
        _controls.update {
            it.copy(
                snackbarMessage = "Transaction deleted",
                feedbackSequence = it.feedbackSequence + 1L
            )
        }
    }

    fun buildFullBackupJson(): String {
        val currentTx = localStore.loadAll()
        val currentTakaJoma = takaJomaStore?.loadAll() ?: _takaJomaList.value
        val currentSales = monthlySalesStore?.loadAll() ?: _monthlySales.value
        val currentMembers = if (isAdminSession) memberStore.loadAll() else emptyList()
        return BackupExporter.buildFullAppBackupJson(
            transactions = currentTx,
            members = currentMembers,
            memberTakaJoma = currentTakaJoma,
            monthlySales = currentSales,
            onlinePaymentConfig = _onlinePaymentConfig.value,
            memberAppDownloadUrl = memberAppLinkStore?.getDownloadUrl().orEmpty()
        )
    }

    fun restoreFromJson(
        jsonText: String,
        triggerAutoBackup: Boolean = true,
        mergeWithExistingLocal: Boolean = true
    ): Boolean {
        if (!isAdminSession) return false
        val parsed = BackupExporter.parseFullAppBackupJson(jsonText)
        if (parsed.isFailure) {
            _controls.update {
                it.copy(
                    snackbarMessage = parsed.exceptionOrNull()?.message ?: "Please select a valid JSON backup",
                    feedbackSequence = it.feedbackSequence + 1L
                )
            }
            return false
        }
        val backup = parsed.getOrThrow()
        val isBackupDataEmpty = backup.transactions.isEmpty() &&
            backup.members.isEmpty() &&
            backup.memberTakaJoma.isEmpty() &&
            backup.monthlySales.isEmpty()
        val hasCustomPaymentOrLink = !backup.memberAppDownloadUrl.isNullOrBlank() ||
            (backup.onlinePaymentConfig?.accounts?.any { it.isEnabled || it.accountNumber.isNotBlank() } == true)
        if (isBackupDataEmpty && (!isLocalDataEmpty() || !hasCustomPaymentOrLink)) {
            _controls.update {
                it.copy(
                    snackbarMessage = "Selected backup file has no saved data yet. Your current entries were kept safe.",
                    feedbackSequence = it.feedbackSequence + 1L
                )
            }
            return false
        }

        if (!backup.isFullSnapshot) {
            val now = Timestamp.now()
            val restored = backup.transactions.map { it.copy(userId = ownerUserId, createdAt = now, updatedAt = now) }
            val existingLocal = localStore.loadAll()
            val existingIds = restored.mapTo(HashSet()) { it.id }
            val combinedAll = (restored + existingLocal.filterNot { it.id in existingIds }).sortedWith(
                compareByDescending<HisabTransaction> { it.date }
                    .thenByDescending { it.createdAt?.seconds ?: 0L }
            )
            localStore.saveAll(combinedAll)
            allTransactions = combinedAll
            _transactions.value = filterForOwner(combinedAll)
            restored.forEach { tx ->
                cloudSyncPrefs?.markPendingUpsert(
                    CloudAutoSyncRepository.COL_TRANSACTIONS,
                    CloudAutoSyncRepository.sanitizeId(tx.id)
                )
            }
            pushCloudMutation { restored.forEach { upsertTransaction(it) } }
            if (triggerAutoBackup) {
                notifyAdminDataChanged()
            } else {
                val sig = computeDomainSignature()
                lastSyncedDataSignature = sig
                driveBackupStore?.clearBackupPending(sig)
                refreshAiCallCenterQueue()
            }
            _controls.update {
                it.copy(
                    snackbarMessage = "${restored.size} transactions restored",
                    feedbackSequence = it.feedbackSequence + 1L
                )
            }
            return true
        }

        val currentLocalTx = localStore.loadAll()
        val backupTxIds = backup.transactions.mapTo(HashSet()) { it.id }
        val mergedTx = if (mergeWithExistingLocal && currentLocalTx.isNotEmpty()) {
            backup.transactions + currentLocalTx.filterNot { it.id in backupTxIds }
        } else {
            backup.transactions
        }
        val sortedTx = mergedTx.sortedWith(
            compareByDescending<HisabTransaction> { it.date }
                .thenByDescending { it.createdAt?.seconds ?: 0L }
        )
        localStore.saveAll(sortedTx)
        allTransactions = sortedTx
        _transactions.value = filterForOwner(sortedTx)
        sortedTx.forEach {
            cloudSyncPrefs?.markPendingUpsert(
                CloudAutoSyncRepository.COL_TRANSACTIONS,
                CloudAutoSyncRepository.sanitizeId(it.id)
            )
        }

        val currentLocalMembers = memberStore.loadAll()
        val backupMemberIds = backup.members.mapTo(HashSet()) { it.id }
        val mergedMembers = if (mergeWithExistingLocal && currentLocalMembers.isNotEmpty()) {
            backup.members + currentLocalMembers.filterNot { it.id in backupMemberIds }
        } else {
            backup.members
        }
        memberStore.saveAll(mergedMembers)
        _members.value = memberStore.loadAll()
        mergedMembers.forEach {
            cloudSyncPrefs?.markPendingUpsert(
                CloudAutoSyncRepository.COL_MEMBERS,
                CloudAutoSyncRepository.sanitizeId(it.id)
            )
        }

        takaJomaStore?.let { store ->
            val currentLocalTaka = store.loadAll()
            val backupTakaIds = backup.memberTakaJoma.mapTo(HashSet()) { it.id }
            val mergedTaka = if (mergeWithExistingLocal && currentLocalTaka.isNotEmpty()) {
                backup.memberTakaJoma + currentLocalTaka.filterNot { it.id in backupTakaIds }
            } else {
                backup.memberTakaJoma
            }
            store.saveAll(mergedTaka)
            _takaJomaList.value = loadScopedTakaJoma()
            mergedTaka.forEach {
                cloudSyncPrefs?.markPendingUpsert(
                    CloudAutoSyncRepository.COL_TAKA_JOMA,
                    CloudAutoSyncRepository.sanitizeId(it.id)
                )
            }
        }

        monthlySalesStore?.let { store ->
            val currentLocalSales = store.loadAll()
            val backupSalesIds = backup.monthlySales.mapTo(HashSet()) { it.id }
            val mergedSales = if (mergeWithExistingLocal && currentLocalSales.isNotEmpty()) {
                backup.monthlySales + currentLocalSales.filterNot { it.id in backupSalesIds }
            } else {
                backup.monthlySales
            }
            store.saveAll(mergedSales)
            _monthlySales.value = store.loadAll()
            mergedSales.forEach {
                cloudSyncPrefs?.markPendingUpsert(
                    CloudAutoSyncRepository.COL_MONTHLY_SALES,
                    CloudAutoSyncRepository.sanitizeId(it.id)
                )
            }
        }

        backup.onlinePaymentConfig?.let { cfg ->
            onlinePaymentStore.save(cfg)
            _onlinePaymentConfig.value = cfg
            cloudSyncPrefs?.markPendingUpsert(
                CloudAutoSyncRepository.COL_APP_CONFIG,
                CloudAutoSyncRepository.DOC_ONLINE_PAYMENT
            )
        }

        backup.memberAppDownloadUrl?.let { url ->
            memberAppLinkStore?.saveDownloadUrl(url)
            cloudSyncPrefs?.markPendingUpsert(
                CloudAutoSyncRepository.COL_APP_CONFIG,
                CloudAutoSyncRepository.DOC_MEMBER_APP_LINK
            )
        }

        pushCloudMutation { syncAllNow() }
        val mergedTakaSize = takaJomaStore?.loadAll()?.size ?: _takaJomaList.value.size
        val mergedSalesSize = monthlySalesStore?.loadAll()?.size ?: _monthlySales.value.size
        val localHadExtraEntries = (mergedTx.size > backup.transactions.size) ||
            (mergedMembers.size > backup.members.size) ||
            (mergedTakaSize > backup.memberTakaJoma.size) ||
            (mergedSalesSize > backup.monthlySales.size)
        if (triggerAutoBackup || localHadExtraEntries) {
            notifyAdminDataChanged()
        } else {
            val sig = computeDomainSignature()
            lastSyncedDataSignature = sig
            driveBackupStore?.clearBackupPending(sig)
            refreshAiCallCenterQueue()
        }
        _controls.update {
            it.copy(
                snackbarMessage = "All data restored (${backup.buildBanglaSummary()})",
                feedbackSequence = it.feedbackSequence + 1L
            )
        }
        return true
    }

    fun completeDriveConnect(
        accessToken: String,
        hintEmail: String = "",
        silent: Boolean = false,
        autoRestoreIfLocalEmpty: Boolean = true,
        onUnauthorized: suspend () -> Unit = {},
        onRefreshTokenAfter401: (suspend (String) -> com.example.data.DriveTokenResult)? = null,
        onNeedsConsent: ((android.content.Intent, String) -> Unit)? = null
    ) {
        if (!isAdminSession) return
        viewModelScope.launch {
            _driveState.update { it.copy(isSyncing = true) }
            var activeToken = accessToken
            var resolvedEmail = hintEmail.trim()
            var findRes = withContext(Dispatchers.IO) {
                val fetchedEmail = GoogleDriveBackupClient.fetchUserEmail(activeToken).orEmpty()
                if (fetchedEmail.isNotBlank()) resolvedEmail = fetchedEmail
                GoogleDriveBackupClient.findBackupFile(activeToken)
            }
            if (findRes.exceptionOrNull() is DriveUnauthorizedException) {
                onUnauthorized()
                val retryToken = resolveRefreshedToken(
                    resolvedEmail = resolvedEmail,
                    onRefreshTokenAfter401 = onRefreshTokenAfter401,
                    silent = silent,
                    onNeedsConsent = onNeedsConsent
                )
                if (retryToken != null) {
                    activeToken = retryToken
                    findRes = withContext(Dispatchers.IO) {
                        val fetchedEmail = GoogleDriveBackupClient.fetchUserEmail(activeToken).orEmpty()
                        if (fetchedEmail.isNotBlank()) resolvedEmail = fetchedEmail
                        GoogleDriveBackupClient.findBackupFile(activeToken)
                    }
                } else {
                    _driveState.update { it.copy(isSyncing = false) }
                    return@launch
                }
            }

            val findErr = findRes.exceptionOrNull()
            if (findErr is DriveUnauthorizedException) {
                onUnauthorized()
                _driveState.update { it.copy(isSyncing = false, needsReauth = true) }
                if (!silent) {
                    showMessage(findErr.localizedMessage ?: "Google Drive authorization expired. Please reconnect.")
                }
                return@launch
            }

            val existingMeta = findRes.getOrNull()
            driveBackupStore?.saveConnectedAccount(resolvedEmail)
            if (existingMeta != null) {
                driveBackupStore?.updateBackupMetadata(
                    fileId = existingMeta.id,
                    timestampMs = _driveState.value.lastBackupAtMs,
                    summary = _driveState.value.lastBackupSummary,
                    email = resolvedEmail,
                    clearPending = false
                )
            }
            _driveState.update { state ->
                state.copy(
                    isConnected = true,
                    oauthConnected = true,
                    connectedEmail = resolvedEmail.ifBlank { state.connectedEmail },
                    driveFileId = existingMeta?.id ?: state.driveFileId,
                    needsReauth = false
                )
            }

            if (existingMeta != null && autoRestoreIfLocalEmpty && isLocalDataEmpty()) {
                val downloadRes = withContext(Dispatchers.IO) {
                    GoogleDriveBackupClient.downloadFullBackup(activeToken, existingMeta.id)
                }
                downloadRes.onSuccess { (meta, jsonPayload) ->
                    val restoredOk = restoreFromJson(jsonPayload, triggerAutoBackup = false)
                    if (restoredOk) {
                        val nowMs = System.currentTimeMillis()
                        val summary = buildCurrentBackupSummary()
                        val sig = computeDomainSignature()
                        driveBackupStore?.updateBackupMetadata(
                            fileId = meta.id,
                            timestampMs = nowMs,
                            summary = summary,
                            email = resolvedEmail,
                            backedUpSignature = sig
                        )
                        _driveState.update { state ->
                            state.copy(
                                isConnected = true,
                                oauthConnected = true,
                                connectedEmail = resolvedEmail.ifBlank { state.connectedEmail },
                                driveFileId = meta.id,
                                lastBackupAtMs = nowMs,
                                lastBackupSummary = summary,
                                isSyncing = false,
                                needsReauth = false
                            )
                        }
                        syncPersistedDriveConfigToCloud()
                        showMessage("Google Drive connected & backup data restored")
                        return@launch
                    }
                }
            } else if (existingMeta == null && !isLocalDataEmpty()) {
                val jsonPayload = buildFullBackupJson()
                val summaryText = buildCurrentBackupSummary()
                val uploadRes = withContext(Dispatchers.IO) {
                    GoogleDriveBackupClient.uploadFullBackup(
                        accessToken = activeToken,
                        knownFileId = _driveState.value.driveFileId.takeIf { it.isNotBlank() },
                        jsonPayload = jsonPayload
                    )
                }
                uploadRes.onSuccess { meta ->
                    val nowMs = System.currentTimeMillis()
                    val sig = computeDomainSignature()
                    driveBackupStore?.updateBackupMetadata(
                        fileId = meta.id,
                        timestampMs = nowMs,
                        summary = summaryText,
                        email = resolvedEmail,
                        backedUpSignature = sig
                    )
                    _driveState.update { state ->
                        state.copy(
                            isConnected = true,
                            oauthConnected = true,
                            connectedEmail = resolvedEmail.ifBlank { state.connectedEmail },
                            driveFileId = meta.id,
                            lastBackupAtMs = nowMs,
                            lastBackupSummary = summaryText,
                            isSyncing = false,
                            needsReauth = false
                        )
                    }
                    syncPersistedDriveConfigToCloud()
                    val emailText = if (resolvedEmail.isNotBlank()) " ($resolvedEmail)" else ""
                    if (!silent) {
                        showMessage("Google Drive connected & initial backup saved$emailText")
                    }
                    return@launch
                }
            }

            _driveState.update { it.copy(isSyncing = false, needsReauth = false) }
            syncPersistedDriveConfigToCloud()
            if (hasPendingDriveBackup() && _driveState.value.autoBackupEnabled) {
                maybeQueuePendingAutoBackup()
            }
            if (!silent) {
                val emailText = if (resolvedEmail.isNotBlank()) " ($resolvedEmail)" else ""
                showMessage("Google Drive connected$emailText")
            }
        }
    }

    fun restoreFromDriveIfLocalEmpty(
        accessToken: String,
        hintEmail: String = "",
        onUnauthorized: suspend () -> Unit = {},
        onRefreshTokenAfter401: (suspend (String) -> com.example.data.DriveTokenResult)? = null
    ) {
        if (!isAdminSession || attemptedAutoRestoreFromDrive || !isLocalDataEmpty()) return
        attemptedAutoRestoreFromDrive = true
        viewModelScope.launch {
            _driveState.update { it.copy(isSyncing = true) }
            val knownFileId = _driveState.value.driveFileId.takeIf { it.isNotBlank() }
            var activeToken = accessToken
            var email = _driveState.value.connectedEmail.ifBlank { hintEmail.trim() }
            var downloadRes = withContext(Dispatchers.IO) {
                if (email.isBlank()) {
                    email = GoogleDriveBackupClient.fetchUserEmail(activeToken).orEmpty().ifBlank { hintEmail.trim() }
                }
                GoogleDriveBackupClient.downloadFullBackup(activeToken, knownFileId)
            }
            if (downloadRes.exceptionOrNull() is DriveUnauthorizedException) {
                onUnauthorized()
                val retryToken = resolveRefreshedToken(
                    resolvedEmail = email,
                    onRefreshTokenAfter401 = onRefreshTokenAfter401,
                    silent = true,
                    onNeedsConsent = null
                )
                if (retryToken != null) {
                    activeToken = retryToken
                    downloadRes = withContext(Dispatchers.IO) {
                        GoogleDriveBackupClient.downloadFullBackup(activeToken, knownFileId)
                    }
                }
            }
            downloadRes.onSuccess { (meta, jsonPayload) ->
                if (!isLocalDataEmpty()) {
                    _driveState.update { it.copy(isSyncing = false, needsReauth = false) }
                    return@onSuccess
                }
                val restoredOk = restoreFromJson(jsonPayload, triggerAutoBackup = false)
                if (restoredOk) {
                    val nowMs = System.currentTimeMillis()
                    val summary = buildCurrentBackupSummary()
                    val sig = computeDomainSignature()
                    driveBackupStore?.updateBackupMetadata(
                        fileId = meta.id,
                        timestampMs = nowMs,
                        summary = summary,
                        email = email,
                        backedUpSignature = sig
                    )
                    _driveState.update { state ->
                        state.copy(
                            isConnected = true,
                            oauthConnected = true,
                            connectedEmail = email.ifBlank { state.connectedEmail },
                            driveFileId = meta.id,
                            lastBackupAtMs = nowMs,
                            lastBackupSummary = summary,
                            isSyncing = false,
                            needsReauth = false
                        )
                    }
                    syncPersistedDriveConfigToCloud()
                } else {
                    _driveState.update { it.copy(isSyncing = false, needsReauth = false) }
                }
            }.onFailure { err ->
                if (err is DriveUnauthorizedException) {
                    onUnauthorized()
                    _driveState.update { it.copy(isSyncing = false, needsReauth = true) }
                } else {
                    _driveState.update { it.copy(isSyncing = false) }
                }
            }
        }
    }

    fun backupAllToGoogleDrive(
        accessToken: String,
        silent: Boolean = false,
        hintEmail: String = "",
        onUnauthorized: suspend () -> Unit = {},
        onRefreshTokenAfter401: (suspend (String) -> com.example.data.DriveTokenResult)? = null,
        onNeedsConsent: ((android.content.Intent, String) -> Unit)? = null
    ) {
        if (!isAdminSession) return
        val knownFileId = _driveState.value.driveFileId.takeIf { it.isNotBlank() }
        if (silent && isLocalDataEmpty() && (knownFileId != null || _driveState.value.lastBackupAtMs > 0L)) {
            // Never silently overwrite an existing Drive backup with empty local state
            return
        }
        val jsonPayload = buildFullBackupJson()
        val summaryText = buildCurrentBackupSummary()
        val sigAtBackup = computeDomainSignature()

        _driveState.update { it.copy(isSyncing = true) }
        DriveBackupCoordinator.runSerialized {
            var activeToken = accessToken
            var email = if (_driveState.value.connectedEmail.isBlank()) {
                hintEmail.trim()
            } else {
                _driveState.value.connectedEmail
            }
            var uploadRes = withContext(Dispatchers.IO) {
                if (email.isBlank()) {
                    email = GoogleDriveBackupClient.fetchUserEmail(activeToken).orEmpty()
                        .ifBlank { hintEmail.trim() }
                }
                GoogleDriveBackupClient.uploadFullBackup(
                    accessToken = activeToken,
                    knownFileId = knownFileId,
                    jsonPayload = jsonPayload
                )
            }
            if (uploadRes.exceptionOrNull() is DriveUnauthorizedException) {
                onUnauthorized()
                val retryToken = resolveRefreshedToken(
                    resolvedEmail = email,
                    onRefreshTokenAfter401 = onRefreshTokenAfter401,
                    silent = silent,
                    onNeedsConsent = onNeedsConsent
                )
                if (retryToken != null) {
                    activeToken = retryToken
                    uploadRes = withContext(Dispatchers.IO) {
                        GoogleDriveBackupClient.uploadFullBackup(
                            accessToken = activeToken,
                            knownFileId = knownFileId,
                            jsonPayload = jsonPayload
                        )
                    }
                } else {
                    _driveState.update { it.copy(isSyncing = false) }
                    return@runSerialized
                }
            }
            uploadRes.onSuccess { meta ->
                val nowMs = System.currentTimeMillis()
                driveBackupStore?.updateBackupMetadata(
                    fileId = meta.id,
                    timestampMs = nowMs,
                    summary = summaryText,
                    email = email,
                    backedUpSignature = sigAtBackup
                )
                _driveState.update { state ->
                    state.copy(
                        isConnected = true,
                        oauthConnected = true,
                        connectedEmail = email.ifBlank { state.connectedEmail },
                        driveFileId = meta.id,
                        lastBackupAtMs = nowMs,
                        lastBackupSummary = summaryText,
                        isSyncing = false,
                        needsReauth = false
                    )
                }
                syncPersistedDriveConfigToCloud()
                if (!silent) {
                    showMessage("All data backed up to Google Drive")
                }
            }.onFailure { err ->
                if (err is DriveUnauthorizedException) {
                    onUnauthorized()
                    _driveState.update { it.copy(isSyncing = false, needsReauth = true) }
                } else {
                    _driveState.update { it.copy(isSyncing = false) }
                }
                if (!silent) {
                    showMessage(err.localizedMessage ?: "Google Drive backup failed")
                }
            }
        }
    }

    fun restoreAllFromGoogleDrive(
        accessToken: String,
        hintEmail: String = "",
        onUnauthorized: suspend () -> Unit = {},
        onRefreshTokenAfter401: (suspend (String) -> com.example.data.DriveTokenResult)? = null,
        onNeedsConsent: ((android.content.Intent, String) -> Unit)? = null
    ) {
        if (!isAdminSession) return
        viewModelScope.launch {
            _driveState.update { it.copy(isSyncing = true) }
            val knownFileId = _driveState.value.driveFileId.takeIf { it.isNotBlank() }
            var activeToken = accessToken
            var email = if (_driveState.value.connectedEmail.isBlank()) {
                hintEmail.trim()
            } else {
                _driveState.value.connectedEmail
            }
            var downloadRes = withContext(Dispatchers.IO) {
                if (email.isBlank()) {
                    email = GoogleDriveBackupClient.fetchUserEmail(activeToken).orEmpty()
                        .ifBlank { hintEmail.trim() }
                }
                GoogleDriveBackupClient.downloadFullBackup(
                    accessToken = activeToken,
                    knownFileId = knownFileId
                )
            }
            if (downloadRes.exceptionOrNull() is DriveUnauthorizedException) {
                onUnauthorized()
                val retryToken = resolveRefreshedToken(
                    resolvedEmail = email,
                    onRefreshTokenAfter401 = onRefreshTokenAfter401,
                    silent = false,
                    onNeedsConsent = onNeedsConsent
                )
                if (retryToken != null) {
                    activeToken = retryToken
                    downloadRes = withContext(Dispatchers.IO) {
                        GoogleDriveBackupClient.downloadFullBackup(
                            accessToken = activeToken,
                            knownFileId = knownFileId
                        )
                    }
                } else {
                    _driveState.update { it.copy(isSyncing = false) }
                    return@launch
                }
            }
            downloadRes.onSuccess { (meta, jsonPayload) ->
                val restoredOk = restoreFromJson(jsonPayload, triggerAutoBackup = false)
                if (restoredOk) {
                    val nowMs = System.currentTimeMillis()
                    val summary = buildCurrentBackupSummary()
                    val sig = computeDomainSignature()
                    driveBackupStore?.updateBackupMetadata(
                        fileId = meta.id,
                        timestampMs = nowMs,
                        summary = summary,
                        email = email,
                        backedUpSignature = sig
                    )
                    _driveState.update { state ->
                        state.copy(
                            isConnected = true,
                            oauthConnected = true,
                            connectedEmail = email.ifBlank { state.connectedEmail },
                            driveFileId = meta.id,
                            lastBackupAtMs = nowMs,
                            lastBackupSummary = summary,
                            isSyncing = false,
                            needsReauth = false
                        )
                    }
                    syncPersistedDriveConfigToCloud()
                } else {
                    _driveState.update { it.copy(isSyncing = false, needsReauth = false) }
                }
            }.onFailure { err ->
                if (err is DriveUnauthorizedException) {
                    onUnauthorized()
                    _driveState.update { it.copy(isSyncing = false, needsReauth = true) }
                } else {
                    _driveState.update { it.copy(isSyncing = false) }
                }
                showMessage(err.localizedMessage ?: "Failed to restore from Google Drive")
            }
        }
    }

    private suspend fun resolveRefreshedToken(
        resolvedEmail: String,
        onRefreshTokenAfter401: (suspend (String) -> com.example.data.DriveTokenResult)?,
        silent: Boolean,
        onNeedsConsent: ((android.content.Intent, String) -> Unit)?
    ): String? {
        val refresher = onRefreshTokenAfter401 ?: return null
        return when (val refreshed = refresher(resolvedEmail)) {
            is com.example.data.DriveTokenResult.Success -> {
                _driveState.update { it.copy(needsReauth = false) }
                refreshed.accessToken
            }
            is com.example.data.DriveTokenResult.NeedsConsent -> {
                _driveState.update { it.copy(needsReauth = true) }
                if (!silent) {
                    onNeedsConsent?.invoke(refreshed.intent, refreshed.accountEmail)
                }
                null
            }
            is com.example.data.DriveTokenResult.Failure -> {
                if (!silent) {
                    showMessage(refreshed.message)
                }
                null
            }
        }
    }

    private fun buildCurrentBackupSummary(): String {
        val currentTx = localStore.loadAll()
        val currentTaka = takaJomaStore?.loadAll() ?: _takaJomaList.value
        val currentSales = monthlySalesStore?.loadAll() ?: _monthlySales.value
        val currentMembers = memberStore.loadAll()
        return listOf(
            "${currentTx.size} transactions",
            "${currentMembers.size} members",
            "${currentTaka.size} deposits",
            "${currentSales.size} sales"
        ).joinToString(" • ")
    }

    fun connectAndBackupSafUri(
        context: Context,
        uri: Uri,
        emailHint: String = ""
    ) {
        if (!isAdminSession) return
        val appContext = context.applicationContext
        cachedAppContext = appContext
        val uriString = uri.toString()
        viewModelScope.launch {
            _driveState.update { it.copy(isSyncing = true) }
            val perm = withContext(Dispatchers.IO) {
                GoogleDriveBackupClient.persistSafPermissionWithDetails(appContext, uri)
            }
            val displayName = withContext(Dispatchers.IO) {
                GoogleDriveBackupClient.resolveSafDisplayName(appContext, uri)
            }

            // If linking an existing Drive file that already holds saved entries while local storage is empty,
            // restore those entries first so we never overwrite them with an empty snapshot.
            if (isLocalDataEmpty()) {
                val existingRead = withContext(Dispatchers.IO) {
                    GoogleDriveBackupClient.readJsonFromSafUri(appContext, uriString)
                }
                existingRead.onSuccess { (_, existingJson) ->
                    val parsedExisting = BackupExporter.parseFullAppBackupJson(existingJson).getOrNull()
                    val existingHasData = parsedExisting != null && (
                        parsedExisting.transactions.isNotEmpty() ||
                            parsedExisting.members.isNotEmpty() ||
                            parsedExisting.memberTakaJoma.isNotEmpty() ||
                            parsedExisting.monthlySales.isNotEmpty()
                        )
                    if (existingHasData) {
                        restoreFromJson(existingJson, triggerAutoBackup = false)
                    }
                }
            }

            driveBackupStore?.saveSafDocument(
                uriString = uriString,
                displayName = displayName,
                email = emailHint
            )
            _driveState.update { state ->
                state.copy(
                    isConnected = true,
                    safDocumentUri = uriString,
                    safDisplayName = displayName,
                    connectedEmail = state.connectedEmail.ifBlank { emailHint.trim() },
                    needsReauth = !perm.canWrite
                )
            }
            backupAllToSafUri(
                context = appContext,
                uriString = uriString,
                silent = false,
                emailHint = emailHint
            )
        }
    }

    private fun handleTrashedSafUri(appContext: Context, uriString: String) {
        GoogleDriveBackupClient.releaseSafPermission(appContext, uriString)
        driveBackupStore?.clearSafDocument()
        driveBackupStore?.markBackupPending()
        _driveState.update { state ->
            val clearingCurrent = state.safDocumentUri.isBlank() || state.safDocumentUri == uriString
            if (!clearingCurrent) {
                state.copy(isSyncing = false)
            } else {
                state.copy(
                    isConnected = state.oauthConnected,
                    safDocumentUri = "",
                    safDisplayName = "",
                    isSyncing = false,
                    needsReauth = state.oauthConnected && state.needsReauth
                )
            }
        }
    }

    fun backupAllToSafUri(
        context: Context,
        uriString: String,
        silent: Boolean = false,
        emailHint: String = "",
        onTrashedSafNeedsRelink: (() -> Unit)? = null
    ) {
        if (!isAdminSession || uriString.isBlank()) return
        val appContext = context.applicationContext
        cachedAppContext = appContext
        if (silent && isLocalDataEmpty() && _driveState.value.lastBackupAtMs > 0L) {
            return
        }

        DriveBackupCoordinator.enqueueSafBackup(
            context = appContext,
            uriString = uriString,
            emailHint = emailHint,
            silent = silent,
            shouldSkipEmptyOverwrite = {
                isLocalDataEmpty() && (driveBackupStore?.loadStatus()?.lastBackupAtMs ?: _driveState.value.lastBackupAtMs) > 0L
            },
            buildPayload = {
                Triple(
                    buildFullBackupJson(),
                    buildCurrentBackupSummary(),
                    computeDomainSignature()
                )
            },
            onStarted = {
                _driveState.update { it.copy(isSyncing = true) }
            },
            onSuccess = { displayName, nowMs, summaryText, _ ->
                _driveState.update { state ->
                    state.copy(
                        isConnected = true,
                        safDocumentUri = uriString,
                        safDisplayName = displayName.ifBlank { state.safDisplayName },
                        connectedEmail = state.connectedEmail.ifBlank { emailHint.trim() },
                        lastBackupAtMs = nowMs,
                        lastBackupSummary = summaryText,
                        isSyncing = false,
                        needsReauth = false
                    )
                }
                syncPersistedDriveConfigToCloud()
                if (!silent) {
                    showMessage("Saved all data to Google Drive file ($displayName)")
                }
            },
            onFailure = { err ->
                if (GoogleDriveBackupClient.isTrashedDocumentError(err)) {
                    handleTrashedSafUri(appContext, uriString)
                    syncPersistedDriveConfigToCloud()
                    if (!silent) {
                        showMessage("Linked Google Drive file was moved to Trash. Please save a new Drive backup file.")
                        if (onTrashedSafNeedsRelink != null) {
                            viewModelScope.launch {
                                onTrashedSafNeedsRelink()
                            }
                        }
                    }
                    return@enqueueSafBackup
                }
                val isPermissionIssue = err is SecurityException ||
                    err.message?.contains("denied", ignoreCase = true) == true ||
                    err.message?.contains("permission", ignoreCase = true) == true ||
                    err.message?.contains("read-only", ignoreCase = true) == true ||
                    err.message?.contains("verify write", ignoreCase = true) == true ||
                    err.message?.contains("empty after saving", ignoreCase = true) == true
                _driveState.update {
                    it.copy(
                        isSyncing = false,
                        needsReauth = it.needsReauth || isPermissionIssue || it.lastBackupAtMs == 0L
                    )
                }
                if (!silent) {
                    showMessage(err.localizedMessage ?: "Backup to Google Drive file failed. Please relink the file.")
                }
            },
            onSkipped = {
                _driveState.update { it.copy(isSyncing = false) }
            }
        )
    }

    fun restoreFromSafIfLocalEmpty(context: Context) {
        if (!isAdminSession || attemptedAutoRestoreFromSaf || !isLocalDataEmpty()) return
        val status = driveBackupStore?.loadStatus() ?: return
        val safUri = status.safDocumentUri.trim()
        if (safUri.isEmpty()) return
        attemptedAutoRestoreFromSaf = true
        val appContext = context.applicationContext
        cachedAppContext = appContext
        viewModelScope.launch {
            _driveState.update { it.copy(isSyncing = true) }
            val readRes = withContext(Dispatchers.IO) {
                GoogleDriveBackupClient.readJsonFromSafUri(appContext, safUri)
            }
            readRes.onSuccess { (displayName, jsonText) ->
                if (!isLocalDataEmpty()) {
                    _driveState.update { it.copy(isSyncing = false, needsReauth = false) }
                    return@onSuccess
                }
                val restoredOk = restoreFromJson(jsonText, triggerAutoBackup = false)
                if (restoredOk) {
                    val nowMs = System.currentTimeMillis()
                    val summary = buildCurrentBackupSummary()
                    val sig = computeDomainSignature()
                    driveBackupStore.updateSafBackupMetadata(
                        uriString = safUri,
                        displayName = displayName,
                        timestampMs = nowMs,
                        summary = summary,
                        email = status.connectedEmail,
                        backedUpSignature = sig
                    )
                    _driveState.update { state ->
                        state.copy(
                            isConnected = true,
                            safDocumentUri = safUri,
                            safDisplayName = displayName.ifBlank { state.safDisplayName },
                            lastBackupAtMs = nowMs,
                            lastBackupSummary = summary,
                            isSyncing = false,
                            needsReauth = false
                        )
                    }
                    syncPersistedDriveConfigToCloud()
                } else {
                    _driveState.update { it.copy(isSyncing = false, needsReauth = false) }
                }
            }.onFailure { err ->
                if (GoogleDriveBackupClient.isTrashedDocumentError(err)) {
                    handleTrashedSafUri(appContext, safUri)
                    syncPersistedDriveConfigToCloud()
                } else {
                    val isPermissionIssue = err is SecurityException ||
                        err.message?.contains("permission", ignoreCase = true) == true ||
                        err.message?.contains("denied", ignoreCase = true) == true
                    _driveState.update {
                        it.copy(
                            isSyncing = false,
                            needsReauth = it.needsReauth || isPermissionIssue
                        )
                    }
                }
            }
        }
    }

    fun restoreAllFromSafUri(
        context: Context,
        uriString: String,
        persistPermission: Boolean = false,
        emailHint: String = ""
    ) {
        if (!isAdminSession || uriString.isBlank()) return
        val appContext = context.applicationContext
        val uri = uriString.toUri()
        viewModelScope.launch {
            _driveState.update { it.copy(isSyncing = true) }
            val perm = if (persistPermission) {
                withContext(Dispatchers.IO) {
                    GoogleDriveBackupClient.persistSafPermissionWithDetails(appContext, uri)
                }
            } else {
                null
            }
            val readRes = withContext(Dispatchers.IO) {
                GoogleDriveBackupClient.readJsonFromSafUri(appContext, uriString)
            }
            readRes.onSuccess { (displayName, jsonText) ->
                val restoredOk = restoreFromJson(jsonText, triggerAutoBackup = false)
                val existingSafUri = _driveState.value.safDocumentUri
                val canWritePickedFile = perm?.canWrite ?: (existingSafUri == uriString)
                val keepSaf = existingSafUri == uriString || (persistPermission && canWritePickedFile)

                if (restoredOk) {
                    val nowMs = System.currentTimeMillis()
                    val summary = buildCurrentBackupSummary()
                    val sig = computeDomainSignature()
                    if (keepSaf) {
                        driveBackupStore?.updateSafBackupMetadata(
                            uriString = uriString,
                            displayName = displayName,
                            timestampMs = nowMs,
                            summary = summary,
                            email = emailHint,
                            backedUpSignature = sig,
                            clearPending = !hasPendingDriveBackup()
                        )
                    }
                    _driveState.update { state ->
                        state.copy(
                            isConnected = state.isConnected || keepSaf,
                            safDocumentUri = if (keepSaf) uriString else state.safDocumentUri,
                            safDisplayName = if (keepSaf) displayName else state.safDisplayName,
                            connectedEmail = state.connectedEmail.ifBlank { emailHint.trim() },
                            lastBackupAtMs = if (keepSaf) nowMs else state.lastBackupAtMs,
                            lastBackupSummary = if (keepSaf) summary else state.lastBackupSummary,
                            isSyncing = false,
                            needsReauth = if (keepSaf) false else state.needsReauth
                        )
                    }
                    if (keepSaf) {
                        syncPersistedDriveConfigToCloud()
                    } else if (persistPermission && !canWritePickedFile && existingSafUri.isBlank()) {
                        showMessage("Data restored! Tap 'Link Google Drive File' once so new entries auto-save to Drive.")
                    }
                } else {
                    _driveState.update { state ->
                        state.copy(
                            isSyncing = false,
                            isConnected = state.isConnected || keepSaf,
                            safDocumentUri = if (keepSaf) uriString else state.safDocumentUri,
                            safDisplayName = if (keepSaf) displayName else state.safDisplayName
                        )
                    }
                }
            }.onFailure { err ->
                if (GoogleDriveBackupClient.isTrashedDocumentError(err)) {
                    if (uriString == _driveState.value.safDocumentUri) {
                        handleTrashedSafUri(appContext, uriString)
                        syncPersistedDriveConfigToCloud()
                    } else {
                        _driveState.update { it.copy(isSyncing = false) }
                    }
                    showMessage("The selected Google Drive file is in Trash. Please select or link an active backup file.")
                } else {
                    _driveState.update { it.copy(isSyncing = false) }
                    showMessage(err.localizedMessage ?: "Failed to restore from Google Drive file")
                }
            }
        }
    }

    fun setDriveAutoBackup(enabled: Boolean) {
        if (!isAdminSession) return
        driveBackupStore?.setAutoBackupEnabled(enabled)
        _driveState.update { it.copy(autoBackupEnabled = enabled) }
        syncPersistedDriveConfigToCloud()
        showMessage(
            if (enabled) "Automatic Google Drive backup enabled"
            else "Automatic Google Drive backup paused"
        )
    }

    fun disconnectGoogleDrive(context: Context? = null) {
        if (!isAdminSession) return
        val existingSafUri = _driveState.value.safDocumentUri
        if (context != null && existingSafUri.isNotBlank()) {
            GoogleDriveBackupClient.releaseSafPermission(context, existingSafUri)
        }
        driveBackupStore?.disconnect()
        _driveState.update {
            DriveUiState(
                isConnected = false,
                connectedEmail = "",
                driveFileId = "",
                lastBackupAtMs = 0L,
                lastBackupSummary = "",
                autoBackupEnabled = true,
                isSyncing = false,
                oauthConnected = false,
                safDocumentUri = "",
                safDisplayName = ""
            )
        }
        syncPersistedDriveConfigToCloud()
        showMessage("Google Drive account disconnected")
    }

    private fun syncPersistedDriveConfigToCloud() {
        val status = driveBackupStore?.loadStatus() ?: _driveState.value.let {
            GoogleDriveBackupStatus(
                isConnected = it.isConnected,
                connectedEmail = it.connectedEmail,
                driveFileId = it.driveFileId,
                lastBackupAtMs = it.lastBackupAtMs,
                lastBackupSummary = it.lastBackupSummary,
                autoBackupEnabled = it.autoBackupEnabled,
                oauthConnected = it.oauthConnected,
                safDocumentUri = it.safDocumentUri,
                safDisplayName = it.safDisplayName
            )
        }
        cloudSyncPrefs?.markPendingUpsert(
            CloudAutoSyncRepository.COL_APP_CONFIG,
            CloudAutoSyncRepository.DOC_DRIVE_BACKUP
        )
        pushCloudMutation {
            syncDriveBackupConfig(status)
        }
    }

    fun saveMember(
        editingId: String?,
        name: String,
        designation: String,
        phone: String,
        depot: String,
        isActive: Boolean,
        email: String = "",
        address: String = "",
        joiningDate: String = "",
        code: String = "",
        area: String = "",
        memberCategory: String = Member.CATEGORY_SALES,
        onComplete: (Boolean) -> Unit
    ) {
        if (_controls.value.isSaving) return
        if (!isAdminSession) {
            val msg = "Only Admin can manage members."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            onComplete(false)
            return
        }
        _controls.update { it.copy(isSaving = true, lastSaveError = null) }
        val cleanName = name.trim().replace(Regex("\\s+"), " ")
        val cleanDesignation = designation.trim()
        val cleanPhone = phone.trim()
        val cleanDepot = depot.trim()
        val cleanEmail = email.trim()
        val cleanAddress = address.trim()
        val cleanJoiningDate = joiningDate.trim()
        val cleanCode = code.trim().replace(Regex("\\s+"), " ")
        val cleanArea = area.trim()
        val cleanCategory = Member.normalizeCategory(memberCategory)
        if (cleanCode.isEmpty()) {
            val msg = "Please enter a member code"
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }
        if (cleanCode.length > 50) {
            val msg = "Member code must be 50 characters or fewer."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }
        if (cleanName.isEmpty()) {
            val msg = "Please enter the member name"
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }

        val conflictsAdmin = cleanCode.equals(reservedAdminLoginId.trim(), ignoreCase = true) ||
            cleanCode.equals(AppLockCredentialStore.DEFAULT_LOGIN_ID, ignoreCase = true)
        if (conflictsAdmin) {
            val msg = "An account already exists with this Code (Login ID). Please use a different code."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }

        val targetId = editingId ?: UUID.randomUUID().toString()
        val syncDocId = CloudAutoSyncRepository.sanitizeId(targetId)
        val wasAlreadyPending = cloudSyncPrefs?.getPendingUpserts(CloudAutoSyncRepository.COL_MEMBERS)
            ?.contains(syncDocId) == true
        cloudSyncPrefs?.markPendingUpsert(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)

        var validationFailureMessage: String? = null
        var savedMember: Member? = null
        val writeResult = memberStore.updateAtomic { currentMembers ->
            val conflictsMember = currentMembers.any { other ->
                other.id != editingId &&
                    other.code.trim().replace(Regex("\\s+"), " ").equals(cleanCode, ignoreCase = true)
            }
            if (conflictsMember) {
                validationFailureMessage = "An account already exists with this Code (Login ID). Please use a different code."
                return@updateAtomic currentMembers
            }
            if (editingId == null) {
                val defaultHash = PasswordHasher.hashPassword(cleanCode, minLength = 1)
                val created = Member(
                    id = targetId,
                    name = cleanName,
                    designation = cleanDesignation,
                    phone = cleanPhone,
                    depot = cleanDepot,
                    code = cleanCode,
                    area = cleanArea,
                    isActive = isActive,
                    passwordHash = defaultHash,
                    isDefaultPassword = true,
                    email = cleanEmail,
                    address = cleanAddress,
                    joiningDate = cleanJoiningDate.ifBlank { BanglaFormatters.todayIso() },
                    memberCategory = cleanCategory
                )
                savedMember = created
                currentMembers + created
            } else {
                val updatedList = currentMembers.map { existing ->
                    if (existing.id == editingId) {
                        val refreshedHash = if (existing.isDefaultPassword || existing.passwordHash.isBlank()) {
                            PasswordHasher.hashPassword(cleanCode, minLength = 1)
                        } else {
                            existing.passwordHash
                        }
                        existing.copy(
                            name = cleanName,
                            designation = cleanDesignation,
                            phone = cleanPhone,
                            depot = cleanDepot,
                            code = cleanCode,
                            area = cleanArea,
                            isActive = isActive,
                            passwordHash = refreshedHash,
                            email = cleanEmail,
                            address = cleanAddress,
                            joiningDate = cleanJoiningDate,
                            memberCategory = cleanCategory
                        ).also { savedMember = it }
                    } else {
                        existing
                    }
                }
                if (savedMember == null) {
                    validationFailureMessage = "Member record not found."
                    currentMembers
                } else {
                    updatedList
                }
            }
        }

        val failureMsg = validationFailureMessage
        if (failureMsg != null) {
            if (!wasAlreadyPending) {
                cloudSyncPrefs?.clearPendingUpsert(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)
            }
            _controls.update { it.copy(isSaving = false, lastSaveError = failureMsg) }
            showMessage(failureMsg)
            onComplete(false)
            return
        }

        val updated = writeResult.getOrNull()
        val persistedMember = savedMember
        if (writeResult.isFailure || updated == null || persistedMember == null) {
            if (!wasAlreadyPending) {
                cloudSyncPrefs?.clearPendingUpsert(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)
            }
            val msg = "Could not save member to device storage. Please try again."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }

        _members.value = updated
        notifyAdminDataChanged()

        if (activeCloudRepo?.isAutoSyncActive() == true) {
            viewModelScope.launch {
                try {
                    when (val outcome = awaitCloudWrite { upsertMember(persistedMember) }) {
                        CloudWriteOutcome.Confirmed -> {
                            _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                            showMessage(
                                if (editingId == null) {
                                    "$cleanName saved & synced to cloud (Login ID & Password: $cleanCode)"
                                } else {
                                    "$cleanName updated & synced to cloud"
                                }
                            )
                            onComplete(true)
                        }
                        is CloudWriteOutcome.QueuedOffline -> {
                            _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                            showMessage("$cleanName queued offline — waiting for internet to sync")
                            onComplete(true)
                        }
                        is CloudWriteOutcome.Rejected -> {
                            _controls.update { it.copy(isSaving = false, lastSaveError = outcome.message) }
                            showMessage(outcome.message)
                            onComplete(false)
                        }
                        CloudWriteOutcome.NotActive -> {
                            _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                            showMessage(
                                if (editingId == null) {
                                    "$cleanName added successfully (Login ID & Password: $cleanCode)"
                                } else {
                                    "$cleanName updated successfully"
                                }
                            )
                            onComplete(true)
                        }
                    }
                } finally {
                    if (_controls.value.isSaving) {
                        _controls.update { it.copy(isSaving = false) }
                    }
                }
            }
        } else {
            _controls.update { it.copy(isSaving = false, lastSaveError = null) }
            showMessage(
                if (editingId == null) {
                    "$cleanName added successfully (Login ID & Password: $cleanCode)"
                } else {
                    "$cleanName updated successfully"
                }
            )
            onComplete(true)
        }
    }

    fun toggleMemberActive(memberId: String, isActive: Boolean) {
        if (!isAdminSession) return
        val syncDocId = CloudAutoSyncRepository.sanitizeId(memberId)
        val wasAlreadyPending = cloudSyncPrefs?.getPendingUpserts(CloudAutoSyncRepository.COL_MEMBERS)
            ?.contains(syncDocId) == true
        cloudSyncPrefs?.markPendingUpsert(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)

        var target: Member? = null
        val writeResult = memberStore.updateAtomic { currentMembers ->
            currentMembers.map { member ->
                if (member.id == memberId) {
                    member.copy(isActive = isActive).also { target = it }
                } else {
                    member
                }
            }
        }
        val persistedTarget = target
        val updated = writeResult.getOrNull()
        if (writeResult.isFailure || updated == null || persistedTarget == null) {
            if (!wasAlreadyPending) {
                cloudSyncPrefs?.clearPendingUpsert(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)
            }
            if (writeResult.isFailure) {
                showMessage("Could not update member status in device storage.")
            }
            return
        }
        _members.value = updated
        pushCloudMutation { upsertMember(persistedTarget) }
        notifyAdminDataChanged()
    }

    fun resetMemberPassword(memberId: String) {
        if (!isAdminSession) return
        val target = _members.value.firstOrNull { it.id == memberId } ?: memberStore.findById(memberId)
        if (target != null && target.code.isBlank()) {
            showMessage("Please set the member Code before resetting the password")
            return
        }
        val syncDocId = CloudAutoSyncRepository.sanitizeId(memberId)
        val wasAlreadyPending = cloudSyncPrefs?.getPendingUpserts(CloudAutoSyncRepository.COL_MEMBERS)
            ?.contains(syncDocId) == true
        cloudSyncPrefs?.markPendingUpsert(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)

        val resetMember = memberStore.resetMemberPasswordToDefault(memberId)
        if (resetMember == null) {
            if (!wasAlreadyPending) {
                cloudSyncPrefs?.clearPendingUpsert(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)
            }
            showMessage("Could not reset member password.")
            return
        }
        _members.value = memberStore.loadAll()
        pushCloudMutation { upsertMember(resetMember) }
        notifyAdminDataChanged()
        showMessage("${resetMember.name}'s password has been reset to '${resetMember.code}'")
    }

    fun deleteMember(member: Member) {
        if (!isAdminSession) return
        val syncDocId = CloudAutoSyncRepository.sanitizeId(member.id)
        cloudSyncPrefs?.markPendingDelete(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)
        val writeResult = memberStore.updateAtomic { currentMembers ->
            currentMembers.filterNot { it.id == member.id }
        }
        val updated = writeResult.getOrNull()
        if (writeResult.isFailure || updated == null) {
            cloudSyncPrefs?.clearPendingDelete(CloudAutoSyncRepository.COL_MEMBERS, syncDocId)
            showMessage("Could not delete member from device storage.")
            return
        }
        _members.value = updated
        pushCloudMutation { deleteMember(member.id) }
        notifyAdminDataChanged()
        showMessage("Member deleted")
    }

    fun setOnlinePaymentEnabled(enabled: Boolean) {
        if (!isAdminSession) return
        val updated = _onlinePaymentConfig.value.copy(isOnlinePaymentEnabled = enabled)
        if (!onlinePaymentStore.saveVerified(updated)) {
            showMessage("Could not save payment settings.")
            return
        }
        _onlinePaymentConfig.value = updated
        cloudSyncPrefs?.markPendingUpsert(
            CloudAutoSyncRepository.COL_APP_CONFIG,
            CloudAutoSyncRepository.DOC_ONLINE_PAYMENT
        )
        pushCloudMutation { syncOnlinePaymentConfig(updated) }
        notifyAdminDataChanged()
        showMessage(if (enabled) "Online payment enabled" else "Online payment disabled")
    }

    fun togglePaymentAccountEnabled(accountId: String, enabled: Boolean) {
        if (!isAdminSession) return
        val updatedAccounts = _onlinePaymentConfig.value.accounts.map { account ->
            if (account.id == accountId) account.copy(isEnabled = enabled) else account
        }
        val updated = _onlinePaymentConfig.value.copy(accounts = updatedAccounts)
        if (!onlinePaymentStore.saveVerified(updated)) {
            showMessage("Could not update payment method.")
            return
        }
        _onlinePaymentConfig.value = updated
        cloudSyncPrefs?.markPendingUpsert(
            CloudAutoSyncRepository.COL_APP_CONFIG,
            CloudAutoSyncRepository.DOC_ONLINE_PAYMENT
        )
        pushCloudMutation { syncOnlinePaymentConfig(updated) }
        notifyAdminDataChanged()
    }

    fun updatePaymentAccount(
        accountId: String,
        accountNumber: String,
        accountType: String,
        isEnabled: Boolean
    ) {
        if (!isAdminSession) return
        val updatedAccounts = _onlinePaymentConfig.value.accounts.map { account ->
            if (account.id == accountId) {
                account.copy(
                    accountNumber = accountNumber.trim(),
                    accountType = accountType.trim().ifBlank { account.accountType },
                    isEnabled = isEnabled
                )
            } else {
                account
            }
        }
        val updated = _onlinePaymentConfig.value.copy(accounts = updatedAccounts)
        if (!onlinePaymentStore.saveVerified(updated)) {
            showMessage("Could not save payment account to device storage.")
            return
        }
        _onlinePaymentConfig.value = updated
        cloudSyncPrefs?.markPendingUpsert(
            CloudAutoSyncRepository.COL_APP_CONFIG,
            CloudAutoSyncRepository.DOC_ONLINE_PAYMENT
        )
        pushCloudMutation { syncOnlinePaymentConfig(updated) }
        notifyAdminDataChanged()
        val accountName = updatedAccounts.firstOrNull { it.id == accountId }
            ?.channel?.title?.ifBlank { null } ?: "Payment account"
        showMessage("$accountName saved successfully")
    }

    fun recordOnlinePaymentTransaction(
        channel: PaymentChannel,
        type: TxType,
        amount: Double,
        note: String,
        onComplete: (Boolean) -> Unit
    ) {
        val targetAccount = when (channel) {
            PaymentChannel.BKASH,
            PaymentChannel.NAGAD,
            PaymentChannel.ROCKET -> AccountType.MOBILE_BANK
            PaymentChannel.BANK -> AccountType.BANK
        }
        saveTransaction(
            editingId = null,
            type = type,
            amount = amount,
            category = "Online Payment (${channel.title})",
            note = note.trim().ifBlank { "${channel.title} Payment" },
            date = BanglaFormatters.todayIso(),
            account = targetAccount,
            onComplete = onComplete
        )
    }

    fun submitMemberTakaJoma(
        submissionId: String,
        memberId: String,
        name: String,
        code: String,
        depot: String,
        bankName: String = "",
        amount: Double,
        date: String,
        note: String,
        photoPath: String,
        slipHash: String = "",
        designation: String = "",
        area: String = "",
        onComplete: (Boolean) -> Unit
    ) {
        if (_controls.value.isSaving) return
        val store = takaJomaStore
        if (store == null) {
            val msg = "Deposit storage is unavailable."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            onComplete(false)
            return
        }
        _controls.update { it.copy(isSaving = true, lastSaveError = null) }
        val allMembers = memberStore.loadAll()
        val cleanInputCode = code.trim()
        val loggedInMember = scopedMemberId?.let { id -> allMembers.firstOrNull { it.id == id } }
        val passedMember = memberId
            .takeIf { it.isNotBlank() && it != "admin_manual" }
            ?.let { id -> allMembers.firstOrNull { it.id == id } }
        val matchedByCode = if (cleanInputCode.isNotEmpty()) {
            allMembers.firstOrNull { m ->
                m.code.isNotBlank() && m.code.trim().equals(cleanInputCode, ignoreCase = true)
            }
        } else {
            null
        }
        val effectiveMemberId = when {
            matchedByCode != null -> matchedByCode.id
            isAdminSession -> memberId.ifBlank { "admin_manual" }
            passedMember != null && passedMember.id != scopedMemberId -> passedMember.id
            cleanInputCode.isNotEmpty() &&
                loggedInMember != null &&
                loggedInMember.code.isNotBlank() &&
                !loggedInMember.code.trim().equals(cleanInputCode, ignoreCase = true) -> "admin_manual"
            else -> scopedMemberId ?: memberId.ifBlank { "admin_manual" }
        }
        val storedMember = matchedByCode
            ?: allMembers.firstOrNull { it.id == effectiveMemberId }
        val submittingForDifferentMatchedMember =
            matchedByCode != null && scopedMemberId != null && matchedByCode.id != scopedMemberId
        val submittingForDifferentUnlistedCode =
            matchedByCode == null && effectiveMemberId == "admin_manual" && !isAdminSession

        val cleanName = when {
            submittingForDifferentMatchedMember &&
                (name.isBlank() || name.trim().equals(loggedInMember?.name?.trim(), ignoreCase = true)) -> {
                storedMember?.name.orEmpty().trim()
            }
            submittingForDifferentUnlistedCode &&
                name.trim().equals(loggedInMember?.name?.trim(), ignoreCase = true) -> {
                cleanInputCode
            }
            else -> name.trim().ifEmpty { storedMember?.name.orEmpty().trim() }
        }
        val cleanCode = cleanInputCode.ifEmpty { storedMember?.code.orEmpty().trim() }
        val cleanDepot = if (submittingForDifferentMatchedMember && depot.isBlank()) {
            storedMember?.depot.orEmpty().trim()
        } else {
            depot.trim().ifEmpty { storedMember?.depot.orEmpty().trim() }
        }
        val cleanDesignation = when {
            submittingForDifferentMatchedMember &&
                (designation.isBlank() || designation.trim().equals(loggedInMember?.designation?.trim(), ignoreCase = true)) -> {
                storedMember?.designation.orEmpty().trim()
            }
            submittingForDifferentUnlistedCode &&
                designation.trim().equals(loggedInMember?.designation?.trim(), ignoreCase = true) -> ""
            else -> designation.trim().ifEmpty { storedMember?.designation.orEmpty().trim() }
        }
        val cleanArea = when {
            submittingForDifferentMatchedMember &&
                (area.isBlank() || area.trim().equals(loggedInMember?.area?.trim(), ignoreCase = true)) -> {
                storedMember?.area.orEmpty().trim()
            }
            submittingForDifferentUnlistedCode &&
                area.trim().equals(loggedInMember?.area?.trim(), ignoreCase = true) -> ""
            else -> area.trim().ifEmpty { storedMember?.area.orEmpty().trim() }
        }
        val cleanBank = bankName.trim()
        val cleanPhotoPath = photoPath.trim()
        if (cleanName.isEmpty() || cleanCode.isEmpty() || cleanDepot.isEmpty() || amount <= 0.0) {
            val msg = "Please fill in name, code, depot, and a valid amount"
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }
        val resolvedHash = slipHash.trim().ifBlank {
            if (cleanPhotoPath.isNotBlank()) {
                com.example.data.MemberPhotoStorage.computeFileSha256(cleanPhotoPath)
            } else {
                ""
            }
        }
        val entry = MemberTakaJoma(
            id = submissionId.ifBlank { UUID.randomUUID().toString() },
            memberId = effectiveMemberId,
            name = cleanName,
            code = cleanCode,
            depot = cleanDepot,
            designation = cleanDesignation,
            area = cleanArea,
            bankName = cleanBank,
            amount = amount,
            date = date.trim().ifBlank { BanglaFormatters.todayIso() },
            note = note.trim(),
            photoPath = cleanPhotoPath,
            slipHash = resolvedHash,
            submittedByRole = if (isAdminSession) "ADMIN" else "MEMBER",
            approvalStatus = if (isAdminSession) {
                TakaJomaStatus.APPROVED.wireValue
            } else {
                TakaJomaStatus.PENDING.wireValue
            },
            reviewedAtMs = if (isAdminSession) System.currentTimeMillis() else 0L
        )
        store.tryAddSubmission(entry)
            .onSuccess {
                var linkedTx: HisabTransaction? = null
                if (isAdminSession && entry.resolvedStatus == TakaJomaStatus.APPROVED) {
                    linkedTx = upsertApprovedTakaJomaTransaction(entry, txDate = entry.date)
                }
                _takaJomaList.value = loadScopedTakaJoma()
                cloudSyncPrefs?.markPendingUpsert(
                    CloudAutoSyncRepository.COL_TAKA_JOMA,
                    CloudAutoSyncRepository.sanitizeId(entry.id)
                )
                linkedTx?.let {
                    cloudSyncPrefs?.markPendingUpsert(
                        CloudAutoSyncRepository.COL_TRANSACTIONS,
                        CloudAutoSyncRepository.sanitizeId(it.id)
                    )
                }
                notifyAdminDataChanged()
                val depositLabel = if (cleanBank.isNotBlank()) "$cleanName ($cleanBank)" else cleanName

                if (activeCloudRepo?.isAutoSyncActive() == true) {
                    val txToSync = linkedTx
                    viewModelScope.launch {
                        try {
                            val outcome = awaitCloudWrite {
                                val r1 = upsertTakaJoma(entry)
                                if (r1.isFailure) return@awaitCloudWrite r1
                                if (txToSync != null) {
                                    upsertTransaction(txToSync)
                                } else {
                                    Result.success(Unit)
                                }
                            }
                            when (outcome) {
                                CloudWriteOutcome.Confirmed -> {
                                    _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                    showMessage(
                                        if (isAdminSession) {
                                            "$depositLabel deposit saved & synced to cloud"
                                        } else {
                                            "$depositLabel deposit saved & synced to cloud (awaiting admin approval)"
                                        }
                                    )
                                    onComplete(true)
                                }
                                is CloudWriteOutcome.QueuedOffline -> {
                                    _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                    showMessage("$depositLabel deposit queued offline — waiting for internet to sync")
                                    onComplete(true)
                                }
                                is CloudWriteOutcome.Rejected -> {
                                    _controls.update { it.copy(isSaving = false, lastSaveError = outcome.message) }
                                    showMessage(outcome.message)
                                    onComplete(false)
                                }
                                CloudWriteOutcome.NotActive -> {
                                    _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                    showMessage(
                                        if (isAdminSession) {
                                            "$depositLabel deposit submitted successfully"
                                        } else {
                                            "$depositLabel deposit submitted successfully (awaiting admin approval)"
                                        }
                                    )
                                    onComplete(true)
                                }
                            }
                        } finally {
                            if (_controls.value.isSaving) {
                                _controls.update { it.copy(isSaving = false) }
                            }
                        }
                    }
                } else {
                    _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                    showMessage(
                        if (isAdminSession) {
                            "$depositLabel deposit submitted successfully"
                        } else {
                            "$depositLabel deposit submitted successfully (awaiting admin approval)"
                        }
                    )
                    onComplete(true)
                }
            }
            .onFailure { err ->
                val msg = err.localizedMessage ?: "This slip has already been submitted. Duplicate slips are not allowed."
                _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
                showMessage(msg)
                onComplete(false)
            }
    }

    fun approveMemberTakaJoma(entry: MemberTakaJoma) {
        setMemberTakaJomaStatus(entry, TakaJomaStatus.APPROVED)
    }

    fun rejectMemberTakaJoma(entry: MemberTakaJoma) {
        setMemberTakaJomaStatus(entry, TakaJomaStatus.REJECTED)
    }

    fun setMemberTakaJomaStatus(entry: MemberTakaJoma, status: TakaJomaStatus) {
        if (!isAdminSession) return
        val store = takaJomaStore ?: return
        val updatedSubmissions = store.updateApprovalStatus(entry.id, status)
        val reviewedEntry = updatedSubmissions.firstOrNull { it.id == entry.id }
            ?: entry.copy(approvalStatus = status.wireValue)
        var linkedTx: HisabTransaction? = null
        if (status == TakaJomaStatus.APPROVED) {
            linkedTx = upsertApprovedTakaJomaTransaction(
                entry = reviewedEntry,
                txDate = BanglaFormatters.todayIso()
            )
        } else {
            removeLinkedTakaJomaTransaction(entry.id)
        }
        _takaJomaList.value = loadScopedTakaJoma()
        cloudSyncPrefs?.markPendingUpsert(
            CloudAutoSyncRepository.COL_TAKA_JOMA,
            CloudAutoSyncRepository.sanitizeId(reviewedEntry.id)
        )
        if (linkedTx != null) {
            cloudSyncPrefs?.markPendingUpsert(
                CloudAutoSyncRepository.COL_TRANSACTIONS,
                CloudAutoSyncRepository.sanitizeId(linkedTx.id)
            )
        } else {
            cloudSyncPrefs?.markPendingDelete(
                CloudAutoSyncRepository.COL_TRANSACTIONS,
                CloudAutoSyncRepository.sanitizeId("${TAKA_JOMA_TX_PREFIX}${entry.id}")
            )
        }
        pushCloudMutation {
            upsertTakaJoma(reviewedEntry)
            if (linkedTx != null) {
                upsertTransaction(linkedTx)
            } else {
                deleteTransaction("${TAKA_JOMA_TX_PREFIX}${entry.id}")
            }
        }
        notifyAdminDataChanged()
        val msg = when (status) {
            TakaJomaStatus.APPROVED -> "${entry.name} deposit approved successfully (${BanglaFormatters.formatBdt(entry.amount)} added to ledger)"
            TakaJomaStatus.REJECTED -> "${entry.name} deposit rejected"
            TakaJomaStatus.PENDING -> "${entry.name} deposit marked as pending"
        }
        showMessage(msg)
    }

    fun deleteMemberTakaJoma(entry: MemberTakaJoma) {
        if (!isAdminSession) {
            showMessage("Members are not allowed to delete deposit records")
            return
        }
        val store = takaJomaStore ?: return
        store.deleteSubmission(
            submissionId = entry.id,
            requesterMemberId = null
        )
        removeLinkedTakaJomaTransaction(entry.id)
        _takaJomaList.value = loadScopedTakaJoma()
        cloudSyncPrefs?.markPendingDelete(
            CloudAutoSyncRepository.COL_TAKA_JOMA,
            CloudAutoSyncRepository.sanitizeId(entry.id)
        )
        cloudSyncPrefs?.markPendingDelete(
            CloudAutoSyncRepository.COL_TRANSACTIONS,
            CloudAutoSyncRepository.sanitizeId("${TAKA_JOMA_TX_PREFIX}${entry.id}")
        )
        pushCloudMutation {
            deleteTakaJoma(entry.id)
            deleteTransaction("${TAKA_JOMA_TX_PREFIX}${entry.id}")
        }
        notifyAdminDataChanged()
        showMessage("Deposit record deleted")
    }

    private fun upsertApprovedTakaJomaTransaction(
        entry: MemberTakaJoma,
        txDate: String
    ): HisabTransaction? {
        val txId = "${TAKA_JOMA_TX_PREFIX}${entry.id}"
        val cleanDate = txDate.trim().ifBlank { BanglaFormatters.todayIso() }
        val now = Timestamp.now()
        var createdOrUpdatedTx: HisabTransaction? = null
        val writeResult = localStore.updateAtomic { currentAll ->
            val existingTx = currentAll.firstOrNull { it.id == txId }
            val linkedTx = buildApprovedTakaJomaTransaction(
                entry = entry,
                txDate = cleanDate,
                existingCreatedAt = existingTx?.createdAt,
                now = now
            )
            createdOrUpdatedTx = linkedTx
            listOf(linkedTx) + currentAll.filterNot { it.id == txId }
        }
        val updatedAll = writeResult.getOrNull() ?: return null
        allTransactions = updatedAll
        _transactions.value = filterForOwner(updatedAll)
        return createdOrUpdatedTx
    }

    private fun removeLinkedTakaJomaTransaction(submissionId: String) {
        val txId = "${TAKA_JOMA_TX_PREFIX}$submissionId"
        val writeResult = localStore.updateAtomic { currentAll ->
            if (currentAll.none { it.id == txId }) currentAll else currentAll.filterNot { it.id == txId }
        }
        val updatedAll = writeResult.getOrNull() ?: return
        allTransactions = updatedAll
        _transactions.value = filterForOwner(updatedAll)
    }

    fun uploadMonthlySales(
        yearMonth: String,
        records: List<MonthlySalesRecord>,
        replaceMonth: Boolean,
        onComplete: (Boolean) -> Unit
    ) {
        if (_controls.value.isSaving) return
        if (!isAdminSession) {
            onComplete(false)
            return
        }
        val store = monthlySalesStore
        if (store == null || records.isEmpty()) {
            val msg = "No valid sales records to save."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
            return
        }
        _controls.update { it.copy(isSaving = true, lastSaveError = null) }
        val removedIds = if (replaceMonth) {
            _monthlySales.value.filter { it.yearMonth == yearMonth }.map { it.id }
        } else {
            emptyList()
        }
        store.tryUploadForMonth(
            yearMonth = yearMonth,
            newRecords = records,
            replaceMonth = replaceMonth
        ).onSuccess { updated ->
            _monthlySales.value = updated
            val monthRecords = updated.filter { it.yearMonth == yearMonth }
            removedIds.forEach {
                cloudSyncPrefs?.markPendingDelete(
                    CloudAutoSyncRepository.COL_MONTHLY_SALES,
                    CloudAutoSyncRepository.sanitizeId(it)
                )
            }
            monthRecords.forEach {
                cloudSyncPrefs?.markPendingUpsert(
                    CloudAutoSyncRepository.COL_MONTHLY_SALES,
                    CloudAutoSyncRepository.sanitizeId(it.id)
                )
            }
            notifyAdminDataChanged()
            val monthLabel = BanglaFormatters.formatBanglaMonth(yearMonth)
            val salesLabel = if (records.size == 1) {
                "${records.first().name} ($monthLabel) sales"
            } else {
                "$monthLabel sales (${records.size} records)"
            }

            if (activeCloudRepo?.isAutoSyncActive() == true) {
                viewModelScope.launch {
                    try {
                        val outcome = awaitCloudWrite {
                            for (delId in removedIds) {
                                val r = deleteMonthlySales(delId)
                                if (r.isFailure) return@awaitCloudWrite r
                            }
                            for (rec in monthRecords) {
                                val r = upsertMonthlySales(rec)
                                if (r.isFailure) return@awaitCloudWrite r
                            }
                            Result.success(Unit)
                        }
                        when (outcome) {
                            CloudWriteOutcome.Confirmed -> {
                                _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                showMessage("$salesLabel saved & synced to cloud")
                                onComplete(true)
                            }
                            is CloudWriteOutcome.QueuedOffline -> {
                                _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                showMessage("$salesLabel queued offline — waiting for internet to sync")
                                onComplete(true)
                            }
                            is CloudWriteOutcome.Rejected -> {
                                _controls.update { it.copy(isSaving = false, lastSaveError = outcome.message) }
                                showMessage(outcome.message)
                                onComplete(false)
                            }
                            CloudWriteOutcome.NotActive -> {
                                _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                showMessage("$salesLabel submitted successfully")
                                onComplete(true)
                            }
                        }
                    } finally {
                        if (_controls.value.isSaving) {
                            _controls.update { it.copy(isSaving = false) }
                        }
                    }
                }
            } else {
                _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                showMessage("$salesLabel submitted successfully")
                onComplete(true)
            }
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "Could not save monthly sales to device storage."
            _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
            showMessage(msg)
            onComplete(false)
        }
    }

    fun saveMonthlySalesRecord(
        yearMonth: String,
        editingId: String?,
        code: String,
        name: String,
        tpSales: Double,
        tpPlusVat: Double,
        onComplete: (Boolean) -> Unit
    ) {
        if (_controls.value.isSaving) return
        if (!isAdminSession) {
            onComplete(false)
            return
        }
        val store = monthlySalesStore
        if (store == null) {
            onComplete(false)
            return
        }
        _controls.update { it.copy(isSaving = true, lastSaveError = null) }
        val existing = editingId?.let { id -> _monthlySales.value.firstOrNull { it.id == id } }
        val record = MonthlySalesRecord(
            id = editingId ?: UUID.randomUUID().toString(),
            yearMonth = yearMonth,
            code = code.trim(),
            name = name.trim().ifBlank { code.trim() },
            tpSales = tpSales.coerceAtLeast(0.0),
            tpPlusVat = tpPlusVat.coerceAtLeast(0.0),
            createdAtMs = existing?.createdAtMs ?: System.currentTimeMillis()
        )
        store.tryUpsertRecord(record)
            .onSuccess { updated ->
                _monthlySales.value = updated
                cloudSyncPrefs?.markPendingUpsert(
                    CloudAutoSyncRepository.COL_MONTHLY_SALES,
                    CloudAutoSyncRepository.sanitizeId(record.id)
                )
                notifyAdminDataChanged()

                if (activeCloudRepo?.isAutoSyncActive() == true) {
                    viewModelScope.launch {
                        try {
                            when (val outcome = awaitCloudWrite { upsertMonthlySales(record) }) {
                                CloudWriteOutcome.Confirmed -> {
                                    _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                    showMessage(
                                        if (editingId == null) {
                                            "${record.name} sales saved & synced to cloud"
                                        } else {
                                            "${record.name} sales updated & synced to cloud"
                                        }
                                    )
                                    onComplete(true)
                                }
                                is CloudWriteOutcome.QueuedOffline -> {
                                    _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                    showMessage("${record.name} sales queued offline — waiting for internet to sync")
                                    onComplete(true)
                                }
                                is CloudWriteOutcome.Rejected -> {
                                    _controls.update { it.copy(isSaving = false, lastSaveError = outcome.message) }
                                    showMessage(outcome.message)
                                    onComplete(false)
                                }
                                CloudWriteOutcome.NotActive -> {
                                    _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                                    showMessage(
                                        if (editingId == null) {
                                            "${record.name} sales submitted successfully"
                                        } else {
                                            "${record.name} sales updated successfully"
                                        }
                                    )
                                    onComplete(true)
                                }
                            }
                        } finally {
                            if (_controls.value.isSaving) {
                                _controls.update { it.copy(isSaving = false) }
                            }
                        }
                    }
                } else {
                    _controls.update { it.copy(isSaving = false, lastSaveError = null) }
                    showMessage(
                        if (editingId == null) {
                            "${record.name} sales submitted successfully"
                        } else {
                            "${record.name} sales updated successfully"
                        }
                    )
                    onComplete(true)
                }
            }
            .onFailure { err ->
                val msg = err.localizedMessage ?: "Could not save sales record to device storage."
                _controls.update { it.copy(isSaving = false, lastSaveError = msg) }
                showMessage(msg)
                onComplete(false)
            }
    }

    fun deleteMonthlySalesRecord(recordId: String) {
        if (!isAdminSession) return
        val store = monthlySalesStore ?: return
        val updated = store.deleteRecord(recordId)
        _monthlySales.value = updated
        cloudSyncPrefs?.markPendingDelete(
            CloudAutoSyncRepository.COL_MONTHLY_SALES,
            CloudAutoSyncRepository.sanitizeId(recordId)
        )
        pushCloudMutation { deleteMonthlySales(recordId) }
        notifyAdminDataChanged()
        showMessage("Sales record deleted")
    }

    fun clearMonthlySales(yearMonth: String) {
        if (!isAdminSession) return
        val store = monthlySalesStore ?: return
        val removedIds = _monthlySales.value.filter { it.yearMonth == yearMonth }.map { it.id }
        _monthlySales.value = store.clearMonth(yearMonth)
        removedIds.forEach {
            cloudSyncPrefs?.markPendingDelete(
                CloudAutoSyncRepository.COL_MONTHLY_SALES,
                CloudAutoSyncRepository.sanitizeId(it)
            )
        }
        pushCloudMutation { removedIds.forEach { deleteMonthlySales(it) } }
        notifyAdminDataChanged()
        showMessage("Cleared all sales records for ${BanglaFormatters.formatBanglaMonth(yearMonth)}")
    }

    fun selectAiVoiceOption(option: FemaleAiVoiceOption) {
        if (!isAdminSession) return
        cachedVoiceResult = null
        _aiVoiceState.update {
            it.copy(
                selectedVoice = option,
                hasCachedAudio = false,
                status = if (it.status is AiVoiceStatus.Error) AiVoiceStatus.Idle else it.status
            )
        }
    }

    fun selectAiVoiceScope(scope: AiVoiceScope) {
        if (!isAdminSession) return
        val defaultMemberId = if (scope == AiVoiceScope.SINGLE_MEMBER) {
            _aiVoiceState.value.selectedMemberId ?: _members.value.firstOrNull()?.id
        } else {
            _aiVoiceState.value.selectedMemberId
        }
        _aiVoiceState.update {
            it.copy(
                selectedScope = scope,
                selectedMemberId = defaultMemberId,
                status = if (it.status is AiVoiceStatus.Error) AiVoiceStatus.Idle else it.status
            )
        }
    }

    fun selectAiVoiceMember(memberId: String) {
        if (!isAdminSession) return
        _aiVoiceState.update {
            it.copy(
                selectedMemberId = memberId,
                status = if (it.status is AiVoiceStatus.Error) AiVoiceStatus.Idle else it.status
            )
        }
    }

    fun speakMemberSalesDuesWithAi() {
        if (!isAdminSession) return
        aiVoiceJob?.cancel()
        val currentState = _aiVoiceState.value
        aiVoiceJob = viewModelScope.launch {
            val result = aiVoiceAssistant.generateVoiceReport(
                members = _members.value,
                monthlySales = _monthlySales.value,
                submissions = _takaJomaList.value,
                scope = currentState.selectedScope,
                selectedMemberId = currentState.selectedMemberId,
                voiceOption = currentState.selectedVoice,
                onStatus = { nextStatus ->
                    _aiVoiceState.update { it.copy(status = nextStatus) }
                }
            )
            result.onSuccess { generated ->
                cachedVoiceResult = generated
                _aiVoiceState.update {
                    it.copy(
                        status = AiVoiceStatus.Playing,
                        lastScript = generated.script,
                        hasCachedAudio = true
                    )
                }
                aiVoiceAssistant.playPcmAudio(generated.audioBytes, generated.mimeType)
                _aiVoiceState.update { it.copy(status = AiVoiceStatus.Ready) }
            }.onFailure { err ->
                val message = err.localizedMessage ?: "Could not start voice summary."
                _aiVoiceState.update {
                    it.copy(status = AiVoiceStatus.Error(message))
                }
                showMessage(message)
            }
        }
    }

    fun replayAiVoice() {
        if (!isAdminSession) return
        val cached = cachedVoiceResult ?: run {
            speakMemberSalesDuesWithAi()
            return
        }
        aiVoiceJob?.cancel()
        aiVoiceJob = viewModelScope.launch {
            _aiVoiceState.update { it.copy(status = AiVoiceStatus.Playing) }
            aiVoiceAssistant.playPcmAudio(cached.audioBytes, cached.mimeType)
            _aiVoiceState.update { it.copy(status = AiVoiceStatus.Ready) }
        }
    }

    fun stopAiVoice() {
        aiVoiceJob?.cancel()
        aiVoiceJob = null
        _aiVoiceState.update { state ->
            state.copy(
                status = if (state.hasCachedAudio) AiVoiceStatus.Ready else AiVoiceStatus.Idle
            )
        }
    }

    fun clearAiVoiceError() {
        _aiVoiceState.update { state ->
            if (state.status is AiVoiceStatus.Error) {
                state.copy(status = if (state.hasCachedAudio) AiVoiceStatus.Ready else AiVoiceStatus.Idle)
            } else {
                state
            }
        }
    }

    fun refreshAiCallCenterQueue() {
        if (!isAdminSession) return
        val config = aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig()
        val savedRecords = aiCallCenterPrefs?.loadCallRecordsForCurrentCycle().orEmpty()
        val queue = AiCallCenterEngine.buildDueQueue(
            members = _members.value,
            monthlySales = _monthlySales.value,
            submissions = _takaJomaList.value,
            savedRecords = savedRecords
        )
        applyAiCallCenterSnapshot(config, queue)
    }

    private fun applyAiCallCenterSnapshot(
        config: AiCallScheduleConfig,
        queue: List<AiCallQueueItem>
    ) {
        _aiCallCenterState.update { current ->
            current.copy(
                autoCallMondayEnabled = config.autoCallMondayEnabled,
                enabledDays = config.enabledDays,
                scheduledHour = config.scheduledHour,
                scheduledMinute = config.scheduledMinute,
                autoVoiceGreeting = config.autoVoiceGreeting,
                alsoDialPhoneNumber = config.alsoDialPhoneNumber,
                selectedVoice = config.selectedVoice,
                isMondayToday = AiCallCenterPrefsStore.isDayEnabled(config.enabledDays),
                nextScheduleLabel = AiCallCenterPrefsStore.formatNextScheduleLabel(
                    enabledDays = config.enabledDays,
                    hour = config.scheduledHour,
                    minute = config.scheduledMinute,
                    autoEnabled = config.autoCallMondayEnabled
                ),
                dueQueue = queue
            )
        }
    }

    fun setMondayAutoCallEnabled(enabled: Boolean) {
        if (!isAdminSession) return
        val current = aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig()
        val updatedDays = if (enabled && current.enabledDays.isEmpty()) {
            setOf(AiCallCenterPrefsStore.todayDayOfWeek())
        } else {
            current.enabledDays
        }
        aiCallCenterPrefs?.saveConfig(
            current.copy(
                autoCallMondayEnabled = enabled,
                enabledDays = updatedDays
            )
        )
        if (enabled) {
            aiCallCenterPrefs?.clearRunMarkersForUpdatedSchedule()
        }
        refreshAiCallCenterQueue()
        val daysSummary = AiCallCenterPrefsStore.formatEnabledDaysSummary(updatedDays)
        showMessage(
            if (enabled) "Auto-call enabled ($daysSummary)"
            else "Scheduled AI auto-call paused"
        )
    }

    fun toggleAiCallDay(calendarDay: Int) {
        if (!isAdminSession) return
        val current = aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig()
        val wasEnabled = calendarDay in current.enabledDays
        val updatedDays = if (wasEnabled) {
            current.enabledDays - calendarDay
        } else {
            current.enabledDays + calendarDay
        }
        val nextAutoEnabled = updatedDays.isNotEmpty()
        aiCallCenterPrefs?.saveConfig(
            current.copy(
                autoCallMondayEnabled = nextAutoEnabled,
                enabledDays = updatedDays
            )
        )
        if (!wasEnabled && calendarDay == AiCallCenterPrefsStore.todayDayOfWeek()) {
            aiCallCenterPrefs?.clearRunMarkersForUpdatedSchedule()
        }
        refreshAiCallCenterQueue()
        val dayName = CallScheduleDay.fromCalendarDay(calendarDay)?.fullLabel ?: "Day"
        showMessage(
            if (!wasEnabled) "$dayName auto-call ON (${AiCallCenterPrefsStore.formatTimeSlot(current.scheduledHour, current.scheduledMinute)})"
            else "$dayName auto-call OFF"
        )
    }

    fun setMondayCallHour(hour: Int) {
        setMondayCallTime(hour = hour, minute = 0)
    }

    fun setMondayCallTime(hour: Int, minute: Int) {
        if (!isAdminSession) return
        val current = aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig()
        val cleanHour = hour.coerceIn(0, 23)
        val cleanMinute = minute.coerceIn(0, 59)
        aiCallCenterPrefs?.saveConfig(
            current.copy(
                scheduledHour = cleanHour,
                scheduledMinute = cleanMinute
            )
        )
        aiCallCenterPrefs?.clearRunMarkersForUpdatedSchedule()
        refreshAiCallCenterQueue()
        showMessage("Call time updated to ${AiCallCenterPrefsStore.formatTimeSlot(cleanHour, cleanMinute)}")
    }

    fun setAiCallAutoVoice(enabled: Boolean) {
        if (!isAdminSession) return
        val current = aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig()
        aiCallCenterPrefs?.saveConfig(current.copy(autoVoiceGreeting = enabled))
        refreshAiCallCenterQueue()
    }

    fun setAiCallAlsoDialPhone(enabled: Boolean) {
        if (!isAdminSession) return
        val current = aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig()
        aiCallCenterPrefs?.saveConfig(current.copy(alsoDialPhoneNumber = enabled))
        refreshAiCallCenterQueue()
    }

    fun selectAiCallVoiceOption(option: FemaleAiVoiceOption) {
        if (!isAdminSession) return
        val current = aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig()
        aiCallCenterPrefs?.saveConfig(current.copy(selectedVoice = option))
        refreshAiCallCenterQueue()
    }

    fun maybeAutoStartMondayCallsOnOpen(forceFromNotification: Boolean = false) {
        if (!isAdminSession) return
        if (_aiCallCenterState.value.isCallActive) return
        val shouldStart = if (forceFromNotification) {
            _aiCallCenterState.value.dueQueue.any {
                it.callStatus == AiCallStatus.PENDING || it.callStatus == AiCallStatus.NO_PHONE
            }
        } else {
            aiCallCenterPrefs?.isScheduledMondayAutoStartDue() == true &&
                _aiCallCenterState.value.dueQueue.any {
                    it.callStatus == AiCallStatus.PENDING || it.callStatus == AiCallStatus.NO_PHONE
                }
        }
        if (shouldStart) {
            startMondayAutoCallQueue(autoTriggered = true)
        }
    }

    fun startMondayAutoCallQueue(autoTriggered: Boolean = false) {
        if (!isAdminSession) return
        val queue = _aiCallCenterState.value.dueQueue
        if (queue.isEmpty()) {
            if (!autoTriggered) {
                showMessage("No members currently have pending dues.")
            }
            return
        }

        val pendingBatch = queue.filter {
            it.callStatus == AiCallStatus.PENDING || it.callStatus == AiCallStatus.NO_PHONE
        }
        val targets = when {
            pendingBatch.isNotEmpty() -> pendingBatch
            !autoTriggered -> queue
            else -> emptyList()
        }
        if (targets.isEmpty()) return

        val currentConfig = aiCallCenterPrefs?.loadConfig() ?: AiCallScheduleConfig()
        val slotKey = AiCallCenterPrefsStore.scheduleSlotKey(currentConfig)
        aiCallCenterPrefs?.setLastRunMondayKey(slotKey)
        aiCallCenterPrefs?.setPendingAutoStartMondayKey("")

        val voiceOption = _aiCallCenterState.value.selectedVoice
        val alsoDialSim = _aiCallCenterState.value.alsoDialPhoneNumber

        aiCallVoiceJob?.cancel()
        aiCallVoiceJob = viewModelScope.launch {
            var completedCalls = 0
            _aiCallCenterState.update {
                it.copy(
                    isAutoCallingQueue = true,
                    activeCallTotalCount = targets.size,
                    errorMessage = null
                )
            }

            try {
                for ((index, item) in targets.withIndex()) {
                    aiCallCenterPrefs?.upsertCallRecord(
                        AiCallRecord(
                            memberId = item.memberId,
                            memberName = item.memberName,
                            phone = item.dialNumber,
                            duesAmount = item.duesAmount,
                            status = AiCallStatus.DIALING,
                            updatedAtMs = System.currentTimeMillis(),
                            scriptPreview = item.scriptPreview
                        )
                    )
                    refreshAiCallCenterQueue()

                    _aiCallCenterState.update {
                        it.copy(
                            activeMemberId = item.memberId,
                            activeCallIndex = index + 1,
                            activeCallTotalCount = targets.size,
                            activeCallMemberName = item.memberName,
                            activeCallMemberPhone = item.rawPhone.ifBlank { "Free In-App AI Call" },
                            activeCallDuesAmount = item.duesAmount,
                            activeCallPhaseLabel = "Ringing Free AI Call (${index + 1}/${targets.size})...",
                            isGeneratingVoice = true,
                            isPlayingVoice = false,
                            progressMessage = "Calling ${item.memberName}...",
                            pendingDialNumber = if (alsoDialSim && item.hasCallablePhone) item.dialNumber else null,
                            pendingDialMemberName = if (alsoDialSim && item.hasCallablePhone) item.memberName else null
                        )
                    }

                    aiVoiceAssistant.playCallRingbackTone(pulses = 2)

                    val result = aiCallCenterEngine.generateDueCallAudio(
                        item = item,
                        voiceOption = voiceOption,
                        onProgress = { msg ->
                            _aiCallCenterState.update {
                                it.copy(
                                    progressMessage = msg,
                                    activeCallPhaseLabel = "${voiceOption.agentName} (${voiceOption.genderLabel}) Connecting..."
                                )
                            }
                        }
                    )

                    val generated = result.getOrElse { err ->
                        val fallbackStatus = if (item.hasCallablePhone) AiCallStatus.PENDING else AiCallStatus.NO_PHONE
                        aiCallCenterPrefs?.upsertCallRecord(
                            AiCallRecord(
                                memberId = item.memberId,
                                memberName = item.memberName,
                                phone = item.dialNumber,
                                duesAmount = item.duesAmount,
                                status = fallbackStatus,
                                updatedAtMs = System.currentTimeMillis(),
                                scriptPreview = item.scriptPreview
                            )
                        )
                        refreshAiCallCenterQueue()
                        _aiCallCenterState.update {
                            it.copy(
                                isAutoCallingQueue = false,
                                isGeneratingVoice = false,
                                isPlayingVoice = false,
                                activeCallPhaseLabel = "",
                                progressMessage = "",
                                errorMessage = err.localizedMessage ?: "Free AI call failed."
                            )
                        }
                        return@launch
                    }

                    _aiCallCenterState.update {
                        it.copy(
                            isGeneratingVoice = false,
                            isPlayingVoice = true,
                            activeCallScript = generated.script,
                            activeCallPhaseLabel = "${voiceOption.agentName} (${voiceOption.genderLabel}) Speaking...",
                            progressMessage = "${voiceOption.agentName} (${voiceOption.genderLabel}) speaking to ${item.memberName}..."
                        )
                    }

                    aiVoiceAssistant.playPcmAudio(generated.audioBytes, generated.mimeType)

                    aiCallCenterPrefs?.upsertCallRecord(
                        AiCallRecord(
                            memberId = item.memberId,
                            memberName = item.memberName,
                            phone = item.dialNumber,
                            duesAmount = item.duesAmount,
                            status = AiCallStatus.CALLED,
                            updatedAtMs = System.currentTimeMillis(),
                            scriptPreview = generated.script
                        )
                    )
                    refreshAiCallCenterQueue()
                    completedCalls++

                    if (index < targets.lastIndex) {
                        _aiCallCenterState.update {
                            it.copy(
                                isPlayingVoice = false,
                                activeCallPhaseLabel = "Moving to next due member..."
                            )
                        }
                        delay(800)
                    }
                }

                _aiCallCenterState.update {
                    it.copy(
                        isAutoCallingQueue = false,
                        isGeneratingVoice = false,
                        isPlayingVoice = false,
                        activeMemberId = null,
                        activeCallIndex = 0,
                        activeCallTotalCount = 0,
                        activeCallMemberName = "",
                        activeCallMemberPhone = "",
                        activeCallDuesAmount = 0.0,
                        activeCallPhaseLabel = "",
                        progressMessage = "Completed $completedCalls free ${voiceOption.genderLabel} call(s) successfully."
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            }
        }
    }

    fun startAiCallForMember(memberId: String, dialPhoneExplicitly: Boolean = false) {
        if (!isAdminSession) return
        val item = _aiCallCenterState.value.dueQueue.firstOrNull { it.memberId == memberId } ?: return
        val voiceOption = _aiCallCenterState.value.selectedVoice
        val shouldDialSim = dialPhoneExplicitly || _aiCallCenterState.value.alsoDialPhoneNumber

        if (dialPhoneExplicitly && !item.hasCallablePhone) {
            showMessage("${item.memberName} does not have a valid phone number.")
            return
        }

        aiCallVoiceJob?.cancel()
        aiCallVoiceJob = viewModelScope.launch {
            aiCallCenterPrefs?.upsertCallRecord(
                AiCallRecord(
                    memberId = item.memberId,
                    memberName = item.memberName,
                    phone = item.dialNumber,
                    duesAmount = item.duesAmount,
                    status = AiCallStatus.DIALING,
                    updatedAtMs = System.currentTimeMillis(),
                    scriptPreview = item.scriptPreview
                )
            )
            refreshAiCallCenterQueue()

            _aiCallCenterState.update {
                it.copy(
                    isAutoCallingQueue = true,
                    activeMemberId = item.memberId,
                    activeCallIndex = 1,
                    activeCallTotalCount = 1,
                    activeCallMemberName = item.memberName,
                    activeCallMemberPhone = item.rawPhone.ifBlank { "Free In-App AI Call" },
                    activeCallDuesAmount = item.duesAmount,
                    activeCallPhaseLabel = "Ringing Free AI Call...",
                    isGeneratingVoice = true,
                    isPlayingVoice = false,
                    progressMessage = "Calling ${item.memberName}...",
                    pendingDialNumber = if (shouldDialSim && item.hasCallablePhone) item.dialNumber else null,
                    pendingDialMemberName = if (shouldDialSim && item.hasCallablePhone) item.memberName else null,
                    errorMessage = null
                )
            }

            aiVoiceAssistant.playCallRingbackTone(pulses = 2)

            val result = aiCallCenterEngine.generateDueCallAudio(
                item = item,
                voiceOption = voiceOption,
                onProgress = { msg ->
                    _aiCallCenterState.update {
                        it.copy(
                            progressMessage = msg,
                            activeCallPhaseLabel = "${voiceOption.agentName} (${voiceOption.genderLabel}) Connecting..."
                        )
                    }
                }
            )

            result.onSuccess { generated ->
                _aiCallCenterState.update {
                    it.copy(
                        isGeneratingVoice = false,
                        isPlayingVoice = true,
                        activeCallScript = generated.script,
                        activeCallPhaseLabel = "${voiceOption.agentName} (${voiceOption.genderLabel}) Speaking...",
                        progressMessage = "${voiceOption.agentName} (${voiceOption.genderLabel}) speaking to ${item.memberName}..."
                    )
                }
                aiVoiceAssistant.playPcmAudio(generated.audioBytes, generated.mimeType)
                aiCallCenterPrefs?.upsertCallRecord(
                    AiCallRecord(
                        memberId = item.memberId,
                        memberName = item.memberName,
                        phone = item.dialNumber,
                        duesAmount = item.duesAmount,
                        status = AiCallStatus.CALLED,
                        updatedAtMs = System.currentTimeMillis(),
                        scriptPreview = generated.script
                    )
                )
                refreshAiCallCenterQueue()
                _aiCallCenterState.update {
                    it.copy(
                        isAutoCallingQueue = false,
                        isGeneratingVoice = false,
                        isPlayingVoice = false,
                        activeMemberId = null,
                        activeCallPhaseLabel = "",
                        progressMessage = "Free ${voiceOption.genderLabel} call completed for ${item.memberName}."
                    )
                }
            }.onFailure { err ->
                val fallbackStatus = if (item.hasCallablePhone) AiCallStatus.PENDING else AiCallStatus.NO_PHONE
                aiCallCenterPrefs?.upsertCallRecord(
                    AiCallRecord(
                        memberId = item.memberId,
                        memberName = item.memberName,
                        phone = item.dialNumber,
                        duesAmount = item.duesAmount,
                        status = fallbackStatus,
                        updatedAtMs = System.currentTimeMillis(),
                        scriptPreview = item.scriptPreview
                    )
                )
                refreshAiCallCenterQueue()
                _aiCallCenterState.update {
                    it.copy(
                        isAutoCallingQueue = false,
                        isGeneratingVoice = false,
                        isPlayingVoice = false,
                        activeCallPhaseLabel = "",
                        progressMessage = "",
                        errorMessage = err.localizedMessage ?: "Free AI call voice failed."
                    )
                }
            }
        }
    }

    fun playAiCallScriptOnly(memberId: String) {
        if (!isAdminSession) return
        val item = _aiCallCenterState.value.dueQueue.firstOrNull { it.memberId == memberId } ?: return
        val voiceOption = _aiCallCenterState.value.selectedVoice
        aiCallVoiceJob?.cancel()
        aiCallVoiceJob = viewModelScope.launch {
            _aiCallCenterState.update {
                it.copy(
                    activeMemberId = item.memberId,
                    activeCallMemberName = item.memberName,
                    activeCallMemberPhone = item.rawPhone.ifBlank { "Free AI Voice Preview" },
                    activeCallDuesAmount = item.duesAmount,
                    activeCallPhaseLabel = "${voiceOption.agentName} (${voiceOption.genderLabel}) Preparing...",
                    isGeneratingVoice = true,
                    isPlayingVoice = false,
                    progressMessage = "${voiceOption.agentName} (${voiceOption.genderLabel}) preparing voice for ${item.memberName}...",
                    errorMessage = null
                )
            }
            val result = aiCallCenterEngine.generateDueCallAudio(
                item = item,
                voiceOption = voiceOption,
                onProgress = { msg ->
                    _aiCallCenterState.update { it.copy(progressMessage = msg) }
                }
            )
            result.onSuccess { generated ->
                val existing = aiCallCenterPrefs?.loadCallRecordsForCurrentCycle()?.get(item.memberId)
                aiCallCenterPrefs?.upsertCallRecord(
                    AiCallRecord(
                        memberId = item.memberId,
                        memberName = item.memberName,
                        phone = item.dialNumber,
                        duesAmount = item.duesAmount,
                        status = existing?.status ?: if (item.hasCallablePhone) AiCallStatus.PENDING else AiCallStatus.NO_PHONE,
                        updatedAtMs = System.currentTimeMillis(),
                        scriptPreview = generated.script
                    )
                )
                refreshAiCallCenterQueue()
                _aiCallCenterState.update {
                    it.copy(
                        isGeneratingVoice = false,
                        isPlayingVoice = true,
                        activeCallScript = generated.script,
                        activeCallPhaseLabel = "${voiceOption.agentName} (${voiceOption.genderLabel}) Speaking...",
                        progressMessage = "${voiceOption.agentName} (${voiceOption.genderLabel}) speaking for ${item.memberName}..."
                    )
                }
                aiVoiceAssistant.playPcmAudio(generated.audioBytes, generated.mimeType)
                _aiCallCenterState.update {
                    it.copy(
                        isPlayingVoice = false,
                        activeCallPhaseLabel = "",
                        progressMessage = ""
                    )
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "AI call voice preparation failed."
                _aiCallCenterState.update {
                    it.copy(
                        isGeneratingVoice = false,
                        isPlayingVoice = false,
                        activeCallPhaseLabel = "",
                        progressMessage = "",
                        errorMessage = msg
                    )
                }
            }
        }
    }

    fun markAiCallStatus(memberId: String, status: AiCallStatus) {
        if (!isAdminSession) return
        val item = _aiCallCenterState.value.dueQueue.firstOrNull { it.memberId == memberId } ?: return
        aiCallCenterPrefs?.upsertCallRecord(
            AiCallRecord(
                memberId = item.memberId,
                memberName = item.memberName,
                phone = item.dialNumber,
                duesAmount = item.duesAmount,
                status = status,
                updatedAtMs = System.currentTimeMillis(),
                scriptPreview = item.scriptPreview
            )
        )
        refreshAiCallCenterQueue()
    }

    fun resetMondayCallQueue() {
        if (!isAdminSession) return
        aiCallCenterPrefs?.clearCycleRecords()
        aiCallCenterPrefs?.setLastRunMondayKey("")
        aiCallCenterPrefs?.setPendingAutoStartMondayKey("")
        refreshAiCallCenterQueue()
        showMessage("Call queue reset")
    }

    fun consumePendingDialIntent() {
        _aiCallCenterState.update {
            it.copy(
                pendingDialNumber = null,
                pendingDialMemberName = null
            )
        }
    }

    fun stopAiCallVoice() {
        aiCallVoiceJob?.cancel()
        aiCallVoiceJob = null
        val activeId = _aiCallCenterState.value.activeMemberId
        if (activeId != null) {
            val item = _aiCallCenterState.value.dueQueue.firstOrNull { it.memberId == activeId }
            if (item != null && item.callStatus == AiCallStatus.DIALING) {
                aiCallCenterPrefs?.upsertCallRecord(
                    AiCallRecord(
                        memberId = item.memberId,
                        memberName = item.memberName,
                        phone = item.dialNumber,
                        duesAmount = item.duesAmount,
                        status = if (item.hasCallablePhone) AiCallStatus.PENDING else AiCallStatus.NO_PHONE,
                        updatedAtMs = System.currentTimeMillis(),
                        scriptPreview = item.scriptPreview
                    )
                )
                refreshAiCallCenterQueue()
            }
        }
        _aiCallCenterState.update {
            it.copy(
                isAutoCallingQueue = false,
                isGeneratingVoice = false,
                isPlayingVoice = false,
                activeMemberId = null,
                activeCallIndex = 0,
                activeCallTotalCount = 0,
                activeCallMemberName = "",
                activeCallMemberPhone = "",
                activeCallDuesAmount = 0.0,
                activeCallPhaseLabel = "",
                progressMessage = ""
            )
        }
    }

    fun clearAiCallError() {
        _aiCallCenterState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        syncStateCollectJob?.cancel()
        remoteUpdatesCollectJob?.cancel()
        aiVoiceJob?.cancel()
        aiCallVoiceJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val DEFAULT_ADMIN_OWNER_ID = "local_rafiqul"
        const val TAKA_JOMA_TX_PREFIX = "taka_joma_"
        const val TAKA_JOMA_CATEGORY = "Member Deposit"

        internal fun resolveAccountTypeForBankName(bankName: String): AccountType {
            val cleaned = bankName.trim()
            if (cleaned.isEmpty() ||
                cleaned.contains("Cash", ignoreCase = true) ||
                cleaned.contains("\u0995\u09CD\u09AF\u09BE\u09B6")
            ) {
                return AccountType.CASH
            }
            val isMfs = BangladeshBankDirectory.MOBILE_BANKING_OPTIONS.any { item ->
                cleaned.contains(item.enName, ignoreCase = true) ||
                    cleaned.contains(item.bnName, ignoreCase = true) ||
                    cleaned.contains(item.shortCode, ignoreCase = true)
            } ||
                cleaned.contains("bKash", ignoreCase = true) ||
                cleaned.contains("bikash", ignoreCase = true) ||
                cleaned.contains("Nagad", ignoreCase = true) ||
                cleaned.contains("nogod", ignoreCase = true) ||
                cleaned.contains("Rocket", ignoreCase = true) ||
                cleaned.contains("Upay", ignoreCase = true) ||
                cleaned.contains("Mobile Bank", ignoreCase = true) ||
                cleaned.contains("MFS", ignoreCase = true) ||
                cleaned.contains("\u09AC\u09BF\u0995\u09BE\u09B6") ||
                cleaned.contains("\u09A8\u0997\u09A6")
            return if (isMfs) AccountType.MOBILE_BANK else AccountType.BANK
        }

        internal fun buildApprovedTakaJomaNote(
            entry: MemberTakaJoma,
            approvedDateIso: String
        ): String {
            val identity = if (entry.code.isNotBlank()) {
                "${entry.name} (${entry.code})"
            } else {
                entry.name
            }
            val methodShort = entry.bankName.substringBefore(" (").trim()
            val originalDateTag = if (entry.date.isNotBlank() && entry.date != approvedDateIso) {
                "Submitted: ${BanglaFormatters.formatBanglaDate(entry.date)}"
            } else {
                null
            }
            return listOfNotNull(
                identity.takeIf { it.isNotBlank() },
                methodShort.takeIf { it.isNotBlank() },
                originalDateTag
            ).joinToString(" • ").ifBlank { TAKA_JOMA_CATEGORY }
        }

        internal fun buildApprovedTakaJomaTransaction(
            entry: MemberTakaJoma,
            txDate: String,
            existingCreatedAt: Timestamp? = null,
            now: Timestamp = Timestamp.now()
        ): HisabTransaction {
            val cleanDate = txDate.trim().ifBlank { BanglaFormatters.todayIso() }
            return HisabTransaction(
                id = "${TAKA_JOMA_TX_PREFIX}${entry.id}",
                userId = DEFAULT_ADMIN_OWNER_ID,
                type = TxType.INCOME.wireValue,
                amount = entry.amount.coerceAtLeast(0.0),
                category = TAKA_JOMA_CATEGORY,
                note = buildApprovedTakaJomaNote(entry, cleanDate),
                date = cleanDate,
                account = resolveAccountTypeForBankName(entry.bankName).wireValue,
                createdAt = existingCreatedAt ?: now,
                updatedAt = now
            )
        }
    }
}
