package com.example.model

data class MemberSalesDuesSummary(
    val memberId: String,
    val code: String,
    val name: String,
    val area: String = "",
    val depot: String = "",
    val uploadedTpSales: Double = 0.0,
    val uploadedSales: Double,
    val manualSales: Double,
    val totalSales: Double,
    val approvedJoma: Double,
    val pendingJoma: Double,
    val rejectedJoma: Double,
    val approvedCount: Int,
    val pendingCount: Int,
    val dues: Double,
    val advance: Double
)

data class MemberSalesDuesTotals(
    val totalTpSales: Double = 0.0,
    val totalSales: Double,
    val totalApprovedJoma: Double,
    val totalPendingJoma: Double,
    val totalDues: Double,
    val totalAdvance: Double
)

data class DepositsSalesNetSummary(
    val totalDeposits: Double = 0.0,
    val pendingDeposits: Double = 0.0,
    val totalSales: Double = 0.0,
    val totalDues: Double = 0.0,
    val netBalance: Double = 0.0,
    val approvedDepositCount: Int = 0,
    val salesRecordCount: Int = 0
)

data class DayWiseDepositSummary(
    val date: String,
    val approvedAmount: Double,
    val pendingAmount: Double,
    val totalAmount: Double,
    val approvedCount: Int,
    val pendingCount: Int,
    val entryCount: Int,
    val memberCount: Int,
    val entries: List<MemberTakaJoma>
)

object MemberSalesDuesCalculator {

    fun normalizeText(raw: String): String {
        return raw.trim().replace(Regex("\\s+"), " ")
    }

    internal fun teamSectionRank(designation: String): Int {
        return when {
            ReportAnalyticsCalculator.isAsmDesignation(designation) ||
                ReportAnalyticsCalculator.isRscDesignation(designation) ||
                ReportAnalyticsCalculator.isRsmDesignation(designation) -> 1
            else -> 0
        }
    }

    internal fun areaRoleRank(designation: String): Int {
        return when {
            ReportAnalyticsCalculator.isMpoDesignation(designation) -> 0
            ReportAnalyticsCalculator.isAmDesignation(designation) -> 2
            else -> 1
        }
    }

    internal fun depotBottomRoleRank(designation: String): Int {
        return when {
            ReportAnalyticsCalculator.isAsmDesignation(designation) -> 0
            ReportAnalyticsCalculator.isRscDesignation(designation) -> 1
            ReportAnalyticsCalculator.isRsmDesignation(designation) -> 2
            else -> 3
        }
    }

    fun compareByTeamHierarchy(
        desigA: String,
        areaA: String,
        depotA: String,
        nameA: String,
        codeA: String,
        desigB: String,
        areaB: String,
        depotB: String,
        nameB: String,
        codeB: String
    ): Int {
        val secA = teamSectionRank(desigA)
        val secB = teamSectionRank(desigB)
        if (secA != secB) return secA.compareTo(secB)

        if (secA == 0) {
            val normAreaA = normalizeText(areaA).lowercase()
            val normAreaB = normalizeText(areaB).lowercase()
            val areaBlankCmp = normAreaA.isEmpty().compareTo(normAreaB.isEmpty())
            if (areaBlankCmp != 0) return areaBlankCmp
            val areaCmp = normAreaA.compareTo(normAreaB)
            if (areaCmp != 0) return areaCmp

            val roleCmp = areaRoleRank(desigA).compareTo(areaRoleRank(desigB))
            if (roleCmp != 0) return roleCmp
        } else {
            val normDepotA = normalizeText(depotA).lowercase()
            val normDepotB = normalizeText(depotB).lowercase()
            val depotBlankCmp = normDepotA.isEmpty().compareTo(normDepotB.isEmpty())
            if (depotBlankCmp != 0) return depotBlankCmp
            val depotCmp = normDepotA.compareTo(normDepotB)
            if (depotCmp != 0) return depotCmp

            val roleCmp = depotBottomRoleRank(desigA).compareTo(depotBottomRoleRank(desigB))
            if (roleCmp != 0) return roleCmp
        }

        val nameCmp = normalizeText(nameA).lowercase().compareTo(normalizeText(nameB).lowercase())
        if (nameCmp != 0) return nameCmp
        return codeA.trim().lowercase().compareTo(codeB.trim().lowercase())
    }

