package com.example.model

data class DaMpoCommissionRow(
    val member: Member,
    val tpSales: Double,
    val tpPlusVatSales: Double,
    val twoPercentAmount: Double
)

data class DaAreaCommissionSummary(
    val daMember: Member,
    val area: String,
    val mpoRows: List<DaMpoCommissionRow>,
    val totalMpoTpSales: Double,
    val totalMpoTpPlusVatSales: Double,
    val totalTwoPercentCommission: Double
)

object DaAreaSalesCalculator {

    const val COMMISSION_RATE = 0.02

    private val daRegex = Regex("""(?i)\b(d\.?a|delivery\s*(?:man|assistant)|deliveryman)\b""")

    fun isDaDesignation(designation: String): Boolean {
        val normalized = MemberSalesDuesCalculator.normalizeText(
            designation.replace('_', ' ').replace('-', ' ')
        )
        if (normalized.isEmpty()) return false
        return daRegex.containsMatchIn(normalized) ||
            normalized.equals("da", ignoreCase = true) ||
            normalized.equals("d.a", ignoreCase = true) ||
            normalized.equals("delivery man", ignoreCase = true) ||
            normalized.equals("deliveryman", ignoreCase = true) ||
            normalized.equals("delivery assistant", ignoreCase = true)
    }

    fun calculateCommissionPercentAmount(tpPlusVatSales: Double): Double {
        return tpPlusVatSales.coerceAtLeast(0.0) * COMMISSION_RATE
    }

    fun buildDaAreaSummary(
        daMember: Member,
        allMembers: List<Member>,
        monthlySales: List<MonthlySalesRecord>,
        selectedMonth: String,
        periodScope: ReportPeriodScope = ReportPeriodScope.SELECTED_MONTH
    ): DaAreaCommissionSummary {
        val cleanDaArea = MemberSalesDuesCalculator.normalizeText(daMember.area)
        val daAreaLower = cleanDaArea.lowercase()
        val daDepotLower = MemberSalesDuesCalculator.normalizeText(daMember.depot).lowercase()

        if (daAreaLower.isEmpty()) {
            return DaAreaCommissionSummary(
                daMember = daMember,
                area = "",
                mpoRows = emptyList(),
                totalMpoTpSales = 0.0,
                totalMpoTpPlusVatSales = 0.0,
                totalTwoPercentCommission = 0.0
            )
        }

        val salesDirectory = allMembers.filter { !it.isDistributionMember }
        val areaMatched = salesDirectory.filter { candidate ->
            val candAreaLower = MemberSalesDuesCalculator.normalizeText(candidate.area).lowercase()
            if (candAreaLower != daAreaLower) return@filter false
            if (daDepotLower.isEmpty()) return@filter true
            val candDepotLower = MemberSalesDuesCalculator.normalizeText(candidate.depot).lowercase()
            candDepotLower.isEmpty() || candDepotLower == daDepotLower
        }

        val explicitMpos = areaMatched.filter { ReportAnalyticsCalculator.isMpoDesignation(it.designation) }
        val targetMpos = if (explicitMpos.isNotEmpty()) {
            explicitMpos
        } else {
            areaMatched.filterNot {
                ReportAnalyticsCalculator.isAmDesignation(it.designation) ||
                    ReportAnalyticsCalculator.isDepotLeaderDesignation(it.designation)
            }
        }

        val sortedMpos = MemberSalesDuesCalculator.sortMembersByArea(targetMpos)
        val scopedSales = when (periodScope) {
            ReportPeriodScope.SELECTED_MONTH -> monthlySales.filter { it.yearMonth == selectedMonth }
            ReportPeriodScope.ALL_TIME -> monthlySales
        }

        val mpoRows = sortedMpos.map { mpo ->
            val effectiveMpo = when (periodScope) {
                ReportPeriodScope.SELECTED_MONTH -> mpo.copy(salesAmount = 0.0)
                ReportPeriodScope.ALL_TIME -> mpo
            }
            val summary = MemberSalesDuesCalculator.calculateForMember(
                member = effectiveMpo,
                monthlySales = scopedSales,
                submissions = emptyList()
            )
            val tpPlusVat = summary.totalSales.coerceAtLeast(0.0)
            DaMpoCommissionRow(
                member = mpo,
                tpSales = summary.uploadedTpSales.coerceAtLeast(0.0),
                tpPlusVatSales = tpPlusVat,
                twoPercentAmount = calculateCommissionPercentAmount(tpPlusVat)
            )
        }

        val totalTpSales = mpoRows.sumOf { it.tpSales }
        val totalTpPlusVat = mpoRows.sumOf { it.tpPlusVatSales }
        val totalTwoPercent = calculateCommissionPercentAmount(totalTpPlusVat)

        return DaAreaCommissionSummary(
            daMember = daMember,
            area = cleanDaArea,
            mpoRows = mpoRows,
            totalMpoTpSales = totalTpSales,
            totalMpoTpPlusVatSales = totalTpPlusVat,
            totalTwoPercentCommission = totalTwoPercent
        )
    }

    fun buildAllDaSummaries(
        allMembers: List<Member>,
        monthlySales: List<MonthlySalesRecord>,
        selectedMonth: String,
        periodScope: ReportPeriodScope = ReportPeriodScope.SELECTED_MONTH
    ): List<DaAreaCommissionSummary> {
        return MemberSalesDuesCalculator.sortMembersByArea(
            allMembers.filter { isDaDesignation(it.designation) }
        ).map { daMember ->
            buildDaAreaSummary(
                daMember = daMember,
                allMembers = allMembers,
                monthlySales = monthlySales,
                selectedMonth = selectedMonth,
                periodScope = periodScope
            )
        }
    }
}
