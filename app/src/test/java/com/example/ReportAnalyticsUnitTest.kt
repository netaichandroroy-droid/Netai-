package com.example

import com.example.model.AreaManagerRoleFilter
import com.example.model.AsmNameReportScope
import com.example.model.Member
import com.example.model.MemberTakaJoma
import com.example.model.MonthlySalesRecord
import com.example.model.ReportAnalyticsCalculator
import com.example.model.ReportPeriodScope
import com.example.model.TakaJomaStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportAnalyticsUnitTest {

    private val members = listOf(
        Member(
            id = "m1",
            name = "Karim MPO",
            designation = "MPO",
            phone = "01711111111",
            depot = "Dhaka",
            code = "M-101",
            area = "Mirpur",
            isActive = true
        ),
        Member(
            id = "m2",
            name = "Rahim AM",
            designation = "AM",
            phone = "01722222222",
            depot = "Dhaka",
            code = "A-201",
            area = "Mirpur",
            isActive = true
        ),
        Member(
            id = "m3",
            name = "Jamal MPO",
            designation = "Sr. MPO",
            phone = "01733333333",
            depot = "Bogura",
            code = "M-102",
            area = "Sadar",
            isActive = true
        ),
        Member(
            id = "m4",
            name = "Salam RM",
            designation = "RM",
            phone = "01744444444",
            depot = "Bogura",
            code = "R-301",
            area = "Sadar",
            isActive = true
        )
    )

    private val sales = listOf(
        MonthlySalesRecord("s1", "2026-11", "M-101", "Karim MPO", 10_000.0, 11_500.0),
        MonthlySalesRecord("s2", "2026-11", "M-102", "Jamal MPO", 8_000.0, 9_200.0),
        MonthlySalesRecord("s3", "2026-10", "M-101", "Karim MPO", 5_000.0, 5_750.0)
    )

    private val submissions = listOf(
        MemberTakaJoma(
            id = "j1",
            memberId = "m1",
            name = "Karim MPO",
            code = "M-101",
            depot = "Dhaka",
            designation = "MPO",
            area = "Mirpur",
            amount = 7_500.0,
            date = "2026-11-15",
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        ),
        MemberTakaJoma(
            id = "j2",
            memberId = "m3",
            name = "Jamal MPO",
            code = "M-102",
            depot = "Bogura",
            designation = "Sr. MPO",
            area = "Sadar",
            amount = 9_200.0,
            date = "2026-11-18",
            approvalStatus = TakaJomaStatus.APPROVED.wireValue
        ),
        MemberTakaJoma(
            id = "j3",
            memberId = "m1",
            name = "Karim MPO",
            code = "M-101",
            depot = "Dhaka",
            designation = "MPO",
            area = "Mirpur",
            amount = 1_000.0,
            date = "2026-11-20",
            approvalStatus = TakaJomaStatus.PENDING.wireValue
        )
    )

    @Test
    fun `mpoReport filters MPO designations and respects selected month vs all time`() {
        val monthOnly = ReportAnalyticsCalculator.buildMpoReport(
            members = members,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH,
            onlyMpoDesignation = true
        )
        assertTrue(monthOnly.filteredByMpoDesignation)
        assertEquals(2, monthOnly.items.size)
        val karim = monthOnly.items.first { it.summary.memberId == "m1" }
        assertEquals(11_500.0, karim.summary.totalSales, 0.01)
        assertEquals(7_500.0, karim.summary.approvedJoma, 0.01)
        assertEquals(4_000.0, karim.summary.dues, 0.01)

        val allTime = ReportAnalyticsCalculator.buildMpoReport(
            members = members,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.ALL_TIME,
            onlyMpoDesignation = true
        )
        val karimAll = allTime.items.first { it.summary.memberId == "m1" }
        assertEquals(17_250.0, karimAll.summary.totalSales, 0.01)
        assertEquals(9_750.0, karimAll.summary.dues, 0.01)
    }

    @Test
    fun `mpoReport falls back to all members when no MPO designation exists`() {
        val nonMpoMembers = listOf(
            members[1].copy(designation = "Officer")
        )
        val res = ReportAnalyticsCalculator.buildMpoReport(
            members = nonMpoMembers,
            monthlySales = emptyList(),
            submissions = emptyList(),
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH,
            onlyMpoDesignation = true
        )
        assertFalse(res.hasExplicitMpoMembers)
        assertFalse(res.filteredByMpoDesignation)
        assertEquals(1, res.items.size)
    }

    @Test
    fun `amWiseReport groups by area and detects AM leader`() {
        val rows = ReportAnalyticsCalculator.buildAmWiseReport(
            members = members,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH
        )
        assertEquals(2, rows.size)
        val mirpur = rows.first { it.title == "Mirpur" }
        assertEquals("AM: Rahim AM", mirpur.leaderLabel)
        assertEquals(2, mirpur.memberCount)
        assertEquals(11_500.0, mirpur.totalTpPlusVat, 0.01)
        assertEquals(7_500.0, mirpur.approvedJoma, 0.01)
        assertEquals(4_000.0, mirpur.dues, 0.01)
    }

    @Test
    fun `regionWiseReport groups by depot and detects RM leader`() {
        val rows = ReportAnalyticsCalculator.buildRegionWiseReport(
            members = members,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH
        )
        assertEquals(2, rows.size)
        val bogura = rows.first { it.title == "Bogura" }
        assertTrue(bogura.leaderLabel.contains("RM: Salam RM"))
        assertEquals(2, bogura.memberCount)
        assertEquals(9_200.0, bogura.totalTpPlusVat, 0.01)
        assertEquals(9_200.0, bogura.approvedJoma, 0.01)
        assertEquals(0.0, bogura.dues, 0.01)
    }

    @Test
    fun `designation helpers distinguish ASM, AM, RSC, and RSM accurately`() {
        assertTrue(ReportAnalyticsCalculator.isAsmDesignation("ASM"))
        assertTrue(ReportAnalyticsCalculator.isAsmDesignation("Area Sales Manager"))
        assertFalse(ReportAnalyticsCalculator.isAmDesignation("ASM"))
        assertTrue(ReportAnalyticsCalculator.isAmDesignation("AM"))
        assertTrue(ReportAnalyticsCalculator.isRscDesignation("RSC"))
        assertTrue(ReportAnalyticsCalculator.isRscDesignation("Regional Sales Coordinator"))
        assertFalse(ReportAnalyticsCalculator.isRsmDesignation("RSC"))
        assertTrue(ReportAnalyticsCalculator.isRsmDesignation("RSM"))
        assertTrue(ReportAnalyticsCalculator.isRsmDesignation("RM"))
    }

    @Test
    fun `asmDepotWiseReport aggregates by depot with ASM leader and totals`() {
        val asmMember = Member(
            id = "m5",
            name = "Tariq ASM",
            designation = "ASM",
            phone = "01755555555",
            depot = "Dhaka",
            code = "ASM-01",
            area = "Mirpur",
            isActive = true
        )
        val rows = ReportAnalyticsCalculator.buildAsmDepotWiseReport(
            members = members + asmMember,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH
        )
        assertEquals(2, rows.size)
        val dhaka = rows.first { it.title == "Dhaka" }
        assertTrue(dhaka.leaderLabel.contains("ASM: Tariq ASM"))
        assertEquals(11_500.0, dhaka.totalTpPlusVat, 0.01)
        assertEquals(7_500.0, dhaka.approvedJoma, 0.01)
        assertEquals(4_000.0, dhaka.dues, 0.01)

        val totals = ReportAnalyticsCalculator.calculateGroupTotals(rows)
        assertEquals(20_700.0, totals.totalTpPlusVat, 0.01)
        assertEquals(16_700.0, totals.approvedJoma, 0.01)
        assertEquals(4_000.0, totals.dues, 0.01)
    }

    @Test
    fun `asmDepotWiseReport places ASM and RSM below team members and computes MPO sales`() {
        val hasanMpo = Member(
            id = "m_mpo2",
            name = "Hasan MPO",
            designation = "MPO",
            phone = "01711111119",
            depot = "Dhaka",
            code = "M-103",
            area = "Uttara",
            isActive = true
        )
        val asmMember = Member(
            id = "m_asm1",
            name = "Tariq ASM",
            designation = "ASM",
            phone = "01755555555",
            depot = "Dhaka",
            code = "ASM-01",
            area = "",
            isActive = true
        )
        val rsmMember = Member(
            id = "m_rsm1",
            name = "Kamrul RSM",
            designation = "RSM",
            phone = "01766666666",
            depot = "Dhaka",
            code = "RSM-01",
            area = "",
            isActive = true
        )
        val extraSale = MonthlySalesRecord("s_mpo2", "2026-11", "M-103", "Hasan MPO", 5_000.0, 5_750.0)

        val rows = ReportAnalyticsCalculator.buildAsmDepotWiseReport(
            members = listOf(rsmMember, asmMember) + members + hasanMpo,
            monthlySales = sales + extraSale,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH
        )
        val dhaka = rows.first { it.title == "Dhaka" }
        assertTrue(dhaka.leaderLabel.contains("ASM: Tariq ASM"))
        assertTrue(dhaka.leaderLabel.contains("RSM: Kamrul RSM"))

        // Team members (MPO, AM) must all precede ASM and RSM
        val designations = dhaka.members.map { it.designation }
        val lastTeamIdx = designations.indexOfLast {
            !ReportAnalyticsCalculator.isDepotLeaderDesignation(it)
        }
        val asmIdx = designations.indexOfFirst { ReportAnalyticsCalculator.isAsmDesignation(it) }
        val rsmIdx = designations.indexOfFirst { ReportAnalyticsCalculator.isRsmDesignation(it) }
        assertTrue(lastTeamIdx >= 0)
        assertTrue(asmIdx > lastTeamIdx)
        assertTrue(rsmIdx > asmIdx)

        // MPO names and MPO total sales in Dhaka depot (11_500 + 5_750 = 17_250)
        assertEquals(listOf("Karim MPO", "Hasan MPO").sorted(), dhaka.mpoMembers.map { it.summary.name }.sorted())
        assertEquals(17_250.0, dhaka.mpoTotalSales, 0.01)
    }

    @Test
    fun `asmNameWiseReport supports depot team and direct modes`() {
        val asmMember = Member(
            id = "m5",
            name = "Tariq ASM",
            designation = "ASM",
            phone = "01755555555",
            depot = "Dhaka",
            code = "ASM-01",
            area = "",
            isActive = true
        )
        val teamResult = ReportAnalyticsCalculator.buildAsmNameWiseReport(
            members = members + asmMember,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH,
            scopeMode = AsmNameReportScope.DEPOT_TEAM
        )
        assertTrue(teamResult.hasExplicitAsmMembers)
        assertEquals(1, teamResult.rows.size)
        val tariqTeam = teamResult.rows.single()
        assertEquals("Tariq ASM", tariqTeam.title)
        assertEquals(11_500.0, tariqTeam.totalTpPlusVat, 0.01)
        assertEquals(7_500.0, tariqTeam.approvedJoma, 0.01)
        assertEquals(4_000.0, tariqTeam.dues, 0.01)

        val directResult = ReportAnalyticsCalculator.buildAsmNameWiseReport(
            members = members + asmMember,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH,
            scopeMode = AsmNameReportScope.ASM_DIRECT
        )
        assertEquals(0.0, directResult.rows.single().totalTpPlusVat, 0.01)
    }

    @Test
    fun `areaRoleWiseReport filters RSM, RSC, and AM area-wise metrics`() {
        val rscMember = Member(
            id = "m6",
            name = "Nabil RSC",
            designation = "RSC",
            phone = "01766666666",
            depot = "Dhaka",
            code = "RSC-01",
            area = "Mirpur",
            isActive = true
        )
        val rsmMember = Member(
            id = "m7",
            name = "Kamrul RSM",
            designation = "RSM",
            phone = "01777777777",
            depot = "Bogura",
            code = "RSM-01",
            area = "Sadar",
            isActive = true
        )
        val extendedMembers = members + rscMember + rsmMember

        val rscReport = ReportAnalyticsCalculator.buildAreaRoleWiseReport(
            members = extendedMembers,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH,
            roleFilter = AreaManagerRoleFilter.RSC
        )
        assertTrue(rscReport.hasExplicitRoleMembers)
        assertFalse(rscReport.fallbackShowingAllAreas)
        assertEquals(1, rscReport.rows.size)
        assertEquals("Mirpur", rscReport.rows.single().title)
        assertEquals(11_500.0, rscReport.rows.single().totalTpPlusVat, 0.01)
        assertEquals(7_500.0, rscReport.rows.single().approvedJoma, 0.01)
        assertEquals(4_000.0, rscReport.rows.single().dues, 0.01)

        val rsmReport = ReportAnalyticsCalculator.buildAreaRoleWiseReport(
            members = extendedMembers,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH,
            roleFilter = AreaManagerRoleFilter.RSM
        )
        assertEquals(1, rsmReport.rows.size)
        assertEquals("Sadar", rsmReport.rows.single().title)
        assertEquals(9_200.0, rsmReport.rows.single().totalTpPlusVat, 0.01)

        val amReport = ReportAnalyticsCalculator.buildAreaRoleWiseReport(
            members = extendedMembers,
            monthlySales = sales,
            submissions = submissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH,
            roleFilter = AreaManagerRoleFilter.AM
        )
        assertEquals(1, amReport.rows.size)
        assertEquals("Mirpur", amReport.rows.single().title)
    }

    @Test
    fun `150 members and 300 records compute consistent summaries and scoped reports`() {
        val largeMembers = (1..150).map { i ->
            val depot = listOf("Dhaka", "Bogura", "Rangpur")[i % 3]
            val area = listOf("North", "South", "East", "West")[i % 4]
            val designation = when {
                i % 30 == 0 -> "RSM"
                i % 20 == 0 -> "RSC"
                i % 15 == 0 -> "ASM"
                i % 10 == 0 -> "AM"
                else -> "MPO"
            }
            Member(
                id = "m_$i",
                name = "Member $i",
                designation = designation,
                phone = "01700${i.toString().padStart(6, '0')}",
                depot = depot,
                code = "C-${1000 + i}",
                area = area,
                isActive = true
            )
        }
        val largeSales = (1..300).map { s ->
            val idx = ((s - 1) % 150) + 1
            val month = if (s <= 150) "2026-11" else "2026-10"
            MonthlySalesRecord(
                id = "s_$s",
                yearMonth = month,
                code = "C-${1000 + idx}",
                name = "Member $idx",
                tpSales = 1_000.0,
                tpPlusVat = 1_150.0
            )
        }
        val largeSubmissions = (1..300).map { j ->
            val idx = ((j - 1) % 150) + 1
            val status = if (j % 5 == 0) TakaJomaStatus.PENDING else TakaJomaStatus.APPROVED
            MemberTakaJoma(
                id = "j_$j",
                memberId = "m_$idx",
                name = "Member $idx",
                code = "C-${1000 + idx}",
                depot = listOf("Dhaka", "Bogura", "Rangpur")[idx % 3],
                designation = "MPO",
                area = listOf("North", "South", "East", "West")[idx % 4],
                amount = 500.0,
                date = "2026-11-${((j % 28) + 1).toString().padStart(2, '0')}",
                approvalStatus = status.wireValue
            )
        }

        val summaries = com.example.model.MemberSalesDuesCalculator.buildAllMemberSummaries(
            members = largeMembers,
            monthlySales = largeSales,
            submissions = largeSubmissions
        )
        assertEquals(150, summaries.size)
        val singleM1 = com.example.model.MemberSalesDuesCalculator.calculateForMember(
            member = largeMembers.first(),
            monthlySales = largeSales,
            submissions = largeSubmissions
        )
        assertEquals(singleM1, summaries.first { it.memberId == largeMembers.first().id })

        val items = ReportAnalyticsCalculator.buildScopedMemberItems(
            members = largeMembers,
            monthlySales = largeSales,
            submissions = largeSubmissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH
        )
        assertEquals(150, items.size)

        val mpoFromItems = ReportAnalyticsCalculator.buildMpoReportFromItems(items, onlyMpoDesignation = true)
        val mpoDirect = ReportAnalyticsCalculator.buildMpoReport(
            members = largeMembers,
            monthlySales = largeSales,
            submissions = largeSubmissions,
            selectedMonth = "2026-11",
            periodScope = ReportPeriodScope.SELECTED_MONTH,
            onlyMpoDesignation = true
        )
        assertEquals(mpoDirect, mpoFromItems)

        val depotRows = ReportAnalyticsCalculator.buildAsmDepotWiseReportFromItems(items)
        assertEquals(3, depotRows.size)
        val totals = ReportAnalyticsCalculator.calculateGroupTotals(depotRows)
        assertEquals(150, totals.memberCount)
        assertEquals(150 * 1_150.0, totals.totalTpPlusVat, 0.01)

        val rscRows = ReportAnalyticsCalculator.buildAreaRoleWiseReportFromItems(
            allItems = items,
            roleFilter = AreaManagerRoleFilter.RSC
        )
        assertTrue(rscRows.hasExplicitRoleMembers)
        assertTrue(rscRows.rows.isNotEmpty())
    }
}