    fun sortMembersByArea(members: List<Member>): List<Member> {
        return members.sortedWith { a, b ->
            compareByTeamHierarchy(
                desigA = a.designation,
                areaA = a.area,
                depotA = a.depot,
                nameA = a.name,
                codeA = a.code,
                desigB = b.designation,
                areaB = b.area,
                depotB = b.depot,
                nameB = b.name,
                codeB = b.code
            )
        }
    }

    fun sortSummariesByHierarchy(
        summaries: List<MemberSalesDuesSummary>,
        members: List<Member>
    ): List<MemberSalesDuesSummary> {
        val memberById = members.associateBy { it.id }
        return summaries.sortedWith { a, b ->
            val memA = memberById[a.memberId]
            val memB = memberById[b.memberId]
            compareByTeamHierarchy(
                desigA = memA?.designation.orEmpty(),
                areaA = memA?.area ?: a.area,
                depotA = memA?.depot ?: a.depot,
                nameA = a.name,
                codeA = a.code,
                desigB = memB?.designation.orEmpty(),
                areaB = memB?.area ?: b.area,
                depotB = memB?.depot ?: b.depot,
                nameB = b.name,
                codeB = b.code
            )
        }
    }

    fun matchesSalesRecord(
        record: MonthlySalesRecord,
        memberCode: String,
        memberName: String
    ): Boolean {
        val cleanCode = memberCode.trim()
        val cleanName = normalizeText(memberName)
        val recCode = record.code.trim()
        val recName = normalizeText(record.name)
        val codeMatch = cleanCode.isNotEmpty() && recCode.equals(cleanCode, ignoreCase = true)
        val nameMatch = cleanName.isNotEmpty() && recName.equals(cleanName, ignoreCase = true)
        return codeMatch || nameMatch
    }

    fun matchesSubmissionToMember(
        entry: MemberTakaJoma,
        member: Member
    ): Boolean {
        if (member.id.isNotBlank() && entry.memberId == member.id) {
            return true
        }
        val allowIdentityFallback = entry.memberId.isBlank() || entry.memberId == "admin_manual"
        if (!allowIdentityFallback) return false

        val cleanMemberCode = member.code.trim()
        val cleanEntryCode = entry.code.trim()
        if (cleanMemberCode.isNotEmpty() && cleanEntryCode.equals(cleanMemberCode, ignoreCase = true)) {
            return true
        }
        val cleanMemberName = normalizeText(member.name)
        val cleanEntryName = normalizeText(entry.name)
        return cleanMemberName.isNotEmpty() && cleanEntryName.equals(cleanMemberName, ignoreCase = true)
    }

    fun calculateForMember(
        member: Member,
        monthlySales: List<MonthlySalesRecord>,
        submissions: List<MemberTakaJoma>
    ): MemberSalesDuesSummary {
        val matchedSales = monthlySales.filter { matchesSalesRecord(it, member.code, member.name) }
        // Informational only: TP sales never contributes to Dues
        val uploadedTpSales = matchedSales.sumOf { it.tpSales.coerceAtLeast(0.0) }
        // Dues is strictly calculated from TP+Vat (+ optional manual adjustment)
        val uploadedTpPlusVat = matchedSales.sumOf { it.tpPlusVat.coerceAtLeast(0.0) }
        val manualSales = member.salesAmount.coerceAtLeast(0.0)
        val totalSales = uploadedTpPlusVat + manualSales

        val matchedSubmissions = submissions.filter { matchesSubmissionToMember(it, member) }
        val approvedEntries = matchedSubmissions.filter { it.resolvedStatus == TakaJomaStatus.APPROVED }
        val pendingEntries = matchedSubmissions.filter { it.resolvedStatus == TakaJomaStatus.PENDING }
        val rejectedEntries = matchedSubmissions.filter { it.resolvedStatus == TakaJomaStatus.REJECTED }

        val approvedJoma = approvedEntries.sumOf { it.amount.coerceAtLeast(0.0) }
        val pendingJoma = pendingEntries.sumOf { it.amount.coerceAtLeast(0.0) }
        val rejectedJoma = rejectedEntries.sumOf { it.amount.coerceAtLeast(0.0) }

        val dues = (totalSales - approvedJoma).coerceAtLeast(0.0)
        val advance = (approvedJoma - totalSales).coerceAtLeast(0.0)

        return MemberSalesDuesSummary(
            memberId = member.id,
            code = member.code.trim(),
            name = member.name.trim(),
            area = member.area.trim(),
            depot = member.depot.trim(),
            uploadedTpSales = uploadedTpSales,
            uploadedSales = uploadedTpPlusVat,
            manualSales = manualSales,
            totalSales = totalSales,
            approvedJoma = approvedJoma,
            pendingJoma = pendingJoma,
            rejectedJoma = rejectedJoma,
            approvedCount = approvedEntries.size,
            pendingCount = pendingEntries.size,
            dues = dues,
            advance = advance
        )
    }

