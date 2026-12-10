package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AppLockCredentialStore
import com.example.auth.AppSession
import com.example.data.AiCallCenterPrefsStore
import com.example.data.AiCallRecord
import com.example.data.AiCallScheduleConfig
import com.example.data.AiCallStatus
import com.example.data.CloudAutoSyncRepository
import com.example.data.CloudSyncPrefsStore
import com.example.data.FirestoreErrorCategory
import com.example.data.LocalTransactionStore
import com.example.data.MemberAppLinkStore
import com.example.data.MemberStore
import com.example.data.MemberTakaJomaStore
import com.example.data.MonthlySalesStore
import com.example.data.OnlinePaymentStore
import com.example.data.classifyFirestoreError
import com.example.model.AccountType
import com.example.model.HisabTransaction
import com.example.model.MonthlySalesRecord
import com.example.model.PaymentChannel
import com.example.model.TxType
import com.example.ui.LocalHisabViewModel
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersistenceRepairTest {

    private lateinit var context: Context
    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(mainDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun localTransactionStore_preservesOwnerScopeUpdatedAtAndRecoversFromVault() {
        val store = LocalTransactionStore(context)
        val created = Timestamp(1_760_000_100L, 250_000_000)
        val updated = Timestamp(1_760_000_500L, 500_000_000)

        val items = listOf(
            HisabTransaction(
                id = "tx_admin_1",
                userId = LocalTransactionStore.LOCAL_USER_ID,
                type = TxType.INCOME.wireValue,
                amount = 1500.0,
                category = "Deposit",
                note = "Admin entry",
                date = "2026-11-28",
                account = AccountType.BANK.wireValue,
                createdAt = created,
                updatedAt = updated
            ),
            HisabTransaction(
                id = "tx_member_1",
                userId = "member_m99",
                type = TxType.INCOME.wireValue,
                amount = 900.0,
                category = "Online Payment (bKash)",
                note = "Member bKash",
                date = "2026-11-28",
                account = AccountType.MOBILE_BANK.wireValue,
                createdAt = created,
                updatedAt = updated
            )
        )

        assertTrue(store.saveAllVerified(items))

        val loadedDirect = LocalTransactionStore(context).loadAll()
        assertEquals(2, loadedDirect.size)
        val memberTx = loadedDirect.first { it.id == "tx_member_1" }
        assertEquals("member_m99", memberTx.userId)
        assertEquals(updated.seconds, memberTx.updatedAt?.seconds)
        assertEquals(AccountType.MOBILE_BANK, memberTx.resolvedAccount)

        // Simulate SharedPreferences wipe and confirm automatic recovery from DurableLocalVault
        context.getSharedPreferences("hisab_local_transactions_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val recovered = LocalTransactionStore(context).loadAll()
        assertEquals(2, recovered.size)
        assertEquals("member_m99", recovered.first { it.id == "tx_member_1" }.userId)
        assertEquals(1500.0, recovered.first { it.id == "tx_admin_1" }.amount, 0.001)
    }

    @Test
    fun appLockCredentialStore_andAiCallCenterStore_recoverFromVaultAfterPrefsWipe() {
        val credStore = AppLockCredentialStore(context)
        assertTrue(credStore.login("rangpur", "rangpur"))
        val changed = credStore.changePassword("rangpur", "newPass123", "admin_rafiqul")
        assertTrue(changed.isSuccess)
        credStore.loginAsMember("member_42")

        val aiStore = AiCallCenterPrefsStore(context)
        val customConfig = AiCallScheduleConfig(
            autoCallMondayEnabled = true,
            enabledDays = setOf(Calendar.MONDAY, Calendar.THURSDAY),
            scheduledHour = 14,
            scheduledMinute = 30,
            autoVoiceGreeting = false,
            alsoDialPhoneNumber = true
        )
        aiStore.saveConfig(customConfig)
        val nowMs = System.currentTimeMillis()
        aiStore.upsertCallRecord(
            AiCallRecord(
                memberId = "member_42",
                memberName = "Karim",
                phone = "01711111111",
                duesAmount = 5000.0,
                status = AiCallStatus.CALLED,
                updatedAtMs = nowMs,
                scriptPreview = "Dues reminder"
            ),
            nowMs = nowMs
        )

        // Wipe SharedPreferences for both stores
        context.getSharedPreferences("hisab_app_auth_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context.getSharedPreferences("ai_call_center_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val recoveredCredStore = AppLockCredentialStore(context)
        assertEquals("admin_rafiqul", recoveredCredStore.getLoginId())
        assertTrue(recoveredCredStore.verifyCredentials("admin_rafiqul", "newPass123"))
        assertFalse(recoveredCredStore.isUsingDefaultPassword())
        assertFalse(recoveredCredStore.needsCloudCredentialPush())
        assertEquals(AppSession.MemberUser("member_42"), recoveredCredStore.getActiveSession())

        val recoveredAiStore = AiCallCenterPrefsStore(context)
        val loadedConfig = recoveredAiStore.loadConfig()
        assertEquals(setOf(Calendar.MONDAY, Calendar.THURSDAY), loadedConfig.enabledDays)
        assertEquals(14, loadedConfig.scheduledHour)
        assertEquals(30, loadedConfig.scheduledMinute)
        assertFalse(loadedConfig.autoVoiceGreeting)
        assertTrue(loadedConfig.alsoDialPhoneNumber)

        val loadedRecords = recoveredAiStore.loadCallRecordsForCurrentCycle(nowMs = nowMs)
        assertEquals(AiCallStatus.CALLED, loadedRecords["member_42"]?.status)
        assertEquals(5000.0, loadedRecords["member_42"]?.duesAmount ?: 0.0, 0.001)
    }

    @Test
    fun onlinePaymentStore_defaultsToAdminScopeSharedAcrossInstances() {
        val adminStore = OnlinePaymentStore(context)
        val updated = adminStore.load().copy(
            isOnlinePaymentEnabled = true,
            accounts = adminStore.load().accounts.map {
                if (it.channel == PaymentChannel.BKASH) {
                    it.copy(accountNumber = "01700001111", accountType = "Agent", isEnabled = true)
                } else {
                    it
                }
            }
        )
        assertTrue(adminStore.saveVerified(updated))

        // Member portal also opens OnlinePaymentStore(context) with default ADMIN_SCOPE
        val memberSideRead = OnlinePaymentStore(context).load()
        val bkash = memberSideRead.accounts.first { it.channel == PaymentChannel.BKASH }
        assertEquals("01700001111", bkash.accountNumber)
        assertEquals("Agent", bkash.accountType)
        assertTrue(bkash.isEnabled)
    }

    @Test
    fun localHisabViewModel_persistsAllFormsReportsErrorsAndTracksPendingCloudSync() {
        val localStore = LocalTransactionStore(context)
        val memberStore = MemberStore(context)
        val paymentStore = OnlinePaymentStore(context)
        val takaStore = MemberTakaJomaStore(context)
        val salesStore = MonthlySalesStore(context)
        val syncPrefs = CloudSyncPrefsStore(context)

        val vm = LocalHisabViewModel(
            localStore = localStore,
            memberStore = memberStore,
            onlinePaymentStore = paymentStore,
            takaJomaStore = takaStore,
            monthlySalesStore = salesStore,
            cloudSyncPrefs = syncPrefs
        )

        // 1. Save member & check duplicate code error handling
        var memberSaveOk = false
        vm.saveMember(
            editingId = null,
            name = "Jamal Uddin",
            designation = "MPO",
            phone = "01712345678",
            depot = "Rangpur",
            isActive = true,
            code = "M-101",
            area = "Sadar"
        ) { memberSaveOk = it }
        assertTrue(memberSaveOk)
        assertNull(vm.controls.value.lastSaveError)

        var duplicateCodeOk = true
        vm.saveMember(
            editingId = null,
            name = "Duplicate Person",
            designation = "MPO",
            phone = "",
            depot = "Rangpur",
            isActive = true,
            code = "m-101",
            area = "Pirganj"
        ) { duplicateCodeOk = it }
        assertFalse(duplicateCodeOk)
        assertNotNull(vm.controls.value.lastSaveError)

        val savedMember = vm.members.value.single()
        vm.toggleMemberActive(savedMember.id, false)
        assertFalse(vm.members.value.single().isActive)

        // 2. Record online payments and confirm BKASH/NAGAD -> MOBILE_BANK and BANK -> BANK
        var bkashOk = false
        vm.recordOnlinePaymentTransaction(
            channel = PaymentChannel.BKASH,
            type = TxType.INCOME,
            amount = 2400.0,
            note = "Slip 12"
        ) { bkashOk = it }
        assertTrue(bkashOk)

        var bankOk = false
        vm.recordOnlinePaymentTransaction(
            channel = PaymentChannel.BANK,
            type = TxType.INCOME,
            amount = 6000.0,
            note = "Sonali"
        ) { bankOk = it }
        assertTrue(bankOk)

        // 3. Submit MemberTakaJoma & verify duplicate slip rejection
        var depositOk = false
        vm.submitMemberTakaJoma(
            submissionId = "sub_1",
            memberId = savedMember.id,
            name = savedMember.name,
            code = savedMember.code,
            depot = savedMember.depot,
            bankName = "bKash",
            amount = 3500.0,
            date = "2026-11-28",
            note = "",
            photoPath = "",
            slipHash = "hash_abc_123",
            designation = savedMember.designation,
            area = savedMember.area
        ) { depositOk = it }
        assertTrue(depositOk)

        var dupDepositOk = true
        vm.submitMemberTakaJoma(
            submissionId = "sub_2",
            memberId = savedMember.id,
            name = savedMember.name,
            code = savedMember.code,
            depot = savedMember.depot,
            bankName = "bKash",
            amount = 3500.0,
            date = "2026-11-28",
            note = "",
            photoPath = "",
            slipHash = "hash_abc_123",
            designation = savedMember.designation,
            area = savedMember.area
        ) { dupDepositOk = it }
        assertFalse(dupDepositOk)
        assertNotNull(vm.controls.value.lastSaveError)

        // 4. Upload and save monthly sales
        var uploadOk = false
        vm.uploadMonthlySales(
            yearMonth = "2026-11",
            records = listOf(
                MonthlySalesRecord(
                    id = "s_1",
                    yearMonth = "2026-11",
                    code = "M-101",
                    name = "Jamal Uddin",
                    tpSales = 10000.0,
                    tpPlusVat = 11500.0
                )
            ),
            replaceMonth = true
        ) { uploadOk = it }
        assertTrue(uploadOk)

        // 5. Re-open a fresh ViewModel (simulating app restart) and assert all saved entities exist
        val restartedVm = LocalHisabViewModel(
            localStore = LocalTransactionStore(context),
            memberStore = MemberStore(context),
            onlinePaymentStore = OnlinePaymentStore(context),
            takaJomaStore = MemberTakaJomaStore(context),
            monthlySalesStore = MonthlySalesStore(context),
            cloudSyncPrefs = CloudSyncPrefsStore(context)
        )
        assertEquals(1, restartedVm.members.value.size)
        assertFalse(restartedVm.members.value.single().isActive)
        // 2 online payment tx + 1 auto-approved admin deposit tx = 3
        assertEquals(3, restartedVm.transactions.value.size)
        val bkashTx = restartedVm.transactions.value.first { it.note == "Slip 12" }
        assertEquals(AccountType.MOBILE_BANK, bkashTx.resolvedAccount)
        val bankTx = restartedVm.transactions.value.first { it.note == "Sonali" }
        assertEquals(AccountType.BANK, bankTx.resolvedAccount)
        assertEquals(1, restartedVm.takaJomaList.value.size)
        assertEquals(1, restartedVm.monthlySales.value.size)
        assertTrue(syncPrefs.getPendingMutationCount() > 0)

        // 6. Deleting a transaction persists deletion and queues pending delete
        restartedVm.deleteTransaction(bkashTx)
        assertEquals(2, restartedVm.transactions.value.size)
        assertTrue(
            CloudSyncPrefsStore(context)
                .getPendingDeletes(CloudAutoSyncRepository.COL_TRANSACTIONS)
                .contains(CloudAutoSyncRepository.sanitizeId(bkashTx.id))
        )
    }

    @Test
    fun mergeRemoteAndLocal_preservesUnsyncedLocalEntriesAndRespectsPendingDeletes() {
        val localOnly = HisabTransaction(
            id = "local_unsynced",
            userId = LocalTransactionStore.LOCAL_USER_ID,
            type = TxType.INCOME.wireValue,
            amount = 500.0,
            date = "2026-11-28"
        )
        val pendingDeleteRemote = HisabTransaction(
            id = "deleted_locally",
            userId = LocalTransactionStore.LOCAL_USER_ID,
            type = TxType.EXPENSE.wireValue,
            amount = 200.0,
            date = "2026-11-28"
        )
        val syncedRemote = HisabTransaction(
            id = "synced_1",
            userId = LocalTransactionStore.LOCAL_USER_ID,
            type = TxType.INCOME.wireValue,
            amount = 1000.0,
            date = "2026-11-28"
        )
        val deletedElsewhere = HisabTransaction(
            id = "deleted_remotely",
            userId = LocalTransactionStore.LOCAL_USER_ID,
            type = TxType.INCOME.wireValue,
            amount = 300.0,
            date = "2026-11-28"
        )

        val discovered = mutableListOf<String>()
        val merged = CloudAutoSyncRepository.mergeRemoteAndLocal(
            remote = listOf(syncedRemote, pendingDeleteRemote),
            local = listOf(localOnly, deletedElsewhere),
            idSelector = { CloudAutoSyncRepository.sanitizeId(it.id) },
            pendingUpserts = emptySet(),
            pendingDeletes = setOf("deleted_locally"),
            confirmedServerIds = setOf("synced_1", "deleted_remotely"),
            isFromCache = false,
            onDiscoveredUnsyncedLocalId = { discovered.add(it) }
        )

        val mergedIds = merged.map { it.id }.toSet()
        assertTrue(mergedIds.contains("synced_1"))
        assertTrue(mergedIds.contains("local_unsynced"))
        assertFalse(mergedIds.contains("deleted_locally"))
        assertFalse(mergedIds.contains("deleted_remotely"))
        assertEquals(listOf("local_unsynced"), discovered)

        // When snapshot comes from offline cache, even confirmed entries shouldn't vanish locally
        val cacheMerged = CloudAutoSyncRepository.mergeRemoteAndLocal(
            remote = emptyList(),
            local = listOf(deletedElsewhere),
            idSelector = { CloudAutoSyncRepository.sanitizeId(it.id) },
            pendingUpserts = emptySet(),
            pendingDeletes = emptySet(),
            confirmedServerIds = setOf("deleted_remotely"),
            isFromCache = true
        )
        assertEquals(listOf("deleted_remotely"), cacheMerged.map { it.id })
    }

    @Test
    fun memberListEntry_persistsAcrossPrefsResetVaultRecoveryAndCodeValidation() {
        val localStore = LocalTransactionStore(context)
        val memberStore = MemberStore(context)
        val paymentStore = OnlinePaymentStore(context)
        val syncPrefs = CloudSyncPrefsStore(context)

        val vm = LocalHisabViewModel(
            localStore = localStore,
            memberStore = memberStore,
            onlinePaymentStore = paymentStore,
            cloudSyncPrefs = syncPrefs
        )

        var overlongCodeOk = true
        vm.saveMember(
            editingId = null,
            name = "Test Long Code",
            designation = "MPO",
            phone = "01711002233",
            depot = "Rangpur",
            isActive = true,
            code = "C".repeat(55),
            area = "Sadar"
        ) { overlongCodeOk = it }
        assertFalse(overlongCodeOk)
        assertNotNull(vm.controls.value.lastSaveError)
        assertTrue(vm.members.value.isEmpty())

        var createdOk = false
        vm.saveMember(
            editingId = null,
            name = "Rahim Mia",
            designation = "MPO",
            phone = "01711223344",
            depot = "Rangpur",
            isActive = true,
            email = "rahim@example.com",
            address = "Rangpur Sadar",
            joiningDate = "2026-11-28",
            code = "R-201",
            area = "Pirgacha"
        ) { createdOk = it }
        assertTrue(createdOk)
        val created = vm.members.value.single()
        assertEquals("Rahim Mia", created.name)
        assertEquals("R-201", created.code)
        assertEquals("Pirgacha", created.area)

        var updatedOk = false
        vm.saveMember(
            editingId = created.id,
            name = "Rahim Mia Updated",
            designation = "AM",
            phone = "01811223344",
            depot = "Dinajpur",
            isActive = true,
            email = "rahim2@example.com",
            address = "Dinajpur Town",
            joiningDate = "2026-11-28",
            code = "R-202",
            area = "Birampur"
        ) { updatedOk = it }
        assertTrue(updatedOk)

        // Simulate SharedPreferences wipe or stale empty overwrite while DurableLocalVault holds newer revision
        context.getSharedPreferences("hisab_members_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("members_json", "[]")
            .putLong("members_updated_at", 0L)
            .commit()

        val recoveredList = MemberStore(context).loadAll()
        assertEquals(1, recoveredList.size)
        assertEquals("Rahim Mia Updated", recoveredList.single().name)
        assertEquals("R-202", recoveredList.single().code)
        assertEquals("Birampur", recoveredList.single().area)

        // Restart ViewModel and confirm member stays loaded
        val restartedVm = LocalHisabViewModel(
            localStore = LocalTransactionStore(context),
            memberStore = MemberStore(context),
            onlinePaymentStore = OnlinePaymentStore(context),
            cloudSyncPrefs = CloudSyncPrefsStore(context)
        )
        assertEquals(1, restartedVm.members.value.size)
        assertEquals("Rahim Mia Updated", restartedVm.members.value.single().name)
    }

    @Test
    fun classifyFirestoreError_distinguishesPermissionAuthPreconditionUnavailableNetworkAndValidation() {
        val perm = classifyFirestoreError(
            FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
        )
        assertEquals(FirestoreErrorCategory.PERMISSION_DENIED, perm.category)
        assertEquals("PERMISSION_DENIED", perm.codeLabel)
        assertFalse(perm.isRetryableOffline)

        val unauth = classifyFirestoreError(
            FirebaseFirestoreException("unauthenticated", FirebaseFirestoreException.Code.UNAUTHENTICATED)
        )
        assertEquals(FirestoreErrorCategory.UNAUTHENTICATED, unauth.category)
        assertEquals("UNAUTHENTICATED", unauth.codeLabel)
        assertFalse(unauth.isRetryableOffline)

        val precond = classifyFirestoreError(
            FirebaseFirestoreException("missing index", FirebaseFirestoreException.Code.FAILED_PRECONDITION)
        )
        assertEquals(FirestoreErrorCategory.FAILED_PRECONDITION, precond.category)
        assertEquals("FAILED_PRECONDITION", precond.codeLabel)
        assertFalse(precond.isRetryableOffline)

        val unavail = classifyFirestoreError(
            FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
        )
        assertEquals(FirestoreErrorCategory.UNAVAILABLE, unavail.category)
        assertEquals("UNAVAILABLE", unavail.codeLabel)
        assertTrue(unavail.isRetryableOffline)

        val network = classifyFirestoreError(UnknownHostException("firestore.googleapis.com"))
        assertEquals(FirestoreErrorCategory.NETWORK, network.category)
        assertEquals("NETWORK_ERROR", network.codeLabel)
        assertTrue(network.isRetryableOffline)

        val validation = classifyFirestoreError(IllegalArgumentException("Amount must be positive"))
        assertEquals(FirestoreErrorCategory.VALIDATION, validation.category)
        assertEquals("VALIDATION", validation.codeLabel)
        assertFalse(validation.isRetryableOffline)
    }

    @Test
    fun localTransactionStore_updateAtomic_andCloudSyncPrefsStore_restoreMetadataPersist() {
        val txStore = LocalTransactionStore(context)
        val first = HisabTransaction(
            id = "tx_atomic_1",
            userId = LocalTransactionStore.LOCAL_USER_ID,
            type = TxType.INCOME.wireValue,
            amount = 1000.0,
            category = "Deposit",
            note = "Initial",
            date = "2026-11-28",
            account = AccountType.CASH.wireValue
        )
        val second = HisabTransaction(
            id = "tx_atomic_2",
            userId = LocalTransactionStore.LOCAL_USER_ID,
            type = TxType.EXPENSE.wireValue,
            amount = 250.0,
            category = "Rent",
            note = "Office",
            date = "2026-11-29",
            account = AccountType.BANK.wireValue
        )
        assertTrue(txStore.updateAtomic { it + first }.isSuccess)
        assertTrue(txStore.updateAtomic { it + second }.isSuccess)
        val loaded = LocalTransactionStore(context).loadAll()
        assertEquals(2, loaded.size)
        assertEquals(setOf("tx_atomic_1", "tx_atomic_2"), loaded.map { it.id }.toSet())

        val syncPrefs = CloudSyncPrefsStore(context)
        syncPrefs.setLastRestoredAtMs(1_760_005_000_000L)
        syncPrefs.setLastRestoreSummary("2 ledger, 1 members, 0 deposits, 0 sales")
        val reloadedPrefs = CloudSyncPrefsStore(context)
        assertEquals(1_760_005_000_000L, reloadedPrefs.getLastRestoredAtMs())
        assertEquals("2 ledger, 1 members, 0 deposits, 0 sales", reloadedPrefs.getLastRestoreSummary())
    }

    @Test
    fun cloudSyncPrefsStore_googleSessionPersistsAcrossPrefsLossUntilExplicitSignOut() {
        val syncPrefs = CloudSyncPrefsStore(context)
        syncPrefs.saveSignedInGoogleAccount(
            email = "rafiqul@gmail.com",
            displayName = "Rafiqul Islam",
            uid = "uid_google_1"
        )
        assertTrue(syncPrefs.hasSavedGoogleSession())
        assertFalse(syncPrefs.isExplicitGoogleSignOut())
        assertEquals("rafiqul@gmail.com", syncPrefs.getSavedGoogleEmail())

        // Simulate SharedPreferences reset while DurableLocalVault survives
        context.getSharedPreferences("hisab_cloud_sync_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()

        val recovered = CloudSyncPrefsStore(context)
        assertTrue(recovered.hasSavedGoogleSession())
        assertFalse(recovered.isExplicitGoogleSignOut())
        assertEquals("rafiqul@gmail.com", recovered.getSavedGoogleEmail())
        assertEquals("Rafiqul Islam", recovered.getSavedGoogleName())
        assertEquals("uid_google_1", recovered.getSavedGoogleUid())

        recovered.markExplicitGoogleSignOut()
        assertFalse(recovered.hasSavedGoogleSession())
        assertTrue(recovered.isExplicitGoogleSignOut())
        assertEquals("", recovered.getSavedGoogleEmail())
    }

    @Test
    fun memberAppLinkStore_normalizesHttpSchemeCase_andClassifyErrorIncludesFailingPathHint() {
        assertEquals(
            "https://Example.COM/App",
            MemberAppLinkStore.normalizeHttpScheme("HTTPS://Example.COM/App")
        )
        assertEquals(
            "http://example.com/portal",
            MemberAppLinkStore.normalizeHttpScheme("HTTP://example.com/portal")
        )

        val linkStore = MemberAppLinkStore(context)
        val saved = linkStore.saveDownloadUrl("HTTP://example.com/member-portal")
        assertTrue(saved.isSuccess)
        assertEquals("http://example.com/member-portal", saved.getOrNull())
        assertEquals("http://example.com/member-portal", linkStore.getDownloadUrl())

        val permWithPath = classifyFirestoreError(
            FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED),
            path = "users/u1/appConfig/member_app_link"
        )
        assertEquals(FirestoreErrorCategory.PERMISSION_DENIED, permWithPath.category)
        assertEquals("PERMISSION_DENIED", permWithPath.codeLabel)
        assertTrue(permWithPath.userMessage.contains("PERMISSION_DENIED"))
        assertTrue(permWithPath.userMessage.contains("appConfig/member_app_link"))
    }
}
