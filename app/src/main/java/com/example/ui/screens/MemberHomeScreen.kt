package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BanglaFormatters
import com.example.model.DaAreaCommissionSummary
import com.example.model.DaAreaSalesCalculator
import com.example.model.Member
import com.example.model.MemberSalesDuesCalculator
import com.example.model.MemberTakaJoma
import com.example.model.MonthlySalesRecord
import com.example.model.ReportPeriodScope
import com.example.model.TakaJomaStatus
import com.example.ui.components.GlossyInnerMetricTile
import com.example.ui.components.MonthlySalesTableCard
import com.example.ui.components.glossyMetallicSurface
import com.example.ui.components.hisab3DButtonSurface
import com.example.ui.components.hisabFilterChipBorder
import com.example.ui.components.hisabFilterChipColors
import com.example.ui.components.isMatchingMember
import com.example.ui.theme.ExpenseCrimson
import com.example.ui.theme.GlassTextPrimary
import com.example.ui.theme.GlassTextSecondary
import com.example.ui.theme.IncomeEmerald
import com.example.ui.theme.NagadAccent
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.NeonPurple

@Composable
fun MemberHomeScreen(
    member: Member,
    submissions: List<MemberTakaJoma>,
    monthlySales: List<MonthlySalesRecord> = emptyList(),
    allMembers: List<Member> = emptyList(),
    selectedSalesMonth: String = BanglaFormatters.currentYearMonth(),
    onShiftSalesMonth: (Int) -> Unit = {},
    onOpenTakaJomaForm: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false
) {
    val isDaMember = remember(member.designation) {
        DaAreaSalesCalculator.isDaDesignation(member.designation)
    }
    var daPeriodScope by remember { mutableStateOf(ReportPeriodScope.SELECTED_MONTH) }
    val daSummary = remember(isDaMember, member, allMembers, monthlySales, selectedSalesMonth, daPeriodScope) {
        if (isDaMember) {
            DaAreaSalesCalculator.buildDaAreaSummary(
                daMember = member,
                allMembers = allMembers,
                monthlySales = monthlySales,
                selectedMonth = selectedSalesMonth,
                periodScope = daPeriodScope
            )
        } else {
            null
        }
    }

    val salesSummary = remember(member, monthlySales, submissions) {
        MemberSalesDuesCalculator.calculateForMember(
            member = member,
            monthlySales = monthlySales,
            submissions = submissions
        )
    }
    val totalSubmitTaka = salesSummary.approvedJoma
    val pendingSubmitTaka = salesSummary.pendingJoma
    val salesAmount = salesSummary.totalSales
    val duesAmount = salesSummary.dues
    val advanceAmount = salesSummary.advance

    val monthSalesRecords = remember(monthlySales, selectedSalesMonth) {
        monthlySales.filter { it.yearMonth == selectedSalesMonth }
    }
    val matchedMemberSalesRows = remember(monthSalesRecords, member.code, member.name) {
        monthSalesRecords.filter {
            isMatchingMember(record = it, memberCode = member.code, memberName = member.name)
        }
    }
    val areaMpoSalesRows = remember(monthSalesRecords, daSummary) {
        val mpos = daSummary?.mpoRows.orEmpty()
        if (mpos.isEmpty()) {
            emptyList()
        } else {
            monthSalesRecords.filter { record ->
                mpos.any { row ->
                    isMatchingMember(
                        record = record,
                        memberCode = row.member.code,
                        memberName = row.member.name
                    )
                }
            }
        }
    }

    val currentMonth = remember { BanglaFormatters.currentYearMonth() }
    val monthApprovedSubmissions = remember(submissions, currentMonth) {
        submissions.filter {
            it.date.startsWith(currentMonth) && it.resolvedStatus == TakaJomaStatus.APPROVED
        }
    }
    val monthSubmitTotal = remember(monthApprovedSubmissions) {
        monthApprovedSubmissions.sumOf { it.amount }
    }

    var onlyMineFilter by remember { mutableStateOf(false) }
    var filterAreaMposOnly by remember(isDaMember) { mutableStateOf(isDaMember) }
    var inspectingSalesRecord by remember { mutableStateOf<MonthlySalesRecord?>(null) }

    val displayedSalesRows = remember(
        isDaMember,
        monthSalesRecords,
        matchedMemberSalesRows,
        areaMpoSalesRows,
        onlyMineFilter,
        filterAreaMposOnly
    ) {
        when {
            isDaMember && filterAreaMposOnly && areaMpoSalesRows.isNotEmpty() -> areaMpoSalesRows
            !isDaMember && onlyMineFilter && matchedMemberSalesRows.isNotEmpty() -> matchedMemberSalesRows
            else -> monthSalesRecords
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .glossyMetallicSurface(
                        shape = RoundedCornerShape(20.dp),
                        accentColor = NeonCyan,
                        secondaryGlow = NeonPurple,
                        borderWidth = 1.6.dp,
                        isHero = true
                    )
                    .testTag("member_home_unified_card")
            ) {
                CompositionLocalProvider(LocalContentColor provides GlassTextPrimary) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (isLoading) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .testTag("member_dashboard_firebase_loading_indicator"),
                                    strokeWidth = 2.dp,
                                    color = NeonCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Syncing cloud data...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = GlassTextSecondary
                                )
                            }
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }

                        // Hero Dashboard displaying Sales, Dues, and Total Submit Taka
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                                .testTag("member_home_hero_card")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Welcome, ${member.name}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = GlassTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val details = listOfNotNull(
                                        member.designation.takeIf { it.isNotBlank() },
                                        member.area.takeIf { it.isNotBlank() },
                                        member.depot.takeIf { it.isNotBlank() }
                                    ).joinToString(" • ")
                                    if (details.isNotBlank()) {
                                        Text(
                                            text = details,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GlassTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.White.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = if (isDaMember && daSummary != null) {
                                            "${daSummary.mpoRows.size} Area MPO"
                                        } else {
                                            "${submissions.size} deposit(s)"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = GlassTextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            if (isDaMember && daSummary != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    HeroSummaryMetricTile(
                                        title = "Area MPO Sales",
                                        value = BanglaFormatters.formatBdt(daSummary.totalMpoTpPlusVatSales),
                                        highlightColor = GlassTextPrimary,
                                        accentColor = NeonCyan,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("member_home_sales_box")
                                    )
                                    HeroSummaryMetricTile(
                                        title = "Total 2% (TP+VAT)",
                                        value = BanglaFormatters.formatBdt(daSummary.totalTwoPercentCommission),
                                        highlightColor = IncomeEmerald,
                                        accentColor = NeonEmerald,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("member_home_dues_box")
                                    )
                                    HeroSummaryMetricTile(
                                        title = "Area MPO",
                                        value = "${daSummary.mpoRows.size} MPO",
                                        highlightColor = NeonCyan,
                                        accentColor = NeonPurple,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("member_home_submit_taka_box")
                                    )
                                }
                            } else {
                                // Sales, Dues, Total Submit Taka 3-metric grid
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    HeroSummaryMetricTile(
                                        title = "TP+VAT sales",
                                        value = BanglaFormatters.formatBdt(salesAmount),
                                        highlightColor = GlassTextPrimary,
                                        accentColor = NeonCyan,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("member_home_sales_box")
                                    )
                                    HeroSummaryMetricTile(
                                        title = "Dues",
                                        value = BanglaFormatters.formatBdt(duesAmount),
                                        highlightColor = if (duesAmount > 0.0) {
                                            ExpenseCrimson
                                        } else {
                                            IncomeEmerald
                                        },
                                        accentColor = if (duesAmount > 0.0) ExpenseCrimson else NeonEmerald,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("member_home_dues_box")
                                    )
                                    HeroSummaryMetricTile(
                                        title = "Total Deposit",
                                        value = BanglaFormatters.formatBdt(totalSubmitTaka),
                                        highlightColor = IncomeEmerald,
                                        accentColor = NeonEmerald,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("member_home_submit_taka_box")
                                    )
                                }

                                if (pendingSubmitTaka > 0.0) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = NagadAccent.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = "Pending: ${BanglaFormatters.formatBdt(pendingSubmitTaka)} (${salesSummary.pendingCount})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NagadAccent,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }

                                if (advanceAmount > 0.0) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Advance: ${BanglaFormatters.formatBdt(advanceAmount)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = IncomeEmerald,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        if (isDaMember && daSummary != null) {
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                            DaAreaSalesCommissionSection(
                                summary = daSummary,
                                selectedMonth = selectedSalesMonth,
                                periodScope = daPeriodScope,
                                onSelectPeriodScope = { daPeriodScope = it },
                                onShiftSalesMonth = onShiftSalesMonth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("da_area_sales_commission_card")
                            )
                        }

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )

                        // Quick Action section for submitting Deposit Form
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Quick Action",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Button(
                                onClick = onOpenTakaJomaForm,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .hisab3DButtonSurface(accentColor = NeonEmerald, cornerRadius = 12.dp)
                                    .testTag("member_home_go_taka_joma_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Deposit Form", maxLines = 1)
                            }
                        }

                        if (!member.isDistributionMember) {
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )

                            // Detailed Breakdown section (Sales / Total Submit Taka / Dues) + Current Month
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Monthly & Overall Summary",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = BanglaFormatters.formatBanglaMonth(currentMonth),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                )

                                if (salesSummary.uploadedTpSales > 0.0) {
                                    MemberMetricListRow(
                                        label = "Total TP sales (Info Only)",
                                        value = BanglaFormatters.formatBdt(salesSummary.uploadedTpSales),
                                        valueColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                    )
                                }
                                MemberMetricListRow(
                                    label = "Total TP+VAT sales",
                                    value = BanglaFormatters.formatBdt(salesAmount),
                                    valueColor = MaterialTheme.colorScheme.onSurface
                                )
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                )
                                MemberMetricListRow(
                                    label = "Approved Deposits",
                                    value = BanglaFormatters.formatBdt(totalSubmitTaka),
                                    valueColor = IncomeEmerald
                                )
                                if (pendingSubmitTaka > 0.0) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                    )
                                    MemberMetricListRow(
                                        label = "Pending Deposits (${salesSummary.pendingCount})",
                                        value = BanglaFormatters.formatBdt(pendingSubmitTaka),
                                        valueColor = NagadAccent
                                    )
                                }
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                )
                                MemberMetricListRow(
                                    label = "Current Dues",
                                    value = BanglaFormatters.formatBdt(duesAmount),
                                    valueColor = if (duesAmount > 0.0) ExpenseCrimson else IncomeEmerald
                                )
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                )
                                MemberMetricListRow(
                                    label = "This Month Approved (${monthApprovedSubmissions.size})",
                                    value = BanglaFormatters.formatBdt(monthSubmitTotal),
                                    valueColor = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )

                        // Uploaded Monthly Sales Table (code, name, TP sales, TP+Vat)
                        MonthlySalesTableCard(
                            title = "Sales List (${BanglaFormatters.formatBanglaMonth(selectedSalesMonth)})",
                            records = displayedSalesRows,
                            emptyMessage = "No sales data",
                            highlightedMemberCode = member.code,
                            highlightedMemberName = member.name,
                            embeddedInOuterCard = true,
                            headerAction = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onShiftSalesMonth(-1) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("member_sales_prev_month_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                            contentDescription = "Previous month"
                                        )
                                    }
                                    IconButton(
                                        onClick = { onShiftSalesMonth(1) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("member_sales_next_month_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = "Next month"
                                        )
                                    }
                                }
                            },
                            filterContent = when {
                                isDaMember && areaMpoSalesRows.isNotEmpty() -> {
                                    {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilterChip(
                                                selected = filterAreaMposOnly,
                                                onClick = { filterAreaMposOnly = true },
                                                label = {
                                                    Text("My Area MPOs (${areaMpoSalesRows.size})")
                                                },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                                )
                                            )
                                            FilterChip(
                                                selected = !filterAreaMposOnly,
                                                onClick = { filterAreaMposOnly = false },
                                                label = {
                                                    Text("All (${monthSalesRecords.size})")
                                                },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                                )
                                            )
                                        }
                                    }
                                }

                                !isDaMember && matchedMemberSalesRows.isNotEmpty() -> {
                                    {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilterChip(
                                                selected = !onlyMineFilter,
                                                onClick = { onlyMineFilter = false },
                                                label = {
                                                    Text("All (${monthSalesRecords.size})")
                                                },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                                )
                                            )
                                            FilterChip(
                                                selected = onlyMineFilter,
                                                onClick = { onlyMineFilter = true },
                                                label = {
                                                    Text("Mine (${matchedMemberSalesRows.size})")
                                                },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                                )
                                            )
                                        }
                                    }
                                }

                                else -> null
                            },
                            onRowClick = { record -> inspectingSalesRecord = record }
                        )
                    }
                }
            }
        }
    }

    inspectingSalesRecord?.let { record ->
        AlertDialog(
            onDismissRequest = { inspectingSalesRecord = null },
            title = { Text("${record.name} (${record.code.ifBlank { "-" }})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Month: ${BanglaFormatters.formatBanglaMonth(record.yearMonth)}")
                    Text("code: ${record.code.ifBlank { "-" }}")
                    Text("name: ${record.name}")
                    Text("TP sales: ${BanglaFormatters.formatBdt(record.tpSales)}")
                    Text(
                        text = "TP+VAT sales: ${BanglaFormatters.formatBdt(record.tpPlusVat)}",
                        fontWeight = FontWeight.Bold,
                        color = IncomeEmerald
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingSalesRecord = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun HeroSummaryMetricTile(
    title: String,
    value: String,
    highlightColor: Color,
    modifier: Modifier = Modifier,
    accentColor: Color = NeonCyan,
    subtitle: String = ""
) {
    GlossyInnerMetricTile(
        modifier = modifier,
        accentColor = accentColor,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = GlassTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = GlassTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = highlightColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MemberMetricListRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}

@Composable
private fun DaAreaSalesCommissionSection(
    summary: DaAreaCommissionSummary,
    selectedMonth: String,
    periodScope: ReportPeriodScope,
    onSelectPeriodScope: (ReportPeriodScope) -> Unit,
    onShiftSalesMonth: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    GlossyInnerMetricTile(
        accentColor = NeonEmerald,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DA Area MPO Sales & 2%",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = GlassTextPrimary
                    )
                    Text(
                        text = "Area: ${summary.area.ifBlank { "Not Assigned" }} • TP+VAT 2%",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (periodScope == ReportPeriodScope.SELECTED_MONTH) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onShiftSalesMonth(-1) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous month",
                                tint = GlassTextPrimary
                            )
                        }
                        Text(
                            text = BanglaFormatters.formatBanglaMonth(selectedMonth),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassTextPrimary
                        )
                        IconButton(
                            onClick = { onShiftSalesMonth(1) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next month",
                                tint = GlassTextPrimary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val monthPicked = periodScope == ReportPeriodScope.SELECTED_MONTH
                FilterChip(
                    selected = monthPicked,
                    onClick = { onSelectPeriodScope(ReportPeriodScope.SELECTED_MONTH) },
                    label = { Text("Selected Month") },
                    colors = hisabFilterChipColors(accentColor = NeonCyan),
                    border = hisabFilterChipBorder(selected = monthPicked, accentColor = NeonCyan),
                    modifier = Modifier.testTag("da_period_selected_month")
                )
                val allPicked = periodScope == ReportPeriodScope.ALL_TIME
                FilterChip(
                    selected = allPicked,
                    onClick = { onSelectPeriodScope(ReportPeriodScope.ALL_TIME) },
                    label = { Text("All Months") },
                    colors = hisabFilterChipColors(accentColor = NeonEmerald),
                    border = hisabFilterChipBorder(selected = allPicked, accentColor = NeonEmerald),
                    modifier = Modifier.testTag("da_period_all_time")
                )
            }

            if (summary.mpoRows.isEmpty()) {
                Text(
                    text = "No MPO found for Area: ${summary.area.ifBlank { "-" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassTextSecondary
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MPO Name",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = GlassTextSecondary,
                        modifier = Modifier.weight(1.2f)
                    )
                    Text(
                        text = "TP+VAT Sales",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = GlassTextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "2%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = NeonEmerald,
                        modifier = Modifier.weight(0.75f)
                    )
                }
                HorizontalDivider(thickness = 0.8.dp, color = Color.White.copy(alpha = 0.16f))

                summary.mpoRows.forEach { row ->
                    val subMeta = listOfNotNull(
                        row.member.code.takeIf { it.isNotBlank() },
                        row.member.area.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("da_mpo_sales_row_${row.member.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.2f)) {
                            Text(
                                text = row.member.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = GlassTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subMeta.isNotBlank()) {
                                Text(
                                    text = subMeta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GlassTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = BanglaFormatters.formatBdt(row.tpPlusVatSales),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassTextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = BanglaFormatters.formatBdt(row.twoPercentAmount),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = IncomeEmerald,
                            modifier = Modifier.weight(0.75f)
                        )
                    }
                    HorizontalDivider(thickness = 0.6.dp, color = Color.White.copy(alpha = 0.10f))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("da_mpo_total_commission_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MPO Total (${summary.mpoRows.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan,
                        modifier = Modifier.weight(1.2f)
                    )
                    Text(
                        text = BanglaFormatters.formatBdt(summary.totalMpoTpPlusVatSales),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = GlassTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = BanglaFormatters.formatBdt(summary.totalTwoPercentCommission),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = IncomeEmerald,
                        modifier = Modifier.weight(0.75f)
                    )
                }
            }
        }
    }
}