    fun buildAllMemberSummaries(
        members: List<Member>,
        monthlySales: List<MonthlySalesRecord>,
        submissions: List<MemberTakaJoma>
    ): List<MemberSalesDuesSummary> {
        val summaries = ArrayList<MemberSalesDuesSummary>(members.size + 8)
        val matchedSalesIds = hashSetOf<String>()
        val matchedSubmissionIds = hashSetOf<String>()

        // Pre-index monthly sales by normalized code and normalized name
        val salesByCode = HashMap<String, MutableList<IndexedValue<MonthlySalesRecord>>>(monthlySales.size)
        val salesByName = HashMap<String, MutableList<IndexedValue<MonthlySalesRecord>>>(monthlySales.size)
        monthlySales.forEachIndexed { idx, record ->
            val cleanCode = record.code.trim().uppercase()
            if (cleanCode.isNotEmpty()) {
                salesByCode.getOrPut(cleanCode) { ArrayList(2) }.add(IndexedValue(idx, record))
            }
            val cleanName = normalizeText(record.name).uppercase()
            if (cleanName.isNotEmpty()) {
                salesByName.getOrPut(cleanName) { ArrayList(2) }.add(IndexedValue(idx, record))
            }
        }

        // Pre-index submissions by memberId, plus fallback indexes for admin_manual/blank memberId
        val subsByMemberId = HashMap<String, MutableList<IndexedValue<MemberTakaJoma>>>(submissions.size)
        val fallbackSubsByCode = HashMap<String, MutableList<IndexedValue<MemberTakaJoma>>>(submissions.size / 2 + 4)
        val fallbackSubsByName = HashMap<String, MutableList<IndexedValue<MemberTakaJoma>>>(submissions.size / 2 + 4)
        submissions.forEachIndexed { idx, entry ->
            val mId = entry.memberId
            if (mId.isNotBlank()) {
                subsByMemberId.getOrPut(mId) { ArrayList(4) }.add(IndexedValue(idx, entry))
            }
            if (mId.isBlank() || mId == "admin_manual") {
                val cleanCode = entry.code.trim().uppercase()
                if (cleanCode.isNotEmpty()) {
                    fallbackSubsByCode.getOrPut(cleanCode) { ArrayList(2) }.add(IndexedValue(idx, entry))
                }
                val cleanName = normalizeText(entry.name).uppercase()
                if (cleanName.isNotEmpty()) {
                    fallbackSubsByName.getOrPut(cleanName) { ArrayList(2) }.add(IndexedValue(idx, entry))
                }
            }
        }

        val perMemberSaleSeen = HashSet<Int>()
        val perMemberSubSeen = HashSet<Int>()

        for (member in members) {
            val cleanCode = member.code.trim().uppercase()
            val cleanName = normalizeText(member.name).uppercase()

            val byCodeSales = if (cleanCode.isNotEmpty()) salesByCode[cleanCode] else null
            val byNameSales = if (cleanName.isNotEmpty()) salesByName[cleanName] else null
            val memberSales: List<MonthlySalesRecord> = when {
                byCodeSales == null && byNameSales == null -> emptyList()
                byCodeSales != null && byNameSales == null -> byCodeSales.map { it.value }
                byCodeSales == null && byNameSales != null -> byNameSales.map { it.value }
                else -> {
                    perMemberSaleSeen.clear()
                    val combined = ArrayList<IndexedValue<MonthlySalesRecord>>(
                        (byCodeSales?.size ?: 0) + (byNameSales?.size ?: 0)
                    )
                    byCodeSales?.forEach { item ->
                        if (perMemberSaleSeen.add(item.index)) combined.add(item)
                    }
                    byNameSales?.forEach { item ->
                        if (perMemberSaleSeen.add(item.index)) combined.add(item)
                    }
                    if (combined.size > 1) combined.sortBy { it.index }
                    combined.map { it.value }
                }
            }
            memberSales.forEach { matchedSalesIds.add(it.id) }

            val byIdSubs = if (member.id.isNotBlank()) subsByMemberId[member.id] else null
            val byFallbackCodeSubs = if (cleanCode.isNotEmpty()) fallbackSubsByCode[cleanCode] else null
            val byFallbackNameSubs = if (cleanName.isNotEmpty()) fallbackSubsByName[cleanName] else null
            val memberSubs: List<MemberTakaJoma> = when {
                byIdSubs == null && byFallbackCodeSubs == null && byFallbackNameSubs == null -> emptyList()
                byIdSubs != null && byFallbackCodeSubs == null && byFallbackNameSubs == null -> byIdSubs.map { it.value }
                else -> {
                    perMemberSubSeen.clear()
                    val combined = ArrayList<IndexedValue<MemberTakaJoma>>(
                        (byIdSubs?.size ?: 0) + (byFallbackCodeSubs?.size ?: 0) + (byFallbackNameSubs?.size ?: 0)
                    )
                    byIdSubs?.forEach { item ->
                        if (perMemberSubSeen.add(item.index)) combined.add(item)
                    }
                    byFallbackCodeSubs?.forEach { item ->
                        if (perMemberSubSeen.add(item.index)) combined.add(item)
                    }
                    byFallbackNameSubs?.forEach { item ->
                        if (perMemberSubSeen.add(item.index)) combined.add(item)
                    }
                    if (combined.size > 1) combined.sortBy { it.index }
                    combined.map { it.value }
                }
            }
            memberSubs.forEach { matchedSubmissionIds.add(it.id) }

            if (!member.isDistributionMember) {
                summaries.add(calculateForMember(member, memberSales, memberSubs))
            }
        }

        val unmatchedSales = monthlySales.filterNot { it.id in matchedSalesIds }
        val unmatchedSubs = submissions.filterNot { it.id in matchedSubmissionIds }

        val extraGroups = linkedMapOf<String, Pair<MutableList<MonthlySalesRecord>, MutableList<MemberTakaJoma>>>()
        val extraKeyByName = HashMap<String, String>(unmatchedSales.size)
        fun groupKey(code: String, name: String): String {
            val cleanCode = code.trim().uppercase()
            val cleanName = normalizeText(name).uppercase()
            return if (cleanCode.isNotEmpty()) "CODE:$cleanCode" else "NAME:$cleanName"
        }

        for (sale in unmatchedSales) {
            val key = groupKey(sale.code, sale.name)
            val pair = extraGroups.getOrPut(key) { mutableListOf<MonthlySalesRecord>() to mutableListOf() }
            pair.first.add(sale)
            val cleanName = normalizeText(sale.name).uppercase()
            if (cleanName.isNotEmpty() && cleanName !in extraKeyByName) {
                extraKeyByName[cleanName] = key
            }
        }
        for (sub in unmatchedSubs) {
            val key = groupKey(sub.code, sub.name)
            val existingKey = if (extraGroups.containsKey(key)) {
                key
            } else {
                val cleanSubName = normalizeText(sub.name).uppercase()
                val foundByName = if (cleanSubName.isNotEmpty()) extraKeyByName[cleanSubName] else null
                foundByName ?: if (cleanSubName.isNotEmpty() && extraGroups.containsKey("NAME:$cleanSubName")) {
                    "NAME:$cleanSubName"
                } else {
                    key
                }
            }
            val pair = extraGroups.getOrPut(existingKey) { mutableListOf<MonthlySalesRecord>() to mutableListOf() }
            pair.second.add(sub)
        }

        extraGroups.forEach { (key, pair) ->
            val salesRows = pair.first
            val subRows = pair.second
            val sampleCode = salesRows.firstOrNull { it.code.isNotBlank() }?.code
                ?: subRows.firstOrNull { it.code.isNotBlank() }?.code.orEmpty()
            val sampleName = salesRows.firstOrNull { it.name.isNotBlank() }?.name
                ?: subRows.firstOrNull { it.name.isNotBlank() }?.name.orEmpty()
            val sampleArea = subRows.firstOrNull { it.area.isNotBlank() }?.area.orEmpty()
            val sampleDepot = subRows.firstOrNull { it.depot.isNotBlank() }?.depot.orEmpty()

            val totalTpSales = salesRows.sumOf { it.tpSales.coerceAtLeast(0.0) }
            // Dues uses TP+Vat only, never TP sales
            val totalTpPlusVat = salesRows.sumOf { it.tpPlusVat.coerceAtLeast(0.0) }
            val approvedEntries = subRows.filter { it.resolvedStatus == TakaJomaStatus.APPROVED }
            val pendingEntries = subRows.filter { it.resolvedStatus == TakaJomaStatus.PENDING }
            val rejectedEntries = subRows.filter { it.resolvedStatus == TakaJomaStatus.REJECTED }
            val approvedJoma = approvedEntries.sumOf { it.amount.coerceAtLeast(0.0) }
            val pendingJoma = pendingEntries.sumOf { it.amount.coerceAtLeast(0.0) }
            val rejectedJoma = rejectedEntries.sumOf { it.amount.coerceAtLeast(0.0) }

            summaries.add(
                MemberSalesDuesSummary(
                    memberId = "unlinked_$key",
                    code = sampleCode.trim(),
                    name = sampleName.trim().ifBlank { sampleCode.trim() },
                    area = sampleArea.trim(),
                    depot = sampleDepot.trim(),
                    uploadedTpSales = totalTpSales,
                    uploadedSales = totalTpPlusVat,
                    manualSales = 0.0,
                    totalSales = totalTpPlusVat,
                    approvedJoma = approvedJoma,
                    pendingJoma = pendingJoma,
                    rejectedJoma = rejectedJoma,
                    approvedCount = approvedEntries.size,
                    pendingCount = pendingEntries.size,
                    dues = (totalTpPlusVat - approvedJoma).coerceAtLeast(0.0),
                    advance = (approvedJoma - totalTpPlusVat).coerceAtLeast(0.0)
                )
            )
        }

        return summaries.sortedWith(
            compareByDescending<MemberSalesDuesSummary> { it.dues }
                .thenByDescending { it.totalSales }
                .thenBy { it.name.lowercase() }
        )
    }

