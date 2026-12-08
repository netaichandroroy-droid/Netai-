package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SupervisorAccount
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AreaManagerRoleFilter
import com.example.model.AsmNameReportScope
import com.example.model.BanglaFormatters
import com.example.model.HisabTransaction
import com.example.model.Member
import com.example.model.MemberSalesDuesCalculator
import com.example.model.MemberTakaJoma
import com.example.model.MonthlySalesRecord
import com.example.model.ReportAnalyticsCalculator
import com.example.model.ReportCategory
import com.example.model.ReportPeriodScope
import com.example.model.TakaJomaStatus
import com.example.model.TxType
import com.example.ui.components.DepotTeamHierarchyCard
import com.example.ui.components.DepotWiseHierarchySectionHeader
import com.example.ui.components.GlossyInnerMetricTile
import com.example.ui.components.GlossyNeonIconOrb
import com.example.ui.components.GroupedWiseReportSection
import com.example.ui.components.MpoWiseReportSection
import com.example.ui.components.glossyMetallicSurface
import com.example.ui.components.hisab3DButtonSurface
import com.example.ui.theme.BrandDeep
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.ExpenseCrimson
import com.example.ui.theme.GlassTextPrimary
import com.example.ui.theme.GlassTextSecondary
import com.example.ui.theme.IncomeEmerald
import com.example.ui.theme.NagadAccent
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonPurple
import java.util.Calendar
import java.util.Locale

