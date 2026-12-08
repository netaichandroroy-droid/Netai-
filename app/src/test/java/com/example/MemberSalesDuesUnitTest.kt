package com.example

import com.example.model.Member
import com.example.model.MemberSalesDuesCalculator
import com.example.model.MemberTakaJoma
import com.example.model.MonthlySalesRecord
import com.example.model.TakaJomaStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberSalesDuesUnitTest {

    @Test
    fun takaJomaStatus_fromRaw_handlesPendingApprovedRejectedAndLegacy() {
        assertEquals(TakaJomaStatus.PENDING, TakaJomaStatus.fromRaw("PENDING"))
        assertEquals(TakaJomaStatus.PENDING, TakaJomaStatus.fromRaw("pending"))
        assertEquals(TakaJomaStatus.PENDING, TakaJomaStatus.fromRaw("অপেক্ষমাণ"))
        assertEquals(TakaJomaStatus.REJECTED, TakaJomaStatus.fromRaw("REJECTED"))
        assertEquals(TakaJomaStatus.REJECTED, TakaJomaStatus.fromRaw("বাতিল"))
        assertEquals(TakaJomaStatus.APPROVED, TakaJomaStatus.fromRaw("APPROVED"))
        assertEquals(TakaJomaStatus.APPROVED, TakaJomaStatus.fromRaw(""))
        assertEquals(TakaJomaStatus.APPROVED, TakaJomaStatus.fromRaw(null))
    }

    @Test
    fun calculateForMember_reducesDuesOnlyWhenTakaJomaIsApproved() {
        val member = Member(
            id = "m_1",
            name = "Karim",
            designation = "SR",
            phone = "01711111111",
            depot = "Dhaka",
            code = "C-101",
            salesAmount = 5000.0
        )
        val sales = listOf(
            MonthlySalesRecord(
                id = "s_1",
                yearMonth = "2026-11",
                code = "C-101",
                name = "Karim",
                tpSales = 10000.0,
                tpPlusVat = 15000.0
            )
        )
        val pendingSubmission = MemberTakaJoma(
            id = "tj_1",
            memberId = "m_1",
            name = "Karim",
            code = "C-101",
            depot = "Dhaka",
            amount = 8000.0,
            date = "2026-11-22",
            approvalStatus = TakaJomaStatus.PENDING.wireValue
        )
        val rejectedSubmission = MemberTakaJoma(
            id = "tj_2",
            memberId = "m_1",
            name = "Karim",
            code = "C-101",
            depot = "Dhaka",
            amount = 2000.0,
            date = "2026-11-22",
            approvalStatus = TakaJomaStatus.REJECTED.wireValue
        )

        // Before approval: totalSales = 15000 + 5000 = 20000, dues = 20000, pending = 8000
        val beforeApproval = MemberSalesDuesCalculator.calculateForMember(
            member = member,
            monthlySales = sales,
            submissions = listOf(pendingSubmission, rejectedSubmission)
        )
        assertEquals(20000.0, beforeApproval.totalSales, 0.001)
        assertEquals(0.0, beforeApproval.approvedJoma, 0.001)
        assertEquals(8000.0, beforeApproval.pendingJoma, 0.001)
        assertEquals(20000.0, beforeApproval.dues, 0.001)
        assertEquals(0.0, beforeApproval.advance, 0.001)

        // After Admin approves tj_1: approvedJoma = 8000, dues decreases to 12000
        val approvedSubmission = pendingSubmission.copy(
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        )
        val afterApproval = MemberSalesDuesCalculator.calculateForMember(
            member = member,
            monthlySales = sales,
            submissions = listOf(approvedSubmission, rejectedSubmission)
        )
        assertEquals(8000.0, afterApproval.approvedJoma, 0.001)
        assertEquals(0.0, afterApproval.pendingJoma, 0.001)
        assertEquals(12000.0, afterApproval.dues, 0.001)
        assertEquals(0.0, afterApproval.advance, 0.001)
    }

    @Test
    fun calculateForMember_computesAdvanceWhenApprovedExceedsSales() {
        val member = Member(
            id = "m_2",
            name = "Rahim",
            designation = "SR",
            phone = "01722222222",
            depot = "Bogura",
            code = "B-02",
            salesAmount = 0.0
        )
        val sales = listOf(
            MonthlySalesRecord(
                id = "s_2",
                yearMonth = "2026-11",
                code = "b-02",
                name = "Rahim",
                tpSales = 4000.0,
                tpPlusVat = 4500.0
            )
        )
        val submission = MemberTakaJoma(
            id = "tj_3",
            memberId = "admin_manual",
            name = "Rahim",
            code = "B-02",
            depot = "Bogura",
            amount = 6000.0,
            date = "2026-11-22",
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        )

        val summary = MemberSalesDuesCalculator.calculateForMember(
            member = member,
            monthlySales = sales,
            submissions = listOf(submission)
        )
        assertEquals(4500.0, summary.totalSales, 0.001)
        assertEquals(6000.0, summary.approvedJoma, 0.001)
        assertEquals(0.0, summary.dues, 0.001)
        assertEquals(1500.0, summary.advance, 0.001)
    }

    @Test
    fun buildAllMemberSummaries_includesUnlinkedUploadedSalesAndComputesTotals() {
        val members = listOf(
            Member(
                id = "m_1",
                name = "Karim",
                designation = "SR",
                phone = "017",
                depot = "Dhaka",
                code = "K-01"
            )
        )
        val sales = listOf(
            MonthlySalesRecord(
                id = "s_k",
                yearMonth = "2026-11",
                code = "K-01",
                name = "Karim",
                tpSales = 9000.0,
                tpPlusVat = 10000.0
            ),
            MonthlySalesRecord(
                id = "s_u",
                yearMonth = "2026-11",
                code = "U-99",
                name = "Unlisted Member",
                tpSales = 4000.0,
                tpPlusVat = 5000.0
            )
        )
        val submissions = listOf(
            MemberTakaJoma(
                id = "tj_k",
                memberId = "m_1",
                name = "Karim",
                code = "K-01",
                depot = "Dhaka",
                amount = 4000.0,
                date = "2026-11-22",
                approvalStatus = TakaJomaStatus.APPROVED.wireValue
            )
        )

        val summaries = MemberSalesDuesCalculator.buildAllMemberSummaries(
            members = members,
            monthlySales = sales,
            submissions = submissions
        )
        assertEquals(2, summaries.size)

        val totals = MemberSalesDuesCalculator.calculateTotals(summaries)
        assertEquals(13000.0, totals.totalTpSales, 0.001)
        assertEquals(15000.0, totals.totalSales, 0.001)
        assertEquals(4000.0, totals.totalApprovedJoma, 0.001)
        assertEquals(11000.0, totals.totalDues, 0.001)
    }

    @Test
    fun calculateForMember_usesTpPlusVatAndNeverTpSalesForDues() {
        val member = Member(
            id = "m_vat",
            name = "Sumon",
            designation = "SR",
            phone = "01733333333",
            depot = "Sylhet",
            code = "S-10",
            salesAmount = 0.0
        )
        val sales = listOf(
            MonthlySalesRecord(
                id = "s_vat",
                yearMonth = "2026-11",
                code = "S-10",
                name = "Sumon",
                tpSales = 10000.0,
                tpPlusVat = 11500.0
            )
        )
        val approved = MemberTakaJoma(
            id = "tj_vat",
            memberId = "m_vat",
            name = "Sumon",
            code = "S-10",
            depot = "Sylhet",
            amount = 5000.0,
            date = "2026-11-22",
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        )

        val summary = MemberSalesDuesCalculator.calculateForMember(
            member = member,
            monthlySales = sales,
            submissions = listOf(approved)
        )
        assertEquals(10000.0, summary.uploadedTpSales, 0.001)
        assertEquals(11500.0, summary.uploadedSales, 0.001)
        assertEquals(11500.0, summary.totalSales, 0.001)
        // Must reduce from TP+Vat (11500 - 5000 = 6500), NOT TP sales (10000 - 5000 = 5000)
        assertEquals(6500.0, summary.dues, 0.001)
    }

    @Test
    fun sortMembersByArea_ordersAlphabeticallyByAreaWithBlankAreasLast() {
        val members = listOf(
            Member(id = "1", name = "Zahir", designation = "SR", phone = "01", depot = "D1", area = "Mirpur"),
            Member(id = "2", name = "NoArea", designation = "SR", phone = "02", depot = "D2", area = ""),
            Member(id = "3", name = "Babul", designation = "SR", phone = "03", depot = "D3", area = "agrabad"),
            Member(id = "4", name = "Anis", designation = "SR", phone = "04", depot = "D4", area = "Agrabad"),
            Member(id = "5", name = "Karim", designation = "SR", phone = "05", depot = "D5", area = "Dhanmondi")
        )

        val sorted = MemberSalesDuesCalculator.sortMembersByArea(members)
        assertEquals(listOf("4", "3", "5", "1", "2"), sorted.map { it.id })
    }

    @Test
    fun sortMembersByArea_ordersMpoByAreaWithAmBelowAndAsmRsmByDepotAtBottom() {
        val members = listOf(
            Member(id = "rsm_dhk", name = "Kamal", designation = "RSM", phone = "01", depot = "Dhaka", area = "Mirpur"),
            Member(id = "am_mir", name = "Jamal", designation = "AM", phone = "02", depot = "Dhaka", area = "Mirpur"),
            Member(id = "mpo_m2", name = "Karim", designation = "MPO", phone = "03", depot = "Dhaka", area = "Mirpur"),
            Member(id = "asm_bog", name = "Salam", designation = "ASM", phone = "04", depot = "Bogura", area = "Sadar"),
            Member(id = "mpo_s1", name = "Babul", designation = "Sr. MPO", phone = "05", depot = "Bogura", area = "Sadar"),
            Member(id = "rsm_bog", name = "Tariq", designation = "RSM", phone = "06", depot = "Bogura", area = "Sadar"),
            Member(id = "am_sad", name = "Nabil", designation = "AM", phone = "07", depot = "Bogura", area = "Sadar"),
            Member(id = "mpo_m1", name = "Hasan", designation = "MPO", phone = "08", depot = "Dhaka", area = "Mirpur"),
            Member(id = "asm_dhk", name = "Rahim", designation = "ASM", phone = "09", depot = "Dhaka", area = "Mirpur")
        )

        val sorted = MemberSalesDuesCalculator.sortMembersByArea(members)
        // Top: Area "Mirpur" MPOs (Hasan, Karim) -> AM (Jamal), then Area "Sadar" MPO (Babul) -> AM (Nabil)
        // Bottom ("sobar niche"): Depot "Bogura" ASM (Salam) -> RSM (Tariq), then Depot "Dhaka" ASM (Rahim) -> RSM (Kamal)
        assertEquals(
            listOf(
                "mpo_m1", "mpo_m2", "am_mir",
                "mpo_s1", "am_sad",
                "asm_bog", "rsm_bog",
                "asm_dhk", "rsm_dhk"
            ),
            sorted.map { it.id }
        )
    }

    @Test
    fun buildAllMemberSummaries_doesNotAddPendingSubmissionUntilAdminApproves() {
        val member = Member(
            id = "m_pending",
            name = "Habib",
            designation = "SR",
            phone = "01744444444",
            depot = "Rajshahi",
            code = "H-01",
            area = "Boalia"
        )
        val sales = listOf(
            MonthlySalesRecord(
                id = "s_h1",
                yearMonth = "2026-11",
                code = "H-01",
                name = "Habib",
                tpSales = 8000.0,
                tpPlusVat = 9200.0
            )
        )
        val pending1 = MemberTakaJoma(
            id = "tj_p1",
            memberId = "m_pending",
            name = "Habib",
            code = "H-01",
            depot = "Rajshahi",
            amount = 3000.0,
            date = "2026-11-22",
            submittedByRole = "MEMBER",
            approvalStatus = TakaJomaStatus.PENDING.wireValue
        )
        val pending2 = MemberTakaJoma(
            id = "tj_p2",
            memberId = "m_pending",
            name = "Habib",
            code = "H-01",
            depot = "Rajshahi",
            amount = 2200.0,
            date = "2026-11-22",
            submittedByRole = "MEMBER",
            approvalStatus = TakaJomaStatus.PENDING.wireValue
        )

        // Neither pending entry is added before Admin approves
        val beforeSummaries = MemberSalesDuesCalculator.buildAllMemberSummaries(
            members = listOf(member),
            monthlySales = sales,
            submissions = listOf(pending1, pending2)
        )
        val beforeTotals = MemberSalesDuesCalculator.calculateTotals(beforeSummaries)
        assertEquals(0.0, beforeTotals.totalApprovedJoma, 0.001)
        assertEquals(5200.0, beforeTotals.totalPendingJoma, 0.001)
        assertEquals(9200.0, beforeTotals.totalDues, 0.001)

        // Pending list for Admin Home contains both before approval
        val pendingBefore = listOf(pending1, pending2).filter { it.resolvedStatus == TakaJomaStatus.PENDING }
        assertEquals(listOf("tj_p1", "tj_p2"), pendingBefore.map { it.id })

        // Approve pending1 only -> pending1 is added and removed from Admin Home pending list
        val updatedSubmissions = listOf(
            pending1.copy(approvalStatus = TakaJomaStatus.APPROVED.wireValue),
            pending2
        )
        val afterSummaries = MemberSalesDuesCalculator.buildAllMemberSummaries(
            members = listOf(member),
            monthlySales = sales,
            submissions = updatedSubmissions
        )
        val afterTotals = MemberSalesDuesCalculator.calculateTotals(afterSummaries)
        assertEquals(3000.0, afterTotals.totalApprovedJoma, 0.001)
        assertEquals(2200.0, afterTotals.totalPendingJoma, 0.001)
        assertEquals(6200.0, afterTotals.totalDues, 0.001)

        val pendingAfter = updatedSubmissions.filter { it.resolvedStatus == TakaJomaStatus.PENDING }
        assertEquals(listOf("tj_p2"), pendingAfter.map { it.id })
    }

    @Test
    fun buildApprovedTakaJomaTransaction_createsIncomeForTodayWithCorrectAccount() {
        val cashEntry = MemberTakaJoma(
            id = "tj_cash_1",
            memberId = "m_1",
            name = "Karim",
            code = "C-101",
            depot = "Dhaka",
            bankName = "ক্যাশ (Cash)",
            amount = 4500.0,
            date = "2026-11-22",
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        )
        val bkashEntry = MemberTakaJoma(
            id = "tj_bkash_1",
            memberId = "m_2",
            name = "Rahim",
            code = "R-202",
            depot = "Bogura",
            bankName = "বিকাশ (bKash)",
            amount = 7500.0,
            date = "2026-11-21",
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        )

        val today = "2026-11-22"
        val cashTx = com.example.ui.LocalHisabViewModel.buildApprovedTakaJomaTransaction(
            entry = cashEntry,
            txDate = today
        )
        assertEquals("taka_joma_tj_cash_1", cashTx.id)
        assertEquals(com.example.model.TxType.INCOME, cashTx.resolvedType)
        assertEquals(com.example.model.AccountType.CASH, cashTx.resolvedAccount)
        assertEquals(4500.0, cashTx.amount, 0.001)
        assertEquals(today, cashTx.date)
        assertEquals("Member Deposit", cashTx.category)

        val mobileBankTx = com.example.ui.LocalHisabViewModel.buildApprovedTakaJomaTransaction(
            entry = bkashEntry,
            txDate = today
        )
        assertEquals("taka_joma_tj_bkash_1", mobileBankTx.id)
        assertEquals(com.example.model.TxType.INCOME, mobileBankTx.resolvedType)
        assertEquals(com.example.model.AccountType.MOBILE_BANK, mobileBankTx.resolvedAccount)
        assertEquals(7500.0, mobileBankTx.amount, 0.001)
        assertEquals(today, mobileBankTx.date)

        val sonaliEntry = MemberTakaJoma(
            id = "tj_bank_1",
            memberId = "m1",
            name = "Karim",
            code = "M-101",
            depot = "Dhaka",
            bankName = "Sonali Bank PLC",
            amount = 12000.0,
            date = "2026-11-21",
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        )
        val bankTx = com.example.ui.LocalHisabViewModel.buildApprovedTakaJomaTransaction(
            entry = sonaliEntry,
            txDate = today
        )
        assertEquals(com.example.model.AccountType.BANK, bankTx.resolvedAccount)

        val islamiEntry = MemberTakaJoma(
            id = "tj_bank_2",
            memberId = "m1",
            name = "Karim",
            code = "M-101",
            depot = "Dhaka",
            bankName = "Islami Bank Bangladesh PLC",
            amount = 8000.0,
            date = "2026-11-21",
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        )
        val islamiTx = com.example.ui.LocalHisabViewModel.buildApprovedTakaJomaTransaction(
            entry = islamiEntry,
            txDate = today
        )

        val breakdown = com.example.model.AccountsBreakdownCalculator.build(
            transactions = listOf(cashTx, mobileBankTx, bankTx, islamiTx),
            submissions = listOf(cashEntry, bkashEntry, sonaliEntry, islamiEntry)
        )
        assertEquals(4500.0, breakdown.cashSummary.balance, 0.001)
        assertEquals(7500.0, breakdown.mobileBankSummary.balance, 0.001)
        assertEquals(20000.0, breakdown.bankSummary.balance, 0.001)
        assertEquals(20000.0, breakdown.totalAllBanksOnly, 0.001)
        assertEquals(27500.0, breakdown.totalMobileAndBanks, 0.001)
        assertEquals(32000.0, breakdown.grandTotalBalance, 0.001)
        assertEquals(2, breakdown.bankWiseChannels.size)
        assertEquals(1, breakdown.mobileBankChannels.size)
    }

    @Test
    fun calculateDepositsSalesNetSummary_computesDepositsMinusSalesUsingApprovedOnly() {
        val members = listOf(
            Member(
                id = "m1",
                name = "Karim",
                designation = "SR",
                phone = "01711111111",
                depot = "Dhaka",
                code = "K-01",
                salesAmount = 2500.0
            ),
            Member(
                id = "m2",
                name = "Rahim",
                designation = "SR",
                phone = "01722222222",
                depot = "Bogura",
                code = "R-02",
                salesAmount = 0.0
            )
        )
        val sales = listOf(
            MonthlySalesRecord(
                id = "s1",
                yearMonth = "2026-11",
                code = "K-01",
                name = "Karim",
                tpSales = 9000.0,
                tpPlusVat = 10000.0
            ),
            MonthlySalesRecord(
                id = "s2",
                yearMonth = "2026-11",
                code = "R-02",
                name = "Rahim",
                tpSales = 4500.0,
                tpPlusVat = 5000.0
            )
        )
        val submissions = listOf(
            MemberTakaJoma(
                id = "d1",
                memberId = "m1",
                name = "Karim",
                code = "K-01",
                depot = "Dhaka",
                amount = 12000.0,
                date = "2026-11-22",
                approvalStatus = TakaJomaStatus.APPROVED.wireValue
            ),
            MemberTakaJoma(
                id = "d2",
                memberId = "m2",
                name = "Rahim",
                code = "R-02",
                depot = "Bogura",
                amount = 8000.0,
                date = "2026-11-22",
                approvalStatus = TakaJomaStatus.APPROVED.wireValue
            ),
            MemberTakaJoma(
                id = "d3",
                memberId = "m1",
                name = "Karim",
                code = "K-01",
                depot = "Dhaka",
                amount = 4000.0,
                date = "2026-11-22",
                approvalStatus = TakaJomaStatus.PENDING.wireValue
            ),
            MemberTakaJoma(
                id = "d4",
                memberId = "m2",
                name = "Rahim",
                code = "R-02",
                depot = "Bogura",
                amount = 1500.0,
                date = "2026-11-22",
                approvalStatus = TakaJomaStatus.REJECTED.wireValue
            )
        )

        // Approved deposits = 12000 + 8000 = 20000; total sales = 10000 + 5000 + 2500 = 17500; netBalance = all sales = 17500
        val positiveSummary = MemberSalesDuesCalculator.calculateDepositsSalesNetSummary(
            members = members,
            monthlySales = sales,
            submissions = submissions
        )
        assertEquals(20000.0, positiveSummary.totalDeposits, 0.001)
        assertEquals(4000.0, positiveSummary.pendingDeposits, 0.001)
        assertEquals(17500.0, positiveSummary.totalSales, 0.001)
        assertEquals(500.0, positiveSummary.totalDues, 0.001)
        assertEquals(17500.0, positiveSummary.netBalance, 0.001)
        assertEquals(2, positiveSummary.approvedDepositCount)
        assertEquals(2, positiveSummary.salesRecordCount)

        // When only d2 (8000) is approved, netBalance remains all TP+VAT sales (17500)
        val singleDepositSummary = MemberSalesDuesCalculator.calculateDepositsSalesNetSummary(
            members = members,
            monthlySales = sales,
            submissions = listOf(submissions[1])
        )
        assertEquals(8000.0, singleDepositSummary.totalDeposits, 0.001)
        assertEquals(17500.0, singleDepositSummary.totalSales, 0.001)
        assertEquals(12500.0, singleDepositSummary.totalDues, 0.001)
        assertEquals(17500.0, singleDepositSummary.netBalance, 0.001)
    }

    @Test
    fun calculateDepositsSalesNetSummary_netBalanceEqualsOnlyAllMpoTpPlusVatSales() {
        val members = listOf(
            Member(id = "mpo1", name = "Karim", designation = "MPO", phone = "01", depot = "Dhaka", code = "M-1", area = "Mirpur", salesAmount = 1000.0),
            Member(id = "mpo2", name = "Hasan", designation = "Sr. MPO", phone = "02", depot = "Dhaka", code = "M-2", area = "Mirpur", salesAmount = 0.0),
            Member(id = "am1", name = "Jamal", designation = "AM", phone = "03", depot = "Dhaka", code = "A-1", area = "Mirpur", salesAmount = 99000.0),
            Member(id = "asm1", name = "Rahim", designation = "ASM", phone = "04", depot = "Dhaka", code = "ASM-1", salesAmount = 50000.0),
            Member(id = "rsm1", name = "Kamal", designation = "RSM", phone = "05", depot = "Dhaka", code = "RSM-1", salesAmount = 80000.0)
        )
        val sales = listOf(
            MonthlySalesRecord(id = "s1", yearMonth = "2026-11", code = "M-1", name = "Karim", tpSales = 10000.0, tpPlusVat = 11500.0),
            MonthlySalesRecord(id = "s2", yearMonth = "2026-11", code = "M-2", name = "Hasan", tpSales = 20000.0, tpPlusVat = 23000.0),
            MonthlySalesRecord(id = "s3", yearMonth = "2026-11", code = "A-1", name = "Jamal", tpSales = 30000.0, tpPlusVat = 34500.0)
        )
        val submissions = listOf(
            MemberTakaJoma(
                id = "j1",
                memberId = "mpo1",
                name = "Karim",
                code = "M-1",
                depot = "Dhaka",
                amount = 15000.0,
                date = "2026-11-22",
                approvalStatus = TakaJomaStatus.APPROVED.wireValue
            )
        )

        val summary = MemberSalesDuesCalculator.calculateDepositsSalesNetSummary(
            members = members,
            monthlySales = sales,
            submissions = submissions
        )
        // All MPO TP+VAT = (11500 + 1000) + 23000 = 35500 (excludes AM/ASM/RSM)
        assertEquals(35500.0, summary.totalSales, 0.001)
        assertEquals(35500.0, summary.netBalance, 0.001)
        assertEquals(15000.0, summary.totalDeposits, 0.001)
    }

    @Test
    fun buildDayWiseDepositSummaries_groupsByDateDescendingAndExcludesRejected() {
        val submissions = listOf(
            MemberTakaJoma(
                id = "a1",
                memberId = "m1",
                name = "Karim",
                code = "K-01",
                depot = "Rangpur",
                amount = 5000.0,
                date = "2026-11-21",
                approvalStatus = TakaJomaStatus.APPROVED.wireValue
            ),
            MemberTakaJoma(
                id = "a2",
                memberId = "m1",
                name = "Karim",
                code = "K-01",
                depot = "Rangpur",
                amount = 3000.0,
                date = "2026-11-28",
                approvalStatus = TakaJomaStatus.APPROVED.wireValue
            ),
            MemberTakaJoma(
                id = "a3",
                memberId = "m2",
                name = "Rahim",
                code = "R-02",
                depot = "Rangpur",
                amount = 2000.0,
                date = "2026-11-28",
                approvalStatus = TakaJomaStatus.PENDING.wireValue
            ),
            MemberTakaJoma(
                id = "a4",
                memberId = "m2",
                name = "Rahim",
                code = "R-02",
                depot = "Rangpur",
                amount = 1500.0,
                date = "2026-11-28",
                approvalStatus = TakaJomaStatus.REJECTED.wireValue
            )
        )

        val dayWise = MemberSalesDuesCalculator.buildDayWiseDepositSummaries(submissions)
        assertEquals(2, dayWise.size)
        assertEquals("2026-11-28", dayWise[0].date)
        assertEquals(3000.0, dayWise[0].approvedAmount, 0.001)
        assertEquals(2000.0, dayWise[0].pendingAmount, 0.001)
        assertEquals(2, dayWise[0].entryCount)
        assertEquals(2, dayWise[0].memberCount)

        assertEquals("2026-11-21", dayWise[1].date)
        assertEquals(5000.0, dayWise[1].approvedAmount, 0.001)
        assertEquals(0.0, dayWise[1].pendingAmount, 0.001)
    }

    @Test
    fun buildAllMemberSummaries_excludesDistributionMembersEvenWithMatchingSalesOrDeposits() {
        val salesMpo = Member(
            id = "m_mpo",
            name = "Karim MPO",
            designation = "MPO",
            phone = "01711111111",
            depot = "Rangpur",
            code = "M-101",
            area = "Sadar",
            memberCategory = Member.CATEGORY_SALES
        )
        val daMember = Member(
            id = "m_da",
            name = "Babul DA",
            designation = "DA",
            phone = "01722222222",
            depot = "Rangpur",
            code = "D-201",
            area = "Sadar",
            memberCategory = Member.CATEGORY_DISTRIBUTION,
            salesAmount = 4000.0
        )
        val dicMember = Member(
            id = "m_dic",
            name = "Salam DIC",
            designation = "DIC",
            phone = "01733333333",
            depot = "Rangpur",
            code = "D-202",
            area = "Sadar",
            memberCategory = Member.CATEGORY_DISTRIBUTION
        )
        val sales = listOf(
            MonthlySalesRecord(
                id = "s_1",
                yearMonth = "2026-11",
                code = "M-101",
                name = "Karim MPO",
                tpSales = 10000.0,
                tpPlusVat = 11500.0
            ),
            MonthlySalesRecord(
                id = "s_da",
                yearMonth = "2026-11",
                code = "D-201",
                name = "Babul DA",
                tpSales = 2000.0,
                tpPlusVat = 2300.0
            )
        )
        val submissions = listOf(
            MemberTakaJoma(
                id = "tj_da",
                memberId = "m_da",
                name = "Babul DA",
                code = "D-201",
                depot = "Rangpur",
                amount = 1000.0,
                date = "2026-11-22",
                approvalStatus = TakaJomaStatus.APPROVED.wireValue
            )
        )

        val summaries = MemberSalesDuesCalculator.buildAllMemberSummaries(
            members = listOf(salesMpo, daMember, dicMember),
            monthlySales = sales,
            submissions = submissions
        )

        // Must only include salesMpo; DA and DIC must NOT appear directly or as unlinked rows
        assertEquals(listOf("m_mpo"), summaries.map { it.memberId })
        val sampleCsv = com.example.data.SalesSheetParser.buildSampleCsv(listOf(salesMpo, daMember, dicMember))
        assertEquals(true, sampleCsv.contains("Karim MPO"))
        assertEquals(false, sampleCsv.contains("Babul DA"))
        assertEquals(false, sampleCsv.contains("Salam DIC"))
    }

    @Test
    fun daAreaSalesCalculator_matchesAreaMposAndComputesTwoPercentTpPlusVat() {
        assertEquals(true, com.example.model.DaAreaSalesCalculator.isDaDesignation("DA"))
        assertEquals(true, com.example.model.DaAreaSalesCalculator.isDaDesignation("D.A"))
        assertEquals(true, com.example.model.DaAreaSalesCalculator.isDaDesignation("Delivery Assistant"))
        assertEquals(false, com.example.model.DaAreaSalesCalculator.isDaDesignation("DIC"))
        assertEquals(false, com.example.model.DaAreaSalesCalculator.isDaDesignation("Asst:DIC"))
        assertEquals(false, com.example.model.DaAreaSalesCalculator.isDaDesignation("MPO"))

        val daSadar = Member(
            id = "m_da_sadar",
            name = "Babul DA",
            designation = "DA",
            phone = "01710000001",
            depot = "Rangpur",
            code = "DA-01",
            area = "Sadar",
            memberCategory = Member.CATEGORY_DISTRIBUTION
        )
        val mpoSadar1 = Member(
            id = "m_mpo_1",
            name = "Karim MPO",
            designation = "MPO",
            phone = "01710000002",
            depot = "Rangpur",
            code = "M-101",
            area = "sadar",
            salesAmount = 5000.0
        )
        val mpoSadar2 = Member(
            id = "m_mpo_2",
            name = "Hasan MPO",
            designation = "Sr. MPO",
            phone = "01710000003",
            depot = "Rangpur",
            code = "M-102",
            area = "Sadar"
        )
        val amSadar = Member(
            id = "m_am_1",
            name = "Jamal AM",
            designation = "AM",
            phone = "01710000004",
            depot = "Rangpur",
            code = "AM-01",
            area = "Sadar"
        )
        val mpoOtherArea = Member(
            id = "m_mpo_other",
            name = "Rana MPO",
            designation = "MPO",
            phone = "01710000005",
            depot = "Rangpur",
            code = "M-201",
            area = "Pirganj"
        )

        val sales = listOf(
            MonthlySalesRecord("s_1", "2026-11", "M-101", "Karim MPO", tpSales = 8000.0, tpPlusVat = 10000.0),
            MonthlySalesRecord("s_2", "2026-11", "M-102", "Hasan MPO", tpSales = 4000.0, tpPlusVat = 5000.0),
            MonthlySalesRecord("s_am", "2026-11", "AM-01", "Jamal AM", tpSales = 50000.0, tpPlusVat = 60000.0),
            MonthlySalesRecord("s_other", "2026-11", "M-201", "Rana MPO", tpSales = 30000.0, tpPlusVat = 35000.0)
        )

        val monthSummary = com.example.model.DaAreaSalesCalculator.buildDaAreaSummary(
            daMember = daSadar,
            allMembers = listOf(daSadar, mpoSadar1, mpoSadar2, amSadar, mpoOtherArea),
            monthlySales = sales,
            selectedMonth = "2026-11",
            periodScope = com.example.model.ReportPeriodScope.SELECTED_MONTH
        )

        assertEquals(listOf("m_mpo_2", "m_mpo_1"), monthSummary.mpoRows.map { it.member.id })
        assertEquals(15000.0, monthSummary.totalMpoTpPlusVatSales, 0.001)
        assertEquals(300.0, monthSummary.totalTwoPercentCommission, 0.001)
        val karimRow = monthSummary.mpoRows.first { it.member.id == "m_mpo_1" }
        assertEquals(200.0, karimRow.twoPercentAmount, 0.001)

        val allTimeSummary = com.example.model.DaAreaSalesCalculator.buildDaAreaSummary(
            daMember = daSadar,
            allMembers = listOf(daSadar, mpoSadar1, mpoSadar2, amSadar, mpoOtherArea),
            monthlySales = sales,
            selectedMonth = "2026-11",
            periodScope = com.example.model.ReportPeriodScope.ALL_TIME
        )
        assertEquals(20000.0, allTimeSummary.totalMpoTpPlusVatSales, 0.001)
        assertEquals(400.0, allTimeSummary.totalTwoPercentCommission, 0.001)
    }

    @Test
    fun deliveryMan_and_DA_areTreatedEquivalently_forAreaMpoSalesAndCommission() {
        assertTrue(com.example.model.DaAreaSalesCalculator.isDaDesignation("DA"))
        assertTrue(com.example.model.DaAreaSalesCalculator.isDaDesignation("Delivery Man"))
        assertTrue(com.example.model.DaAreaSalesCalculator.isDaDesignation("deliveryman"))

        val deliveryMan = Member(
            id = "m_dm_1",
            name = "Babul Delivery Man",
            designation = "Delivery Man",
            phone = "01710000009",
            depot = "Rangpur",
            code = "DM-01",
            area = "Sadar",
            memberCategory = Member.CATEGORY_DISTRIBUTION
        )
        val mpo = Member(
            id = "m_mpo_sadar",
            name = "Karim MPO",
            designation = "MPO",
            phone = "01710000002",
            depot = "Rangpur",
            code = "M-101",
            area = "Sadar"
        )
        val sales = listOf(
            MonthlySalesRecord("s_1", "2026-11", "M-101", "Karim MPO", tpSales = 8000.0, tpPlusVat = 10000.0)
        )

        val summaries = com.example.model.DaAreaSalesCalculator.buildAllDaSummaries(
            allMembers = listOf(deliveryMan, mpo),
            monthlySales = sales,
            selectedMonth = "2026-11"
        )
        assertEquals(1, summaries.size)
        assertEquals(deliveryMan.id, summaries.single().daMember.id)
        assertEquals(10000.0, summaries.single().totalMpoTpPlusVatSales, 0.001)
        assertEquals(200.0, summaries.single().totalTwoPercentCommission, 0.001)
    }
}