    fun calculateTotals(summaries: List<MemberSalesDuesSummary>): MemberSalesDuesTotals {
        return MemberSalesDuesTotals(
            totalTpSales = summaries.sumOf { it.uploadedTpSales },
            totalSales = summaries.sumOf { it.totalSales },
            totalApprovedJoma = summaries.sumOf { it.approvedJoma },
            totalPendingJoma = summaries.sumOf { it.pendingJoma },
            totalDues = summaries.sumOf { it.dues },
            totalAdvance = summaries.sumOf { it.advance }
        )
    }

    fun calculateDepositsSalesNetSummary(
        members: List<Member>,
        monthlySales: List<MonthlySalesRecord>,
        submissions: List<MemberTakaJoma>,
        precomputedSummaries: List<MemberSalesDuesSummary>? = null
    ): DepositsSalesNetSummary {
        var totalDeposits = 0.0
        var pendingDeposits = 0.0
        var approvedCount = 0
        for (entry in submissions) {
            when (entry.resolvedStatus) {
                TakaJomaStatus.APPROVED -> {
                    totalDeposits += entry.amount.coerceAtLeast(0.0)
                    approvedCount++
                }
                TakaJomaStatus.PENDING -> {
                    pendingDeposits += entry.amount.coerceAtLeast(0.0)
                }
                TakaJomaStatus.REJECTED -> Unit
            }
        }
        val summaries = precomputedSummaries ?: buildAllMemberSummaries(members, monthlySales, submissions)
        val totalDues = summaries.sumOf { it.dues }

        val hasExplicitMpo = members.any { ReportAnalyticsCalculator.isMpoDesignation(it.designation) }
        val hasAnyHierarchyRole = hasExplicitMpo || members.any {
            ReportAnalyticsCalculator.isAmDesignation(it.designation) ||
                ReportAnalyticsCalculator.isAsmDesignation(it.designation) ||
                ReportAnalyticsCalculator.isRscDesignation(it.designation) ||
                ReportAnalyticsCalculator.isRsmDesignation(designation = it.designation)
        }

        val allMpoTpPlusVatSales = when {
            hasExplicitMpo -> {
                val mpoIds = members
                    .filter { ReportAnalyticsCalculator.isMpoDesignation(it.designation) }
                    .mapTo(HashSet()) { it.id }
                summaries
                    .filter { it.memberId in mpoIds }
                    .sumOf { it.totalSales.coerceAtLeast(0.0) }
            }
            hasAnyHierarchyRole -> {
                val managerIds = members
                    .filter {
                        ReportAnalyticsCalculator.isAmDesignation(it.designation) ||
                            ReportAnalyticsCalculator.isAsmDesignation(it.designation) ||
                            ReportAnalyticsCalculator.isRscDesignation(it.designation) ||
                            ReportAnalyticsCalculator.isRsmDesignation(it.designation)
                    }
                    .mapTo(HashSet()) { it.id }
                summaries
                    .filter { it.memberId !in managerIds }
                    .sumOf { it.totalSales.coerceAtLeast(0.0) }
            }
            else -> {
                monthlySales.sumOf { it.tpPlusVat.coerceAtLeast(0.0) } +
                    members.sumOf { it.salesAmount.coerceAtLeast(0.0) }
            }
        }

        return DepositsSalesNetSummary(
            totalDeposits = totalDeposits,
            pendingDeposits = pendingDeposits,
            totalSales = allMpoTpPlusVatSales,
            totalDues = totalDues,
            netBalance = allMpoTpPlusVatSales,
            approvedDepositCount = approvedCount,
            salesRecordCount = monthlySales.size
        )
    }