@Composable
fun ReportsScreen(
    transactions: List<HisabTransaction>,
    selectedMonth: String,
    onShiftMonth: (Int) -> Unit,
    onExportPicture: () -> Unit,
    modifier: Modifier = Modifier,
    members: List<Member> = emptyList(),
    monthlySales: List<MonthlySalesRecord> = emptyList(),
    memberTakaJomaList: List<MemberTakaJoma> = emptyList(),
    selectedCategory: ReportCategory = ReportCategory.MONTHLY,
    isDetailOpen: Boolean = true,
    periodScope: ReportPeriodScope = ReportPeriodScope.SELECTED_MONTH,
    asmNameScope: AsmNameReportScope = AsmNameReportScope.DEPOT_TEAM,
    areaRoleFilter: AreaManagerRoleFilter = AreaManagerRoleFilter.ALL,
    onSelectCategory: (ReportCategory) -> Unit = {},
    onSelectPeriodScope: (ReportPeriodScope) -> Unit = {},
    onSelectAsmNameScope: (AsmNameReportScope) -> Unit = {},
    onSelectAreaRoleFilter: (AreaManagerRoleFilter) -> Unit = {},
    onBackToReportCards: () -> Unit = {},
    isLoading: Boolean = false
) {
    val monthItems = remember(transactions, selectedMonth) {
        transactions.filter { it.date.startsWith(selectedMonth) }
    }
    val monthIncome = remember(monthItems) {
        monthItems.filter { it.resolvedType == TxType.INCOME }.sumOf { it.amount }
    }
    val monthExpense = remember(monthItems) {
        monthItems.filter { it.resolvedType == TxType.EXPENSE }.sumOf { it.amount }
    }
    val totalVolume = monthIncome + monthExpense
    val incomeRatio by animateFloatAsState(
        targetValue = if (totalVolume > 0) (monthIncome / totalVolume).toFloat() else 0f,
        label = "incomeRatio"
    )
    val expenseRatio by animateFloatAsState(
        targetValue = if (totalVolume > 0) (monthExpense / totalVolume).toFloat() else 0f,
        label = "expenseRatio"
    )
    val topExpenseCategories = remember(monthItems) {
        monthItems
            .filter { it.resolvedType == TxType.EXPENSE }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries
            .sortedByDescending { it.value }
            .take(5)
    }

    val monthSalesList = remember(monthlySales, selectedMonth) {
        monthlySales.filter { it.yearMonth == selectedMonth }
    }
    val monthTpSales = remember(monthSalesList) { monthSalesList.sumOf { it.tpSales } }
    val monthTpPlusVat = remember(monthSalesList) { monthSalesList.sumOf { it.tpPlusVat } }
    val monthApprovedJoma = remember(memberTakaJomaList, selectedMonth) {
        memberTakaJomaList
            .filter { it.date.startsWith(selectedMonth) && it.resolvedStatus == TakaJomaStatus.APPROVED }
            .sumOf { it.amount }
    }
    val monthPendingJoma = remember(memberTakaJomaList, selectedMonth) {
        memberTakaJomaList
            .filter { it.date.startsWith(selectedMonth) && it.resolvedStatus == TakaJomaStatus.PENDING }
            .sumOf { it.amount }
    }

    val allScopedItems = remember(
        members,
        monthlySales,
        memberTakaJomaList,
        selectedMonth,
        periodScope
    ) {
        ReportAnalyticsCalculator.buildScopedMemberItems(
            members = members,
            monthlySales = monthlySales,
            submissions = memberTakaJomaList,
            selectedMonth = selectedMonth,
            periodScope = periodScope
        )
    }

    val mpoReportResult = remember(allScopedItems) {
        ReportAnalyticsCalculator.buildMpoReportFromItems(
            allItems = allScopedItems,
            onlyMpoDesignation = true
        )
    }
    val filteredMpoItems = mpoReportResult.items
    val mpoTotals = remember(filteredMpoItems) {
        ReportAnalyticsCalculator.calculateMemberTotals(filteredMpoItems)
    }

    val asmDepotGroupsAll = remember(allScopedItems) {
        ReportAnalyticsCalculator.buildAsmDepotWiseReportFromItems(allScopedItems)
    }
    val asmDepotTotals = remember(asmDepotGroupsAll) {
        ReportAnalyticsCalculator.calculateGroupTotals(asmDepotGroupsAll)
    }

    val asmNameReport = remember(allScopedItems, asmNameScope) {
        ReportAnalyticsCalculator.buildAsmNameWiseReportFromItems(
            allItems = allScopedItems,
            scopeMode = asmNameScope
        )
    }
    val asmNameTotals = remember(asmNameReport) {
        ReportAnalyticsCalculator.calculateGroupTotals(asmNameReport.rows)
    }

    val areaRoleReport = remember(allScopedItems, areaRoleFilter) {
        ReportAnalyticsCalculator.buildAreaRoleWiseReportFromItems(
            allItems = allScopedItems,
            roleFilter = areaRoleFilter
        )
    }
    val amTotals = remember(areaRoleReport) {
        ReportAnalyticsCalculator.calculateGroupTotals(areaRoleReport.rows)
    }

    val regionGroupsAll = remember(allScopedItems) {
        ReportAnalyticsCalculator.buildRegionWiseReportFromItems(allScopedItems)
    }
    val regionTotals = remember(regionGroupsAll) {
        ReportAnalyticsCalculator.calculateGroupTotals(regionGroupsAll)
    }

    val incomeColor = IncomeEmerald
    val expenseColor = ExpenseCrimson

    if (!isDetailOpen) {
        val mpoOverviewTotals = mpoTotals
        val asmDepotOverviewTotals = asmDepotTotals
        val asmNameOverviewTotals = asmNameTotals
        val areaOverviewTotals = amTotals
        val regionOverviewTotals = regionTotals

        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 4.dp)
                .testTag("report_selection_screen")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .glossyMetallicSurface(
                        shape = RoundedCornerShape(20.dp),
                        accentColor = NeonCyan,
                        secondaryGlow = NeonEmerald,
                        borderWidth = 1.6.dp,
                        isHero = true
                    )
                    .testTag("report_selection_unified_card")
            ) {
                CompositionLocalProvider(LocalContentColor provides GlassTextPrimary) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (isLoading) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .testTag("reports_firebase_loading_indicator"),
                                    strokeWidth = 2.dp,
                                    color = NeonCyan
                                )
                                Text(
                                    text = "Loading report data...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GlassTextSecondary
                                )
                            }
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                        CompactReportCalendarBar(
                            selectedMonth = selectedMonth,
                            periodScope = periodScope,
                            onShiftMonth = onShiftMonth,
                            onSelectPeriodScope = onSelectPeriodScope,
                            embeddedInOuterCard = true
                        )

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )

                        val monthNet = monthIncome - monthExpense
                        ReportCategoryFullCard(
                            category = ReportCategory.MONTHLY,
                            badgeText = BanglaFormatters.formatBanglaMonth(selectedMonth),
                            badgeColor = BrandDeep,
                            kpi1Label = "Income",
                            kpi1Value = BanglaFormatters.formatBdt(monthIncome),
                            kpi1Color = incomeColor,
                            kpi2Label = "Expense",
                            kpi2Value = BanglaFormatters.formatBdt(monthExpense),
                            kpi2Color = expenseColor,
                            kpi3Label = "Net",
                            kpi3Value = BanglaFormatters.formatBdt(monthNet),
                            kpi3Color = if (monthNet >= 0.0) incomeColor else expenseColor,
                            embeddedInOuterCard = true,
                            onClick = { onSelectCategory(ReportCategory.MONTHLY) }
                        )

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )

                        ReportCategoryFullCard(
                            category = ReportCategory.MPO_WISE,
                            badgeText = "${mpoOverviewTotals.collectionPercent}%",
                            badgeColor = incomeColor,
                            kpi1Label = "TP+VAT sales",
                            kpi1Value = BanglaFormatters.formatBdt(mpoOverviewTotals.totalTpPlusVat),
                            kpi1Color = MaterialTheme.colorScheme.primary,
                            kpi2Label = "Deposit",
                            kpi2Value = BanglaFormatters.formatBdt(mpoOverviewTotals.approvedJoma),
                            kpi2Color = incomeColor,
                            kpi3Label = "Dues",
                            kpi3Value = BanglaFormatters.formatBdt(mpoOverviewTotals.dues),
                            kpi3Color = if (mpoOverviewTotals.dues > 0.0) expenseColor else incomeColor,
                            embeddedInOuterCard = true,
                            onClick = { onSelectCategory(ReportCategory.MPO_WISE) }
                        )

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )

                        ReportCategoryFullCard(
                            category = ReportCategory.ASM_DEPOT_WISE,
                            badgeText = "${asmDepotOverviewTotals.collectionPercent}%",
                            badgeColor = incomeColor,
                            kpi1Label = "TP+VAT sales",
                            kpi1Value = BanglaFormatters.formatBdt(asmDepotOverviewTotals.totalTpPlusVat),
                            kpi1Color = MaterialTheme.colorScheme.primary,
                            kpi2Label = "Deposit",
                            kpi2Value = BanglaFormatters.formatBdt(asmDepotOverviewTotals.approvedJoma),
                            kpi2Color = incomeColor,
                            kpi3Label = "Dues",
                            kpi3Value = BanglaFormatters.formatBdt(asmDepotOverviewTotals.dues),
                            kpi3Color = if (asmDepotOverviewTotals.dues > 0.0) expenseColor else incomeColor,
                            embeddedInOuterCard = true,
                            onClick = { onSelectCategory(ReportCategory.ASM_DEPOT_WISE) }
                        )

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )

                        ReportCategoryFullCard(
                            category = ReportCategory.ASM_NAME_WISE,
                            badgeText = "${asmNameOverviewTotals.collectionPercent}%",
                            badgeColor = incomeColor,
                            kpi1Label = "TP+VAT sales",
                            kpi1Value = BanglaFormatters.formatBdt(asmNameOverviewTotals.totalTpPlusVat),
                            kpi1Color = MaterialTheme.colorScheme.primary,
                            kpi2Label = "Deposit",
                            kpi2Value = BanglaFormatters.formatBdt(asmNameOverviewTotals.approvedJoma),
                            kpi2Color = incomeColor,
                            kpi3Label = "Dues",
                            kpi3Value = BanglaFormatters.formatBdt(asmNameOverviewTotals.dues),
                            kpi3Color = if (asmNameOverviewTotals.dues > 0.0) expenseColor else incomeColor,
                            embeddedInOuterCard = true,
                            onClick = { onSelectCategory(ReportCategory.ASM_NAME_WISE) }
                        )

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )

                        ReportCategoryFullCard(
                            category = ReportCategory.AM_WISE,
                            badgeText = "${areaOverviewTotals.collectionPercent}%",
                            badgeColor = incomeColor,
                            kpi1Label = "TP+VAT sales",
                            kpi1Value = BanglaFormatters.formatBdt(areaOverviewTotals.totalTpPlusVat),
                            kpi1Color = MaterialTheme.colorScheme.primary,
                            kpi2Label = "Deposit",
                            kpi2Value = BanglaFormatters.formatBdt(areaOverviewTotals.approvedJoma),
                            kpi2Color = incomeColor,
                            kpi3Label = "Dues",
                            kpi3Value = BanglaFormatters.formatBdt(areaOverviewTotals.dues),
                            kpi3Color = if (areaOverviewTotals.dues > 0.0) expenseColor else incomeColor,
                            embeddedInOuterCard = true,
                            onClick = { onSelectCategory(ReportCategory.AM_WISE) }
                        )

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )

                        ReportCategoryFullCard(
                            category = ReportCategory.REGION_WISE,
                            badgeText = "${regionOverviewTotals.collectionPercent}%",
                            badgeColor = incomeColor,
                            kpi1Label = "TP+VAT sales",
                            kpi1Value = BanglaFormatters.formatBdt(regionOverviewTotals.totalTpPlusVat),
                            kpi1Color = MaterialTheme.colorScheme.primary,
                            kpi2Label = "Deposit",
                            kpi2Value = BanglaFormatters.formatBdt(regionOverviewTotals.approvedJoma),
                            kpi2Color = incomeColor,
                            kpi3Label = "Dues",
                            kpi3Value = BanglaFormatters.formatBdt(regionOverviewTotals.dues),
                            kpi3Color = if (regionOverviewTotals.dues > 0.0) expenseColor else incomeColor,
                            embeddedInOuterCard = true,
                            onClick = { onSelectCategory(ReportCategory.REGION_WISE) }
                        )
                    }
                }
            }
        }
        return
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .glossyMetallicSurface(
                shape = RoundedCornerShape(22.dp),
                accentColor = reportCategoryGlowColor(selectedCategory),
                secondaryGlow = NeonCyan
            )
            .testTag("report_full_page_card_${selectedCategory.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(18.dp)
                            .testTag("reports_firebase_loading_indicator"),
                        strokeWidth = 2.dp,
                        color = NeonCyan
                    )
                    Text(
                        text = "Loading report data...",
                        style = MaterialTheme.typography.bodySmall,
                        color = GlassTextSecondary
                    )
                }
                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = Color.White.copy(alpha = 0.14f)
                )
            }
            if (selectedCategory == ReportCategory.MONTHLY) {
                // Dedicated Full Report Card Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBackToReportCards,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("report_subpage_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "All Reports",
                            tint = BrandDeep
                        )
                    }

                    GlossyNeonIconOrb(
                        icon = reportCategoryIcon(selectedCategory),
                        contentDescription = null,
                        glowColor = reportCategoryGlowColor(selectedCategory),
                        iconTint = Color.White,
                        size = 38.dp,
                        iconSize = 19.dp
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Text(
                        text = selectedCategory.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.32f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onBackToReportCards)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GridView,
                                contentDescription = "All Reports",
                                tint = BrandDeep,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "All Reports",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BrandDeep
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = Color.White.copy(alpha = 0.14f)
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("reports_detail_lazy_column"),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (selectedCategory == ReportCategory.MONTHLY) {
                    // Month & Period Controls integrated inside the full card
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (selectedCategory != ReportCategory.MONTHLY) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReportPeriodScope.entries.forEach { scope ->
                                    val isSelected = periodScope == scope
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { onSelectPeriodScope(scope) },
                                        label = { Text(scope.bnLabel) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("report_period_${scope.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        if (selectedCategory == ReportCategory.MONTHLY || periodScope == ReportPeriodScope.SELECTED_MONTH) {
                            if (selectedCategory != ReportCategory.MONTHLY) {
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.10f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    IconButton(
                                        onClick = { onShiftMonth(-1) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("prev_month_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                            contentDescription = "Previous Month"
                                        )
                                    }
                                    Text(
                                        text = BanglaFormatters.formatBanglaMonth(selectedMonth),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    IconButton(
                                        onClick = { onShiftMonth(1) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("next_month_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = "Next Month"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

                when (selectedCategory) {
                    ReportCategory.MONTHLY -> {
                        item {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ReportStatBox(
                                        label = stringResource(R.string.month_income),
                                        value = BanglaFormatters.formatBdt(monthIncome),
                                        valueColor = incomeColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ReportStatBox(
                                        label = stringResource(R.string.month_expense),
                                        value = BanglaFormatters.formatBdt(monthExpense),
                                        valueColor = expenseColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = stringResource(R.string.income_vs_expense),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(10.dp))

                                ComparisonBarRow(
                                    label = "Income",
                                    amount = BanglaFormatters.formatBdt(monthIncome),
                                    fraction = incomeRatio,
                                    barColor = BrandPrimary
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                ComparisonBarRow(
                                    label = "Expense",
                                    amount = BanglaFormatters.formatBdt(monthExpense),
                                    fraction = expenseRatio,
                                    barColor = expenseColor
                                )
                            }
                        }

                        item {
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = Color.White.copy(alpha = 0.14f)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Monthly Sales & Deposit Summary",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ReportStatBox(
                                    label = "TP sales",
                                    value = BanglaFormatters.formatBdt(monthTpSales),
                                    valueColor = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportStatBox(
                                    label = "TP+VAT sales",
                                    value = BanglaFormatters.formatBdt(monthTpPlusVat),
                                    valueColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ReportStatBox(
                                    label = "Approved Deposit",
                                    value = BanglaFormatters.formatBdt(monthApprovedJoma),
                                    valueColor = IncomeEmerald,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportStatBox(
                                    label = "Pending Deposit",
                                    value = BanglaFormatters.formatBdt(monthPendingJoma),
                                    valueColor = NagadAccent,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (topExpenseCategories.isNotEmpty()) {
                            item {
                                HorizontalDivider(
                                    thickness = 0.8.dp,
                                    color = Color.White.copy(alpha = 0.14f)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Expense Breakdown by Category",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                topExpenseCategories.forEach { (category, amount) ->
                                    val ratio = if (monthExpense > 0) (amount / monthExpense).toFloat() else 0f
                                    ComparisonBarRow(
                                        label = category,
                                        amount = BanglaFormatters.formatBdt(amount),
                                        fraction = ratio,
                                        barColor = expenseColor,
                                        labelWidthDp = 96
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                }
                            }
                        }

                        item {
                            ExportReportPictureButton(
                                buttonLabel = stringResource(R.string.download_picture),
                                onExportPicture = onExportPicture
                            )
                        }
                    }

                    ReportCategory.MPO_WISE -> {
                        item {
                            MpoWiseReportSection(
                                items = filteredMpoItems,
                                totals = mpoTotals,
                                embedInFullCard = true
                            )
                        }
                        item {
                            ExportReportPictureButton(
                                buttonLabel = "Download MPO Report (PNG)",
                                onExportPicture = onExportPicture
                            )
                        }
                    }

                    ReportCategory.ASM_DEPOT_WISE -> {
                        item {
                            GroupedWiseReportSection(
                                category = ReportCategory.ASM_DEPOT_WISE,
                                groups = asmDepotGroupsAll,
                                totals = asmDepotTotals,
                                embedInFullCard = true,
                                showInlineDepotCards = false
                            )
                        }
                        if (asmDepotGroupsAll.isNotEmpty()) {
                            item {
                                Spacer(modifier = Modifier.height(6.dp))
                                DepotWiseHierarchySectionHeader()
                            }
                            items(
                                items = asmDepotGroupsAll,
                                key = { "depot_team_card_${it.key}" }
                            ) { group ->
                                DepotTeamHierarchyCard(group = group)
                            }
                        }
                        item {
                            ExportReportPictureButton(
                                buttonLabel = "Download ASM Depot Report (PNG)",
                                onExportPicture = onExportPicture
                            )
                        }
                    }

                    ReportCategory.ASM_NAME_WISE -> {
                        item {
                            GroupedWiseReportSection(
                                category = ReportCategory.ASM_NAME_WISE,
                                groups = asmNameReport.rows,
                                totals = asmNameTotals,
                                embedInFullCard = true
                            )
                        }
                        item {
                            ExportReportPictureButton(
                                buttonLabel = "Download ASM Name Report (PNG)",
                                onExportPicture = onExportPicture
                            )
                        }
                    }

                    ReportCategory.AM_WISE -> {
                        item {
                            GroupedWiseReportSection(
                                category = ReportCategory.AM_WISE,
                                groups = areaRoleReport.rows,
                                totals = amTotals,
                                embedInFullCard = true
                            )
                        }
                        item {
                            ExportReportPictureButton(
                                buttonLabel = "Download ${areaRoleFilter.roleTitle} Area Report (PNG)",
                                onExportPicture = onExportPicture
                            )
                        }
                    }

                    ReportCategory.REGION_WISE -> {
                        item {
                            GroupedWiseReportSection(
                                category = ReportCategory.REGION_WISE,
                                groups = regionGroupsAll,
                                totals = regionTotals,
                                embedInFullCard = true
                            )
                        }
                        item {
                            ExportReportPictureButton(
                                buttonLabel = "Download Region Report (PNG)",
                                onExportPicture = onExportPicture
                            )
                        }
                    }
                }
            }
        }
    }
}

fun reportCategoryIcon(category: ReportCategory): ImageVector = when (category) {
    ReportCategory.MONTHLY -> Icons.Outlined.CalendarMonth
    ReportCategory.MPO_WISE -> Icons.Outlined.Badge
    ReportCategory.ASM_DEPOT_WISE -> Icons.Outlined.Storefront
    ReportCategory.ASM_NAME_WISE -> Icons.Outlined.ManageAccounts
    ReportCategory.AM_WISE -> Icons.Outlined.SupervisorAccount
    ReportCategory.REGION_WISE -> Icons.Outlined.Public
}

@Composable
private fun ExportReportPictureButton(
    buttonLabel: String,
    onExportPicture: () -> Unit
) {
    Button(
        onClick = onExportPicture,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .hisab3DButtonSurface(accentColor = NeonCyan, cornerRadius = 12.dp)
            .testTag("reports_export_picture_button"),
        shape = RoundedCornerShape(12.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Image,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(buttonLabel)
    }
}

@Composable
private fun ReportStatBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    GlossyInnerMetricTile(
        modifier = modifier,
        accentColor = valueColor,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor
            )
        }
    }
}

@Composable
private fun ComparisonBarRow(
    label: String,
    amount: String,
    fraction: Float,
    barColor: Color,
    labelWidthDp: Int = 48
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(labelWidthDp.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(barColor)
            )
        }
        Text(
            text = amount,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

fun reportCategoryGlowColor(category: ReportCategory): Color = when (category) {
    ReportCategory.MONTHLY -> NeonCyan
    ReportCategory.MPO_WISE -> NeonEmerald
    ReportCategory.ASM_DEPOT_WISE -> NeonGold
    ReportCategory.ASM_NAME_WISE -> NeonPurple
    ReportCategory.AM_WISE -> NeonCyan
    ReportCategory.REGION_WISE -> NeonEmerald
}

@Composable
private fun ReportGlassCard(
    modifier: Modifier = Modifier,
    accentColor: Color = NeonCyan,
    embeddedInOuterCard: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val cardShape = RoundedCornerShape(20.dp)
    val outerModifier = if (embeddedInOuterCard) {
        modifier.fillMaxWidth()
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .glossyMetallicSurface(
                shape = cardShape,
                accentColor = accentColor,
                secondaryGlow = accentColor
            )
    }
    Box(modifier = outerModifier) {
        val clipShape = if (embeddedInOuterCard) RoundedCornerShape(14.dp) else cardShape
        val columnModifier = Modifier
            .fillMaxWidth()
            .clip(clipShape)
            .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }
            .padding(horizontal = 12.dp, vertical = 9.dp)

        Column(
            modifier = columnModifier,
            content = content
        )
    }
}

@Composable
private fun ReportCategoryFullCard(
    category: ReportCategory,
    badgeText: String,
    badgeColor: Color,
    kpi1Label: String,
    kpi1Value: String,
    kpi1Color: Color,
    kpi2Label: String,
    kpi2Value: String,
    kpi2Color: Color,
    kpi3Label: String,
    kpi3Value: String,
    kpi3Color: Color,
    embeddedInOuterCard: Boolean = false,
    onClick: () -> Unit
) {
    val glowColor = reportCategoryGlowColor(category)
    ReportGlassCard(
        modifier = Modifier.testTag(category.menuTestTag),
        accentColor = glowColor,
        embeddedInOuterCard = embeddedInOuterCard,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlossyNeonIconOrb(
                icon = reportCategoryIcon(category),
                contentDescription = null,
                glowColor = glowColor,
                iconTint = Color.White,
                size = 38.dp,
                iconSize = 19.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = badgeColor.copy(alpha = 0.16f),
                border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.45f))
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open ${category.title}",
                tint = BrandDeep,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.height(7.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OverviewMiniKpi(
                label = kpi1Label,
                value = kpi1Value,
                valueColor = kpi1Color,
                accentColor = glowColor,
                modifier = Modifier.weight(1f)
            )
            OverviewMiniKpi(
                label = kpi2Label,
                value = kpi2Value,
                valueColor = kpi2Color,
                accentColor = NeonEmerald,
                modifier = Modifier.weight(1f)
            )
            OverviewMiniKpi(
                label = kpi3Label,
                value = kpi3Value,
                valueColor = kpi3Color,
                accentColor = kpi3Color,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun OverviewMiniKpi(
    label: String,
    value: String,
    valueColor: Color,
    accentColor: Color = NeonCyan,
    modifier: Modifier = Modifier
) {
    GlossyInnerMetricTile(
        modifier = modifier,
        accentColor = accentColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompactReportCalendarBar(
    selectedMonth: String,
    periodScope: ReportPeriodScope,
    onShiftMonth: (Int) -> Unit,
    onSelectPeriodScope: (ReportPeriodScope) -> Unit,
    embeddedInOuterCard: Boolean = false,
    modifier: Modifier = Modifier
) {
    var showCalendarDialog by remember { mutableStateOf(false) }

    val parsedParts = remember(selectedMonth) {
        val parts = selectedMonth.split("-")
        val defaultYear = Calendar.getInstance(Locale.US).get(Calendar.YEAR)
        val year = parts.getOrNull(0)?.toIntOrNull() ?: defaultYear
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1).coerceIn(1, 12)
        year to month
    }
    val currentYear = parsedParts.first
    val currentMonth = parsedParts.second

    val barShape = RoundedCornerShape(18.dp)
    val barModifier = if (embeddedInOuterCard) {
        modifier
            .fillMaxWidth()
            .testTag("compact_report_calendar_bar")
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .glossyMetallicSurface(
                shape = barShape,
                accentColor = NeonCyan,
                secondaryGlow = NeonCyan
            )
            .testTag("compact_report_calendar_bar")
    }
    Box(modifier = barModifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(barShape)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showCalendarDialog = true }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("overview_calendar_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = "Open Calendar",
                    tint = BrandDeep,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (periodScope == ReportPeriodScope.ALL_TIME) {
                        "All Months (Total)"
                    } else {
                        BanglaFormatters.formatBanglaMonth(selectedMonth)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = {
                    if (periodScope != ReportPeriodScope.SELECTED_MONTH) {
                        onSelectPeriodScope(ReportPeriodScope.SELECTED_MONTH)
                    }
                    onShiftMonth(-1)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("overview_prev_month_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous Month",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            IconButton(
                onClick = {
                    if (periodScope != ReportPeriodScope.SELECTED_MONTH) {
                        onSelectPeriodScope(ReportPeriodScope.SELECTED_MONTH)
                    }
                    onShiftMonth(1)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("overview_next_month_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next Month",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (periodScope == ReportPeriodScope.ALL_TIME) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color.White.copy(alpha = 0.10f)
                },
                border = BorderStroke(
                    width = 0.8.dp,
                    color = if (periodScope == ReportPeriodScope.ALL_TIME) {
                        BrandDeep.copy(alpha = 0.55f)
                    } else {
                        Color.White.copy(alpha = 0.22f)
                    }
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        onSelectPeriodScope(
                            if (periodScope == ReportPeriodScope.ALL_TIME) {
                                ReportPeriodScope.SELECTED_MONTH
                            } else {
                                ReportPeriodScope.ALL_TIME
                            }
                        )
                    }
                    .testTag("overview_scope_toggle")
            ) {
                Text(
                    text = if (periodScope == ReportPeriodScope.ALL_TIME) "All" else "Month",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }

    if (showCalendarDialog) {
        var pickerYear by remember(selectedMonth) { mutableIntStateOf(currentYear) }
        val shortMonths = remember {
            listOf(
                "Jan", "Feb", "Mar", "Apr",
                "May", "Jun", "Jul", "Aug",
                "Sep", "Oct", "Nov", "Dec"
            )
        }
        AlertDialog(
            onDismissRequest = { showCalendarDialog = false },
            modifier = Modifier.testTag("report_calendar_dialog"),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { pickerYear -= 1 },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous Year"
                        )
                    }
                    Text(
                        text = pickerYear.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { pickerYear += 1 },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next Year"
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (row in 0 until 3) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (col in 0 until 4) {
                                val monthNumber = row * 4 + col + 1
                                val isCurrentSelection = periodScope == ReportPeriodScope.SELECTED_MONTH &&
                                    pickerYear == currentYear &&
                                    monthNumber == currentMonth
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isCurrentSelection) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.White.copy(alpha = 0.08f)
                                    },
                                    border = BorderStroke(
                                        width = 0.8.dp,
                                        color = if (isCurrentSelection) {
                                            BrandDeep.copy(alpha = 0.65f)
                                        } else {
                                            Color.White.copy(alpha = 0.18f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            val delta = (pickerYear - currentYear) * 12 + (monthNumber - currentMonth)
                                            onSelectPeriodScope(ReportPeriodScope.SELECTED_MONTH)
                                            if (delta != 0) {
                                                onShiftMonth(delta)
                                            }
                                            showCalendarDialog = false
                                        }
                                ) {
                                    Text(
                                        text = shortMonths[monthNumber - 1],
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isCurrentSelection) FontWeight.Bold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSelectPeriodScope(ReportPeriodScope.ALL_TIME)
                        showCalendarDialog = false
                    }
                ) {
                    Text("All Months")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCalendarDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}
