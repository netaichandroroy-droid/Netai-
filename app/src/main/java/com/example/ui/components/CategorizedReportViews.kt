package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SupervisorAccount
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BanglaFormatters
import com.example.model.GroupedReportRow
import com.example.model.MemberReportItem
import com.example.model.ReportCategory
import com.example.model.ReportTotals
import com.example.ui.components.GlossyInnerMetricTile
import com.example.ui.components.hisab3DFieldDepth
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.ExpenseCrimson
import com.example.ui.theme.ExpenseSurface
import com.example.ui.theme.IncomeEmerald
import com.example.ui.theme.IncomeSurface
import com.example.ui.theme.NagadAccent
import com.example.ui.theme.NeonCyan

@Composable
fun ReportTotalsSummaryStrip(
    totals: ReportTotals,
    countLabel: String,
    salesLabel: String = "TP+VAT sales",
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("report_totals_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SummaryPillChip(
                text = countLabel,
                bg = MaterialTheme.colorScheme.primaryContainer,
                fg = MaterialTheme.colorScheme.primary
            )
            SummaryPillChip(
                text = "Collection: ${totals.collectionPercent}%",
                bg = IncomeSurface,
                fg = IncomeEmerald
            )
            if (totals.pendingJoma > 0.0) {
                SummaryPillChip(
                    text = "Pending: ${BanglaFormatters.formatBdt(totals.pendingJoma)}",
                    bg = MaterialTheme.colorScheme.surfaceVariant,
                    fg = NagadAccent
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniReportKpiBox(
                label = salesLabel,
                value = BanglaFormatters.formatBdt(totals.totalTpPlusVat),
                valueColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            MiniReportKpiBox(
                label = "Deposit",
                value = BanglaFormatters.formatBdt(totals.approvedJoma),
                valueColor = IncomeEmerald,
                modifier = Modifier.weight(1f)
            )
            MiniReportKpiBox(
                label = "Dues",
                value = BanglaFormatters.formatBdt(totals.dues),
                valueColor = if (totals.dues > 0.0) ExpenseCrimson else IncomeEmerald,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SummaryPillChip(
    text: String,
    bg: Color,
    fg: Color
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun MiniReportKpiBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    GlossyInnerMetricTile(
        modifier = modifier,
        accentColor = valueColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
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
fun ReportSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = hisabFormFieldColors(),
        modifier = modifier
            .fillMaxWidth()
            .hisab3DFieldDepth(accentColor = NeonCyan, topLabelOffset = 4.dp)
            .testTag(testTag)
    )
}

@Composable
fun MpoWiseReportSection(
    items: List<MemberReportItem>,
    totals: ReportTotals,
    embedInFullCard: Boolean = false
) {
    var inspectingMember by remember { mutableStateOf<MemberReportItem?>(null) }
    val borderColor = MaterialTheme.colorScheme.outline
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tableHeaderStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold)
    val tableBodyStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp)

    fun measureCol(header: String, values: List<String>, minW: Dp, maxW: Dp): Dp {
        val headerPx = textMeasurer.measure(header, style = tableHeaderStyle).size.width
        val sampled = values.asSequence()
            .map { it.ifBlank { "-" } }
            .distinct()
            .sortedByDescending { it.length }
            .take(15)
        var maxValPx = 0
        for (value in sampled) {
            val w = textMeasurer.measure(value, style = tableBodyStyle).size.width
            if (w > maxValPx) maxValPx = w
        }
        return (with(density) { maxOf(headerPx, maxValPx).toDp() } + 14.dp).coerceIn(minW, maxW)
    }

    val sectionBody: @Composable () -> Unit = {
        if (!embedInFullCard) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ReportCategory.MPO_WISE.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Outlined.Badge,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        if (items.isEmpty()) {
            EmptyReportNotice(
                message = "No records found"
            )
        } else {
            val slW = 36.dp
            val codeW = remember(items, density) { measureCol("Code", items.map { it.summary.code }, 48.dp, 86.dp) }
            val nameW = remember(items, density) { measureCol("MPO Name", items.map { it.summary.name }, 96.dp, 165.dp) }
            val salesW = remember(items, totals, density) {
                measureCol("Value Sales", items.map { BanglaFormatters.formatBdt(it.summary.totalSales) } + BanglaFormatters.formatBdt(totals.totalTpPlusVat), 90.dp, 142.dp)
            }
            val jomaW = remember(items, totals, density) {
                measureCol("Deposit", items.map { BanglaFormatters.formatBdt(it.summary.approvedJoma) } + BanglaFormatters.formatBdt(totals.approvedJoma), 78.dp, 124.dp)
            }
            val duesW = remember(items, totals, density) {
                measureCol("Dues", items.map { BanglaFormatters.formatBdt(it.summary.dues) } + BanglaFormatters.formatBdt(totals.dues), 74.dp, 120.dp)
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val baseTotal = slW + codeW + nameW + salesW + jomaW + duesW + 7.dp
                val extra = (maxWidth - baseTotal).coerceAtLeast(0.dp)
                val resolvedNameW = nameW + (extra * 0.40f)
                val resolvedSalesW = salesW + (extra * 0.20f)
                val resolvedJomaW = jomaW + (extra * 0.20f)
                val resolvedDuesW = duesW + (extra * 0.20f)
                val totalTableW = slW + codeW + resolvedNameW + resolvedSalesW + resolvedJomaW + resolvedDuesW + 5.dp
                val headerRowH = 38.dp
                val dataRowH = 42.dp

                val renderMpoRow: @Composable (Int, MemberReportItem) -> Unit = { idx, item ->
                    val rowBg = if (idx % 2 == 0) {
                        Color.White.copy(alpha = 0.04f)
                    } else {
                        Color.White.copy(alpha = 0.08f)
                    }
                    val subInfo = listOfNotNull(
                        item.designation.takeIf { it.isNotBlank() },
                        item.summary.area.takeIf { it.isNotBlank() },
                        item.summary.depot.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")

                    Row(
                        modifier = Modifier
                            .width(totalTableW)
                            .height(dataRowH)
                            .background(rowBg)
                            .clickable { inspectingMember = item }
                            .testTag("mpo_report_row_${item.summary.memberId}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RTableCell(
                            text = BanglaFormatters.toBanglaDigits((idx + 1).toString().padStart(2, '0')),
                            width = slW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center
                        )
                        RVerticalBorder(borderColor)
                        RTableCell(
                            text = item.summary.code.ifBlank { "-" },
                            width = codeW,
                            style = tableBodyStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        RVerticalBorder(borderColor)
                        Box(
                            modifier = Modifier
                                .width(resolvedNameW)
                                .fillMaxHeight()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Column {
                                Text(
                                    text = item.summary.name,
                                    style = tableBodyStyle.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (subInfo.isNotBlank()) {
                                    Text(
                                        text = subInfo,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        RVerticalBorder(borderColor)
                        RTableCell(
                            text = BanglaFormatters.formatBdt(item.summary.totalSales),
                            width = resolvedSalesW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.End
                        )
                        RVerticalBorder(borderColor)
                        RTableCell(
                            text = BanglaFormatters.formatBdt(item.summary.approvedJoma),
                            width = resolvedJomaW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = IncomeEmerald,
                            textAlign = TextAlign.End
                        )
                        RVerticalBorder(borderColor)
                        RTableCell(
                            text = BanglaFormatters.formatBdt(item.summary.dues),
                            width = resolvedDuesW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = if (item.summary.dues > 0.0) ExpenseCrimson else IncomeEmerald,
                            textAlign = TextAlign.End
                        )
                    }
                    HorizontalDivider(modifier = Modifier.width(totalTableW), thickness = 1.dp, color = borderColor)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Column(modifier = Modifier.border(1.dp, borderColor)) {
                        Row(
                            modifier = Modifier
                                .width(totalTableW)
                                .height(headerRowH)
                                .background(NeonCyan.copy(alpha = 0.14f)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RTableHeaderCell("SL", slW, tableHeaderStyle, TextAlign.Center)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("Code", codeW, tableHeaderStyle, TextAlign.Center)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("MPO Name", resolvedNameW, tableHeaderStyle, TextAlign.Start)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("Value Sales", resolvedSalesW, tableHeaderStyle, TextAlign.End)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("Deposit", resolvedJomaW, tableHeaderStyle, TextAlign.End)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("Dues", resolvedDuesW, tableHeaderStyle, TextAlign.End)
                        }
                        HorizontalDivider(modifier = Modifier.width(totalTableW), thickness = 1.dp, color = borderColor)

                        if (items.size > 15) {
                            LazyColumn(
                                modifier = Modifier
                                    .width(totalTableW)
                                    .height(420.dp)
                            ) {
                                itemsIndexed(
                                    items = items,
                                    key = { _, item -> item.summary.memberId }
                                ) { idx, item ->
                                    renderMpoRow(idx, item)
                                }
                            }
                        } else {
                            items.forEachIndexed { idx, item ->
                                renderMpoRow(idx, item)
                            }
                        }

                        // Total Footer Row
                        Row(
                            modifier = Modifier
                                .width(totalTableW)
                                .height(headerRowH)
                                .background(Color.White.copy(alpha = 0.10f))
                                .testTag("mpo_report_total_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RTableCell(
                                text = "Total",
                                width = slW,
                                style = tableHeaderStyle,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = "All",
                                width = codeW,
                                style = tableHeaderStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = "${items.size} members",
                                width = resolvedNameW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Start
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = BanglaFormatters.formatBdt(totals.totalTpPlusVat),
                                width = resolvedSalesW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.End
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = BanglaFormatters.formatBdt(totals.approvedJoma),
                                width = resolvedJomaW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = IncomeEmerald,
                                textAlign = TextAlign.End
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = BanglaFormatters.formatBdt(totals.dues),
                                width = resolvedDuesW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = if (totals.dues > 0.0) ExpenseCrimson else IncomeEmerald,
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }
        }
    }

    if (embedInFullCard) {
        Column(modifier = Modifier.fillMaxWidth()) {
            sectionBody()
        }
    } else {
        SectionPanelCard(modifier = Modifier.fillMaxWidth()) {
            sectionBody()
        }
    }

    inspectingMember?.let { item ->
        val s = item.summary
        AlertDialog(
            onDismissRequest = { inspectingMember = null },
            title = { Text("${s.name}${if (s.code.isNotBlank()) " (${s.code})" else ""}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (item.designation.isNotBlank()) Text("Designation: ${item.designation}")
                    if (s.area.isNotBlank()) Text("Area: ${s.area}")
                    if (s.depot.isNotBlank()) Text("Depot / Region: ${s.depot}")
                    if (item.phone.isNotBlank()) Text("Phone: ${item.phone}")
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("TP sales (Info): ${BanglaFormatters.formatBdt(s.uploadedTpSales)}")
                    Text("TP+VAT sales (Total): ${BanglaFormatters.formatBdt(s.totalSales)}", fontWeight = FontWeight.Bold)
                    Text(
                        text = "Approved Deposits (${s.approvedCount}): ${BanglaFormatters.formatBdt(s.approvedJoma)}",
                        color = IncomeEmerald,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (s.pendingJoma > 0.0) {
                        Text(
                            text = "Pending Deposits: ${BanglaFormatters.formatBdt(s.pendingJoma)}",
                            color = NagadAccent
                        )
                    }
                    Text(
                        text = if (s.advance > 0.0) {
                            "Advance Deposit: ${BanglaFormatters.formatBdt(s.advance)}"
                        } else {
                            "Current Dues: ${BanglaFormatters.formatBdt(s.dues)}"
                        },
                        fontWeight = FontWeight.Bold,
                        color = if (s.dues > 0.0) ExpenseCrimson else IncomeEmerald
                    )
                    Text(
                        text = "Collection Rate: ${item.collectionPercent}%",
                        color = BrandPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingMember = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
fun GroupedWiseReportSection(
    category: ReportCategory,
    groups: List<GroupedReportRow>,
    totals: ReportTotals,
    embedInFullCard: Boolean = false,
    showInlineDepotCards: Boolean = true
) {
    var inspectingGroup by remember { mutableStateOf<GroupedReportRow?>(null) }
    val headerIcon = when (category) {
        ReportCategory.ASM_DEPOT_WISE -> Icons.Outlined.Storefront
        ReportCategory.ASM_NAME_WISE -> Icons.Outlined.ManageAccounts
        ReportCategory.AM_WISE -> Icons.Outlined.SupervisorAccount
        else -> Icons.Outlined.Public
    }
    val resolvedTitle = category.title
    val col2Header = when (category) {
        ReportCategory.ASM_DEPOT_WISE -> "Depot / ASM / RSM"
        ReportCategory.ASM_NAME_WISE -> "ASM Name"
        ReportCategory.AM_WISE -> "Area / Lead"
        else -> "Region / Depot"
    }
    val emptyMessage = "No records found"

    val borderColor = MaterialTheme.colorScheme.outline
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tableHeaderStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold)
    val tableBodyStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp)

    fun measureCol(header: String, values: List<String>, minW: Dp, maxW: Dp): Dp {
        val headerPx = textMeasurer.measure(header, style = tableHeaderStyle).size.width
        val sampled = values.asSequence()
            .map { it.ifBlank { "-" } }
            .distinct()
            .sortedByDescending { it.length }
            .take(15)
        var maxValPx = 0
        for (value in sampled) {
            val w = textMeasurer.measure(value, style = tableBodyStyle).size.width
            if (w > maxValPx) maxValPx = w
        }
        return (with(density) { maxOf(headerPx, maxValPx).toDp() } + 14.dp).coerceIn(minW, maxW)
    }

    val sectionBody: @Composable () -> Unit = {
        if (!embedInFullCard) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = resolvedTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        if (groups.isEmpty()) {
            EmptyReportNotice(message = emptyMessage)
        } else {
            // Bordered Table View
            val slW = 36.dp
            val titleW = remember(groups, density) { measureCol(col2Header, groups.map { it.title }, 96.dp, 165.dp) }
            val cntW = 64.dp
            val salesW = remember(groups, totals, density) {
                measureCol("TP+VAT sales", groups.map { BanglaFormatters.formatBdt(it.totalTpPlusVat) } + BanglaFormatters.formatBdt(totals.totalTpPlusVat), 90.dp, 142.dp)
            }
            val jomaW = remember(groups, totals, density) {
                measureCol("Deposit", groups.map { BanglaFormatters.formatBdt(it.approvedJoma) } + BanglaFormatters.formatBdt(totals.approvedJoma), 78.dp, 124.dp)
            }
            val duesW = remember(groups, totals, density) {
                measureCol("Dues", groups.map { BanglaFormatters.formatBdt(it.dues) } + BanglaFormatters.formatBdt(totals.dues), 74.dp, 120.dp)
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val baseTotal = slW + titleW + cntW + salesW + jomaW + duesW + 7.dp
                val extra = (maxWidth - baseTotal).coerceAtLeast(0.dp)
                val resolvedTitleW = titleW + (extra * 0.40f)
                val resolvedSalesW = salesW + (extra * 0.20f)
                val resolvedJomaW = jomaW + (extra * 0.20f)
                val resolvedDuesW = duesW + (extra * 0.20f)
                val totalTableW = slW + resolvedTitleW + cntW + resolvedSalesW + resolvedJomaW + resolvedDuesW + 5.dp
                val headerRowH = 38.dp
                val dataRowH = 44.dp

                val renderGroupRow: @Composable (Int, GroupedReportRow) -> Unit = { idx, group ->
                    val rowBg = if (idx % 2 == 0) {
                        Color.White.copy(alpha = 0.04f)
                    } else {
                        Color.White.copy(alpha = 0.08f)
                    }
                    Row(
                        modifier = Modifier
                            .width(totalTableW)
                            .height(dataRowH)
                            .background(rowBg)
                            .clickable { inspectingGroup = group }
                            .testTag("grouped_report_table_row_${group.key}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RTableCell(
                            text = BanglaFormatters.toBanglaDigits((idx + 1).toString().padStart(2, '0')),
                            width = slW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center
                        )
                        RVerticalBorder(borderColor)
                        Box(
                            modifier = Modifier
                                .width(resolvedTitleW)
                                .fillMaxHeight()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Column {
                                Text(
                                    text = group.title,
                                    style = tableBodyStyle.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = group.leaderLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        RVerticalBorder(borderColor)
                        RTableCell(
                            text = BanglaFormatters.toBanglaDigits(group.memberCount.toString()),
                            width = cntW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        RVerticalBorder(borderColor)
                        RTableCell(
                            text = BanglaFormatters.formatBdt(group.totalTpPlusVat),
                            width = resolvedSalesW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.End
                        )
                        RVerticalBorder(borderColor)
                        RTableCell(
                            text = BanglaFormatters.formatBdt(group.approvedJoma),
                            width = resolvedJomaW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = IncomeEmerald,
                            textAlign = TextAlign.End
                        )
                        RVerticalBorder(borderColor)
                        RTableCell(
                            text = BanglaFormatters.formatBdt(group.dues),
                            width = resolvedDuesW,
                            style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = if (group.dues > 0.0) ExpenseCrimson else IncomeEmerald,
                            textAlign = TextAlign.End
                        )
                    }
                    HorizontalDivider(modifier = Modifier.width(totalTableW), thickness = 1.dp, color = borderColor)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Column(modifier = Modifier.border(1.dp, borderColor)) {
                        Row(
                            modifier = Modifier
                                .width(totalTableW)
                                .height(headerRowH)
                                .background(NeonCyan.copy(alpha = 0.14f)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RTableHeaderCell("SL", slW, tableHeaderStyle, TextAlign.Center)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell(col2Header, resolvedTitleW, tableHeaderStyle, TextAlign.Start)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("Members", cntW, tableHeaderStyle, TextAlign.Center)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("TP+VAT sales", resolvedSalesW, tableHeaderStyle, TextAlign.End)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("Deposit", resolvedJomaW, tableHeaderStyle, TextAlign.End)
                            RVerticalBorder(borderColor)
                            RTableHeaderCell("Dues", resolvedDuesW, tableHeaderStyle, TextAlign.End)
                        }
                        HorizontalDivider(modifier = Modifier.width(totalTableW), thickness = 1.dp, color = borderColor)

                        if (groups.size > 15) {
                            LazyColumn(
                                modifier = Modifier
                                    .width(totalTableW)
                                    .height(420.dp)
                            ) {
                                itemsIndexed(
                                    items = groups,
                                    key = { _, g -> g.key }
                                ) { idx, group ->
                                    renderGroupRow(idx, group)
                                }
                            }
                        } else {
                            groups.forEachIndexed { idx, group ->
                                renderGroupRow(idx, group)
                            }
                        }

                        // Total Footer Row
                        Row(
                            modifier = Modifier
                                .width(totalTableW)
                                .height(headerRowH)
                                .background(Color.White.copy(alpha = 0.10f))
                                .testTag("grouped_report_total_row_${category.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RTableCell(
                                text = "Total",
                                width = slW,
                                style = tableHeaderStyle,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = "Total (${groups.size})",
                                width = resolvedTitleW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Start
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = BanglaFormatters.toBanglaDigits(totals.memberCount.toString()),
                                width = cntW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = BanglaFormatters.formatBdt(totals.totalTpPlusVat),
                                width = resolvedSalesW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.End
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = BanglaFormatters.formatBdt(totals.approvedJoma),
                                width = resolvedJomaW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = IncomeEmerald,
                                textAlign = TextAlign.End
                            )
                            RVerticalBorder(borderColor)
                            RTableCell(
                                text = BanglaFormatters.formatBdt(totals.dues),
                                width = resolvedDuesW,
                                style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = if (totals.dues > 0.0) ExpenseCrimson else IncomeEmerald,
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }

            if (category == ReportCategory.ASM_DEPOT_WISE && showInlineDepotCards) {
                Spacer(modifier = Modifier.height(14.dp))
                DepotWiseHierarchySectionHeader()
                Spacer(modifier = Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    groups.forEach { group ->
                        DepotTeamHierarchyCard(group = group)
                    }
                }
            }
        }
    }

    if (embedInFullCard) {
        Column(modifier = Modifier.fillMaxWidth()) {
            sectionBody()
        }
    } else {
        SectionPanelCard(modifier = Modifier.fillMaxWidth()) {
            sectionBody()
        }
    }

    inspectingGroup?.let { group ->
        GroupBreakdownDialog(
            group = group,
            onDismiss = { inspectingGroup = null }
        )
    }
}

@Composable
fun DepotWiseHierarchySectionHeader() {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "Depot Wise Team, MPO Sales & ASM / RSM Hierarchy",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "MPO & team members are shown above; ASM and RSM appear below their team.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GroupBreakdownDialog(
    group: GroupedReportRow,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${group.title} (${group.memberCount} members)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(group.leaderLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Text("Total TP sales: ${BanglaFormatters.formatBdt(group.totalTpSales)}")
                Text("Total TP+VAT sales: ${BanglaFormatters.formatBdt(group.totalTpPlusVat)}", fontWeight = FontWeight.Bold)
                Text("Approved Deposits: ${BanglaFormatters.formatBdt(group.approvedJoma)}", color = IncomeEmerald, fontWeight = FontWeight.Bold)
                if (group.pendingJoma > 0.0) {
                    Text("Pending Deposits: ${BanglaFormatters.formatBdt(group.pendingJoma)}", color = NagadAccent)
                }
                Text(
                    text = "Total Dues: ${BanglaFormatters.formatBdt(group.dues)}",
                    color = if (group.dues > 0.0) ExpenseCrimson else IncomeEmerald,
                    fontWeight = FontWeight.Bold
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                val teamMembers = group.teamMembers
                val leaderMembers = group.leaderMembers
                if (teamMembers.isNotEmpty()) {
                    Text(
                        text = "Team Members & MPO Sales:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    teamMembers.forEach { memberItem ->
                        val ms = memberItem.summary
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = "${ms.name}${if (ms.code.isNotBlank()) " (${ms.code})" else ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                val meta = listOfNotNull(
                                    memberItem.designation.takeIf { it.isNotBlank() },
                                    ms.area.takeIf { it.isNotBlank() },
                                    ms.depot.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = "Total Sales: ${BanglaFormatters.formatBdt(ms.totalSales)} • Deposit: ${BanglaFormatters.formatBdt(ms.approvedJoma)} • Dues: ${BanglaFormatters.formatBdt(ms.dues)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    if (group.mpoMembers.isNotEmpty()) {
                        Text(
                            text = "MPO Total Sales (${group.mpoMembers.size}): ${BanglaFormatters.formatBdt(group.mpoTotalSales)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = IncomeEmerald
                        )
                    }
                }
                if (leaderMembers.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "ASM & RSM (Below Team):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = NagadAccent
                    )
                    leaderMembers.forEach { leaderItem ->
                        val ls = leaderItem.summary
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = "${ls.name}${if (leaderItem.designation.isNotBlank()) " [${leaderItem.designation}]" else ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                val meta = listOfNotNull(
                                    ls.code.takeIf { it.isNotBlank() },
                                    ls.depot.takeIf { it.isNotBlank() },
                                    ls.area.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = "Depot Team Sales: ${BanglaFormatters.formatBdt(group.totalTpPlusVat)} • Own Sales: ${BanglaFormatters.formatBdt(ls.totalSales)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun DepotTeamHierarchyCard(
    group: GroupedReportRow
) {
    var showDetailDialog by remember { mutableStateOf(false) }
    val teamMembers = group.teamMembers
    val mpoMembers = group.mpoMembers
    val leaderMembers = group.leaderMembers
    val mpoOrTeamSales = if (mpoMembers.isNotEmpty()) {
        group.mpoTotalSales
    } else {
        teamMembers.sumOf { it.summary.totalSales }
    }

    if (showDetailDialog) {
        GroupBreakdownDialog(
            group = group,
            onDismiss = { showDetailDialog = false }
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("depot_wise_team_card_${group.key}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Depot Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showDetailDialog = true },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${group.memberCount} members • Deposit ${BanglaFormatters.formatBdt(group.approvedJoma)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = BanglaFormatters.formatBdt(group.totalTpPlusVat),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Dues: ${BanglaFormatters.formatBdt(group.dues)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (group.dues > 0.0) ExpenseCrimson else IncomeEmerald
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            // 1. Team Members (MPOs & AMs ABOVE ASM / RSM)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("depot_team_section_${group.key}"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Team Members & MPO Sales",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = NeonCyan
                )
                if (teamMembers.isEmpty()) {
                    Text(
                        text = "No team members assigned to this depot",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    teamMembers.forEachIndexed { idx, memberItem ->
                        val ms = memberItem.summary
                        val roleBadge = memberItem.designation.ifBlank { "Member" }
                        val meta = listOfNotNull(
                            ms.code.takeIf { it.isNotBlank() },
                            ms.area.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White.copy(alpha = 0.06f),
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("depot_team_member_row_${group.key}_${ms.memberId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = BanglaFormatters.toBanglaDigits((idx + 1).toString().padStart(2, '0')),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = ms.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
                                        ) {
                                            Text(
                                                text = roleBadge,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (meta.isNotBlank()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = BanglaFormatters.formatBdt(ms.totalSales),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Joma ${BanglaFormatters.formatBdt(ms.approvedJoma)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        color = IncomeEmerald
                                    )
                                }
                            }
                        }
                    }

                    // MPO Total Sales Highlight Strip
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = IncomeSurface.copy(alpha = 0.85f),
                        border = BorderStroke(0.8.dp, IncomeEmerald.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("depot_mpo_total_row_${group.key}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (mpoMembers.isNotEmpty()) {
                                        "MPO Total Sales (${mpoMembers.size} MPO)"
                                    } else {
                                        "Team Total Sales (${teamMembers.size})"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = IncomeEmerald
                                )
                                if (mpoMembers.isNotEmpty()) {
                                    Text(
                                        text = mpoMembers.joinToString(", ") { it.summary.name },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = BanglaFormatters.formatBdt(mpoOrTeamSales),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = IncomeEmerald
                            )
                        }
                    }
                }
            }

            // 2. ASM & RSM Leadership Section (STRICTLY BELOW their team members)
            if (leaderMembers.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("depot_leaders_section_${group.key}"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "ASM & RSM (Below Team)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = NagadAccent
                    )
                    leaderMembers.forEach { leaderItem ->
                        val ls = leaderItem.summary
                        val roleBadge = leaderItem.designation.ifBlank { "Leader" }
                        val meta = listOfNotNull(
                            ls.code.takeIf { it.isNotBlank() },
                            ls.depot.takeIf { it.isNotBlank() },
                            ls.area.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            border = BorderStroke(0.8.dp, NagadAccent.copy(alpha = 0.40f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("depot_leader_row_${group.key}_${ls.memberId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = NagadAccent.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = roleBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = NagadAccent,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ls.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (meta.isNotBlank()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Team ${BanglaFormatters.formatBdt(group.totalTpPlusVat)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (ls.totalSales > 0.0) {
                                        Text(
                                            text = "Own: ${BanglaFormatters.formatBdt(ls.totalSales)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyReportNotice(message: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 18.dp, horizontal = 12.dp)
        )
    }
}

@Composable
private fun RTableHeaderCell(
    text: String,
    width: Dp,
    style: TextStyle,
    textAlign: TextAlign
) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .padding(horizontal = 5.dp, vertical = 7.dp),
        contentAlignment = when (textAlign) {
            TextAlign.Center -> Alignment.Center
            TextAlign.End -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        }
    ) {
        Text(
            text = text,
            style = style,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RTableCell(
    text: String,
    width: Dp,
    style: TextStyle,
    color: Color,
    textAlign: TextAlign
) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .padding(horizontal = 5.dp, vertical = 5.dp),
        contentAlignment = when (textAlign) {
            TextAlign.Center -> Alignment.Center
            TextAlign.End -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        }
    ) {
        Text(
            text = text,
            style = style,
            color = color,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RVerticalBorder(color: Color) {
    VerticalDivider(
        thickness = 1.dp,
        color = color,
        modifier = Modifier.fillMaxHeight()
    )
}