    fun buildDayWiseDepositSummaries(
        submissions: List<MemberTakaJoma>
    ): List<DayWiseDepositSummary> {
        return submissions
            .filter { it.resolvedStatus != TakaJomaStatus.REJECTED }
            .groupBy { it.date.trim().ifBlank { "Unknown" } }
            .entries
            .sortedByDescending { it.key }
            .map { (date, entries) ->
                val approvedEntries = entries.filter { it.resolvedStatus == TakaJomaStatus.APPROVED }
                val pendingEntries = entries.filter { it.resolvedStatus == TakaJomaStatus.PENDING }
                val approvedAmount = approvedEntries.sumOf { it.amount.coerceAtLeast(0.0) }
                val pendingAmount = pendingEntries.sumOf { it.amount.coerceAtLeast(0.0) }
                val memberKeys = entries.mapNotNull { entry ->
                    entry.memberId.ifBlank { entry.code.ifBlank { entry.name } }
                        .trim()
                        .lowercase()
                        .takeIf { it.isNotEmpty() }
                }.distinct()
                DayWiseDepositSummary(
                    date = date,
                    approvedAmount = approvedAmount,
                    pendingAmount = pendingAmount,
                    totalAmount = approvedAmount + pendingAmount,
                    approvedCount = approvedEntries.size,
                    pendingCount = pendingEntries.size,
                    entryCount = entries.size,
                    memberCount = memberKeys.size.coerceAtLeast(1),
                    entries = entries
                )
            }
    }
}
