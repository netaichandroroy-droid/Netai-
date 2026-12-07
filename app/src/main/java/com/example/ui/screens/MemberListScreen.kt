package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContactPhone
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MemberAppLinkStore
import com.example.model.BanglaFormatters
import com.example.model.Member
import com.example.model.MemberSalesDuesCalculator
import com.example.model.ReportAnalyticsCalculator
import com.example.ui.components.GlassCardSurface
import com.example.ui.components.GlossyFormSectionHeader
import com.example.ui.components.GlossyInnerMetricTile
import com.example.ui.components.GlossyNeonIconOrb
import com.example.ui.components.glossyMetallicSurface
import com.example.ui.components.hisab3DButtonSurface
import com.example.ui.components.hisab3DFieldDepth
import com.example.ui.components.hisabFilterChipBorder
import com.example.ui.components.hisabFilterChipColors
import com.example.ui.components.hisabFormFieldColors
import com.example.ui.theme.BrandHeroStart
import com.example.ui.theme.CardInnerTileSolid
import com.example.ui.theme.CardSurfaceSolid
import com.example.ui.theme.ExpenseCrimson
import com.example.ui.theme.GlassTextPrimary
import com.example.ui.theme.GlassTextSecondary
import com.example.ui.theme.IncomeEmerald
import com.example.ui.theme.MetallicSilverRim
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonPurple

@Composable
fun MemberListScreen(
    members: List<Member>,
    onSaveMember: (
        editingId: String?,
        name: String,
        designation: String,
        phone: String,
        depot: String,
        isActive: Boolean,
        email: String,
        address: String,
        joiningDate: String,
        code: String,
        area: String,
        onComplete: (Boolean) -> Unit
    ) -> Unit,
    onToggleActive: (memberId: String, isActive: Boolean) -> Unit,
    onDeleteMember: (Member) -> Unit,
    onResetPassword: ((Member) -> Unit)? = null,
    modifier: Modifier = Modifier,
    isSaving: Boolean = false,
    externalSaveError: String? = null,
    isLoading: Boolean = false
) {
    val borderColor = MaterialTheme.colorScheme.outline

    var showEditorSheet by rememberSaveable { mutableStateOf(false) }
    var editingMemberId by rememberSaveable { mutableStateOf<String?>(null) }
    var viewingProfileMemberId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingMemberId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingMember = editingMemberId?.let { id -> members.firstOrNull { it.id == id } }
    val viewingProfileMember = viewingProfileMemberId?.let { id -> members.firstOrNull { it.id == id } }
    val deletingMember = deletingMemberId?.let { id -> members.firstOrNull { it.id == id } }

    val displayedMembers = remember(members) {
        MemberSalesDuesCalculator.sortMembersByArea(members)
    }
    val tableHorizontalScroll = rememberScrollState()

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tableHeaderStyle = MaterialTheme.typography.labelMedium.copy(
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold
    )
    val tableBodyStyle = MaterialTheme.typography.bodySmall.copy(
        fontSize = 12.sp
    )
    val tableRowHeight = 36.dp

    fun measureColumnWidth(
        header: String,
        values: List<String>,
        minWidth: Dp,
        maxWidth: Dp
    ): Dp {
        val headerPx = textMeasurer.measure(header, style = tableHeaderStyle).size.width
        val sampled = values.asSequence()
            .map { it.ifBlank { "-" } }
            .distinct()
            .sortedByDescending { it.length }
            .take(15)
        var maxValPx = 0
        for (text in sampled) {
            val w = textMeasurer.measure(text, style = tableBodyStyle).size.width
            if (w > maxValPx) maxValPx = w
        }
        val widestDp = with(density) { maxOf(headerPx, maxValPx).toDp() } + 10.dp
        return widestDp.coerceIn(minWidth, maxWidth)
    }

    val baseSlW = remember(displayedMembers, density) {
        val slValues = displayedMembers.indices.map { (it + 1).toString().padStart(2, '0') }
        measureColumnWidth("SL", slValues, minWidth = 28.dp, maxWidth = 40.dp)
    }
    val baseCodeW = remember(displayedMembers, density) {
        measureColumnWidth("Code", displayedMembers.map { it.code }, minWidth = 42.dp, maxWidth = 100.dp)
    }
    val baseNameW = remember(displayedMembers, density) {
        measureColumnWidth("Name", displayedMembers.map { it.name }, minWidth = 52.dp, maxWidth = 200.dp)
    }
    val baseDesigW = remember(displayedMembers, density) {
        measureColumnWidth("Desig:", displayedMembers.map { it.designation }, minWidth = 44.dp, maxWidth = 150.dp)
    }
    val baseAreaW = remember(displayedMembers, density) {
        measureColumnWidth("Area", displayedMembers.map { it.area }, minWidth = 46.dp, maxWidth = 160.dp)
    }
    val baseDepotW = remember(displayedMembers, density) {
        measureColumnWidth("Depot", displayedMembers.map { it.depot }, minWidth = 46.dp, maxWidth = 150.dp)
    }
    val activeColWidth = 46.dp
    val actionColWidth = 56.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .glossyMetallicSurface(
                shape = RoundedCornerShape(22.dp),
                accentColor = NeonCyan,
                secondaryGlow = NeonEmerald,
                borderWidth = 1.4.dp
            )
    ) {
        if (isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(20.dp)
                        .testTag("members_firebase_loading_indicator"),
                    strokeWidth = 2.2.dp,
                    color = NeonCyan
                )
                Text(
                    text = "Loading member data...",
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassTextSecondary
                )
            }
            HorizontalDivider(thickness = 0.8.dp, color = Color.White.copy(alpha = 0.14f))
        }

        if (displayedMembers.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlossyNeonIconOrb(
                    icon = Icons.Outlined.Groups,
                    contentDescription = null,
                    glowColor = NeonCyan,
                    size = 56.dp,
                    iconSize = 28.dp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (isLoading) {
                        "Syncing cloud member directory..."
                    } else {
                        "No members added yet. Tap 'Member +' above to create your member list."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = GlassTextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                val borderOverhead = 9.dp
                val baseTotal = baseSlW + baseCodeW + baseNameW + baseDesigW + baseAreaW +
                    baseDepotW + activeColWidth + actionColWidth + borderOverhead
                val extraWidth = (maxWidth - baseTotal).coerceAtLeast(0.dp)
                val codeColWidth = baseCodeW + (extraWidth * 0.12f)
                val nameColWidth = baseNameW + (extraWidth * 0.28f)
                val designationColWidth = baseDesigW + (extraWidth * 0.16f)
                val areaColWidth = baseAreaW + (extraWidth * 0.22f)
                val depotColWidth = baseDepotW + (extraWidth * 0.22f)
                val totalTableWidth = baseSlW + codeColWidth + nameColWidth + designationColWidth +
                    areaColWidth + depotColWidth + activeColWidth + actionColWidth + 7.dp

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(tableHorizontalScroll)
                ) {
                    Column(
                        modifier = Modifier
                            .width(totalTableWidth)
                            .fillMaxHeight()
                            .border(1.dp, borderColor)
                    ) {
                        // Pinned all-bordered Header Row
                        Row(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .height(tableRowHeight)
                                .background(NeonCyan.copy(alpha = 0.14f)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TableHeaderCell("SL", baseSlW, tableHeaderStyle, textAlign = TextAlign.Center)
                            TableVerticalBorder(borderColor)
                            TableHeaderCell("Code", codeColWidth, tableHeaderStyle)
                            TableVerticalBorder(borderColor)
                            TableHeaderCell("Name", nameColWidth, tableHeaderStyle)
                            TableVerticalBorder(borderColor)
                            TableHeaderCell("Desig:", designationColWidth, tableHeaderStyle)
                            TableVerticalBorder(borderColor)
                            TableHeaderCell("Area", areaColWidth, tableHeaderStyle)
                            TableVerticalBorder(borderColor)
                            TableHeaderCell("Depot", depotColWidth, tableHeaderStyle)
                            TableVerticalBorder(borderColor)
                            TableHeaderCell("Active", activeColWidth, tableHeaderStyle, textAlign = TextAlign.Center)
                            TableVerticalBorder(borderColor)
                            TableHeaderCell("Action", actionColWidth, tableHeaderStyle, textAlign = TextAlign.Center)
                        }

                        HorizontalDivider(modifier = Modifier.width(totalTableWidth), thickness = 1.dp, color = borderColor)

                        LazyColumn(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .weight(1f)
                        ) {
                            itemsIndexed(
                                items = displayedMembers,
                                key = { _, member -> member.id }
                            ) { index, member ->
                                val rowBg = if (index % 2 == 0) {
                                    Color.White.copy(alpha = 0.04f)
                                } else {
                                    Color.White.copy(alpha = 0.08f)
                                }
                                Row(
                                    modifier = Modifier
                                        .width(totalTableWidth)
                                        .height(tableRowHeight)
                                        .background(rowBg)
                                        .testTag("member_row_${member.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TableTextCell(
                                        text = (index + 1).toString().padStart(2, '0'),
                                        width = baseSlW,
                                        style = tableBodyStyle.copy(fontWeight = FontWeight.Bold),
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    TableVerticalBorder(borderColor)

                                    TableTextCell(
                                        text = member.code.ifBlank { "-" },
                                        width = codeColWidth,
                                        style = tableBodyStyle,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    TableVerticalBorder(borderColor)

                                    Box(
                                        modifier = Modifier
                                            .width(nameColWidth)
                                            .fillMaxHeight()
                                            .clickable { viewingProfileMemberId = member.id }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .testTag("view_member_profile_${member.id}"),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = member.name,
                                            style = tableBodyStyle.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TableVerticalBorder(borderColor)

                                    val desigTint = when {
                                        ReportAnalyticsCalculator.isAsmDesignation(member.designation) ||
                                            ReportAnalyticsCalculator.isRscDesignation(member.designation) ||
                                            ReportAnalyticsCalculator.isRsmDesignation(member.designation) -> NeonGold
                                        ReportAnalyticsCalculator.isAmDesignation(member.designation) -> NeonCyan
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    val desigWeight = if (
                                        ReportAnalyticsCalculator.isAmDesignation(member.designation) ||
                                        ReportAnalyticsCalculator.isAsmDesignation(member.designation) ||
                                        ReportAnalyticsCalculator.isRscDesignation(member.designation) ||
                                        ReportAnalyticsCalculator.isRsmDesignation(member.designation)
                                    ) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    }
                                    TableTextCell(
                                        text = member.designation.ifBlank { "-" },
                                        width = designationColWidth,
                                        style = tableBodyStyle.copy(fontWeight = desigWeight),
                                        color = desigTint
                                    )
                                    TableVerticalBorder(borderColor)

                                    TableTextCell(
                                        text = member.area.ifBlank { "-" },
                                        width = areaColWidth,
                                        style = tableBodyStyle,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    TableVerticalBorder(borderColor)

                                    TableTextCell(
                                        text = member.depot.ifBlank { "-" },
                                        width = depotColWidth,
                                        style = tableBodyStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TableVerticalBorder(borderColor)

                                    Box(
                                        modifier = Modifier
                                            .width(activeColWidth)
                                            .fillMaxHeight()
                                            .clickable { onToggleActive(member.id, !member.isActive) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier.wrapContentSize(unbounded = true),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Switch(
                                                checked = member.isActive,
                                                onCheckedChange = { checked ->
                                                    onToggleActive(member.id, checked)
                                                },
                                                modifier = Modifier
                                                    .scale(0.65f)
                                                    .testTag("member_active_switch_${member.id}")
                                            )
                                        }
                                    }
                                    TableVerticalBorder(borderColor)

                                    Row(
                                        modifier = Modifier
                                            .width(actionColWidth)
                                            .fillMaxHeight()
                                            .padding(horizontal = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    editingMemberId = member.id
                                                    showEditorSheet = true
                                                }
                                                .testTag("edit_member_${member.id}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = "Edit",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .clickable { deletingMemberId = member.id }
                                                .testTag("delete_member_${member.id}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                if (index < displayedMembers.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.width(totalTableWidth),
                                        thickness = 1.dp,
                                        color = borderColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    viewingProfileMember?.let { target ->
        MemberProfileDetailSheet(
            member = target,
            onDismiss = { viewingProfileMemberId = null },
            onToggleActive = { checked -> onToggleActive(target.id, checked) },
            onEdit = {
                viewingProfileMemberId = null
                editingMemberId = target.id
                showEditorSheet = true
            },
            onResetPassword = onResetPassword?.let { resetFn ->
                { resetFn(target) }
            },
            onDelete = {
                viewingProfileMemberId = null
                deletingMemberId = target.id
            }
        )
    }

    if (showEditorSheet) {
        MemberEditorModalSheet(
            editingMember = editingMember,
            isSaving = isSaving,
            externalSaveError = externalSaveError,
            onDismiss = {
                if (!isSaving) {
                    showEditorSheet = false
                    editingMemberId = null
                }
            },
            onResetPassword = onResetPassword,
            onSave = { editingId, code, name, designation, area, phone, depot, isActive, email, address, joiningDate ->
                onSaveMember(
                    editingId,
                    name,
                    designation,
                    phone,
                    depot,
                    isActive,
                    email,
                    address,
                    joiningDate,
                    code,
                    area
                ) { ok ->
                    if (ok) {
                        showEditorSheet = false
                        editingMemberId = null
                    }
                }
            }
        )
    }

    deletingMember?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingMemberId = null },
            containerColor = CardSurfaceSolid,
            titleContentColor = GlassTextPrimary,
            textContentColor = GlassTextSecondary,
            title = { Text("Delete Member?") },
            text = { Text("${target.name} will be permanently removed from the member list.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMember(target)
                        deletingMemberId = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = ExpenseCrimson),
                    modifier = Modifier.testTag("confirm_delete_member_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingMemberId = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun TableVerticalBorder(color: Color) {
    VerticalDivider(
        modifier = Modifier.fillMaxHeight(),
        thickness = 1.dp,
        color = color
    )
}

@Composable
private fun TableHeaderCell(
    text: String,
    width: Dp,
    style: TextStyle,
    textAlign: TextAlign = TextAlign.Start
) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        contentAlignment = if (textAlign == TextAlign.Center) Alignment.Center else Alignment.CenterStart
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
private fun TableTextCell(
    text: String,
    width: Dp,
    style: TextStyle,
    color: Color,
    textAlign: TextAlign = TextAlign.Start
) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        contentAlignment = if (textAlign == TextAlign.Center) Alignment.Center else Alignment.CenterStart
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemberProfileDetailSheet(
    member: Member,
    onDismiss: () -> Unit,
    onToggleActive: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onResetPassword: (() -> Unit)?,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val linkStore = remember(context) { MemberAppLinkStore(context) }
    val inviteText = remember(member.code, linkStore) {
        linkStore.buildMemberInviteText(member.code.trim().takeIf { it.isNotEmpty() })
    }
    var linkStatusMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardSurfaceSolid,
        contentColor = GlassTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(bottom = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .glossyMetallicSurface(
                        shape = RoundedCornerShape(22.dp),
                        accentColor = NeonCyan,
                        secondaryGlow = NeonEmerald,
                        borderWidth = 1.5.dp,
                        isHero = true
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MemberAvatarView(
                            name = member.name,
                            photoPath = member.profilePhotoPath,
                            size = 60.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = member.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = GlassTextPrimary
                            )
                            val profileMeta = listOfNotNull(
                                member.designation.takeIf { it.isNotBlank() },
                                member.depot.takeIf { it.isNotBlank() }
                            ).joinToString(" • ")
                            if (profileMeta.isNotBlank()) {
                                Text(
                                    text = profileMeta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GlassTextSecondary
                                )
                            }
                        }
                        Switch(
                            checked = member.isActive,
                            onCheckedChange = onToggleActive
                        )
                    }

                    GlossyInnerMetricTile(
                        accentColor = NeonBlue,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ProfileSheetFieldRow("Code (Login ID)", member.code.ifBlank { "-" })
                            ProfileSheetFieldRow(
                                "Password",
                                if (member.isDefaultPassword) {
                                    if (member.code.isNotBlank()) "${member.code} (Default)" else "Code not set"
                                } else {
                                    "Changed by member"
                                }
                            )
                            ProfileSheetFieldRow("Desig:", member.designation.ifBlank { "-" })
                            ProfileSheetFieldRow("Area", member.area.ifBlank { "-" })
                            ProfileSheetFieldRow("Depot", member.depot.ifBlank { "-" })
                            ProfileSheetFieldRow("Phone", member.phone.ifBlank { "-" })
                            ProfileSheetFieldRow("Email", member.email.ifBlank { "-" })
                            ProfileSheetFieldRow("Address", member.address.ifBlank { "-" })
                            ProfileSheetFieldRow("Sales", BanglaFormatters.formatBdt(member.salesAmount))
                            ProfileSheetFieldRow(
                                "Joining Date",
                                if (member.joiningDate.isNotBlank()) BanglaFormatters.formatBanglaDate(member.joiningDate) else "-"
                            )
                        }
                    }

                    GlossyInnerMetricTile(
                        accentColor = NeonCyan,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Member App Link",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = NeonCyan
                            )
                            Text(
                                text = inviteText,
                                style = MaterialTheme.typography.bodySmall,
                                color = GlassTextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Member Login Link", inviteText))
                                        linkStatusMessage = "Link and login details copied"
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = CardInnerTileSolid,
                                        contentColor = GlassTextPrimary
                                    ),
                                    border = BorderStroke(1.dp, MetallicSilverRim.copy(alpha = 0.40f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .hisab3DButtonSurface(accentColor = NeonCyan, cornerRadius = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        tint = NeonCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, inviteText)
                                        }
                                        val chooser = Intent.createChooser(shareIntent, "Share Member Link").apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(chooser)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = CardInnerTileSolid,
                                        contentColor = GlassTextPrimary
                                    ),
                                    border = BorderStroke(1.dp, MetallicSilverRim.copy(alpha = 0.40f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .hisab3DButtonSurface(accentColor = NeonEmerald, cornerRadius = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Share,
                                        contentDescription = null,
                                        tint = NeonEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share")
                                }
                            }
                            if (!linkStatusMessage.isNullOrBlank()) {
                                Text(
                                    text = linkStatusMessage ?: "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onEdit,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandHeroStart,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .hisab3DButtonSurface(accentColor = NeonCyan, cornerRadius = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Edit", fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }

                    if (!member.isDefaultPassword && member.code.isNotBlank() && onResetPassword != null) {
                        TextButton(
                            onClick = {
                                onResetPassword()
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Reset Password to Default (${member.code})")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSheetFieldRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MemberEditorModalSheet(
    editingMember: Member?,
    isSaving: Boolean = false,
    externalSaveError: String? = null,
    onDismiss: () -> Unit,
    onResetPassword: ((Member) -> Unit)? = null,
    onSave: (
        editingId: String?,
        code: String,
        name: String,
        designation: String,
        area: String,
        phone: String,
        depot: String,
        isActive: Boolean,
        email: String,
        address: String,
        joiningDate: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val formKey = editingMember?.id ?: "__new_member__"
    var code by rememberSaveable(formKey) { mutableStateOf(editingMember?.code ?: "") }
    var name by rememberSaveable(formKey) { mutableStateOf(editingMember?.name ?: "") }
    var designation by rememberSaveable(formKey) { mutableStateOf(editingMember?.designation ?: "") }
    var area by rememberSaveable(formKey) { mutableStateOf(editingMember?.area ?: "") }
    var phone by rememberSaveable(formKey) { mutableStateOf(editingMember?.phone ?: "") }
    var depot by rememberSaveable(formKey) { mutableStateOf(editingMember?.depot ?: "") }
    var email by rememberSaveable(formKey) { mutableStateOf(editingMember?.email ?: "") }
    var address by rememberSaveable(formKey) { mutableStateOf(editingMember?.address ?: "") }
    var joiningDate by rememberSaveable(formKey) {
        mutableStateOf(editingMember?.joiningDate?.ifBlank { BanglaFormatters.todayIso() } ?: BanglaFormatters.todayIso())
    }
    var isActive by rememberSaveable(formKey) { mutableStateOf(editingMember?.isActive ?: true) }
    var errorMessage by remember(formKey) { mutableStateOf<String?>(null) }
    var didAttemptSave by remember(formKey) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        containerColor = CardSurfaceSolid,
        contentColor = GlassTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(bottom = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .glossyMetallicSurface(
                        shape = RoundedCornerShape(22.dp),
                        accentColor = NeonCyan,
                        secondaryGlow = NeonEmerald,
                        borderWidth = 1.5.dp,
                        isHero = true
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlossyFormSectionHeader(
                        icon = Icons.Outlined.Groups,
                        title = if (editingMember == null) "Add New Member" else "Edit Member Profile",
                        subtitle = if (editingMember == null) "Create Login Code & Profile" else "Update Details",
                        glowColor = NeonCyan
                    )

                    // 3D Card 1: Member Identity & Assignment
                    GlossyInnerMetricTile(
                        accentColor = NeonCyan,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Badge,
                                    contentDescription = null,
                                    tint = NeonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Identity & Role",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonCyan
                                )
                            }

                            OutlinedTextField(
                                value = code,
                                onValueChange = {
                                    code = it
                                    errorMessage = null
                                    didAttemptSave = false
                                },
                                label = { Text("Code (Login ID & Default Password)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonCyan)
                                    .testTag("member_code_input")
                            )

                            OutlinedTextField(
                                value = name,
                                onValueChange = {
                                    name = it
                                    errorMessage = null
                                    didAttemptSave = false
                                },
                                label = { Text("Name") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonCyan)
                                    .testTag("member_name_input")
                            )

                            OutlinedTextField(
                                value = designation,
                                onValueChange = {
                                    designation = it
                                    errorMessage = null
                                },
                                label = { Text("Designation") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonCyan)
                                    .testTag("member_designation_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("MPO", "AM", "RSC", "RSM", "ASM").forEach { roleChip ->
                                    val isPicked = designation.trim().equals(roleChip, ignoreCase = true)
                                    FilterChip(
                                        selected = isPicked,
                                        onClick = {
                                            designation = roleChip
                                            errorMessage = null
                                        },
                                        label = { Text(roleChip) },
                                        colors = hisabFilterChipColors(accentColor = NeonCyan),
                                        border = hisabFilterChipBorder(selected = isPicked, accentColor = NeonCyan),
                                        modifier = Modifier.testTag("member_designation_chip_${roleChip.lowercase()}")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = area,
                                onValueChange = {
                                    area = it
                                    errorMessage = null
                                },
                                label = { Text("Area") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonCyan)
                                    .testTag("member_area_input")
                            )

                            OutlinedTextField(
                                value = depot,
                                onValueChange = {
                                    depot = it
                                    errorMessage = null
                                },
                                label = { Text("Depot") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonCyan)
                                    .testTag("member_depot_input")
                            )
                        }
                    }

                    // 3D Card 2: Contact, Joining & Active Status
                    GlossyInnerMetricTile(
                        accentColor = NeonPurple,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContactPhone,
                                    contentDescription = null,
                                    tint = NeonPurple,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Contact & Status",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonPurple
                                )
                            }

                            OutlinedTextField(
                                value = phone,
                                onValueChange = {
                                    phone = it
                                    errorMessage = null
                                },
                                label = { Text("Phone (Optional)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonPurple),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonPurple)
                                    .testTag("member_phone_input")
                            )

                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text("Email (Optional)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonPurple),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonPurple)
                                    .testTag("member_email_input")
                            )

                            OutlinedTextField(
                                value = address,
                                onValueChange = { address = it },
                                label = { Text("Address (Optional)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonPurple),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonPurple)
                                    .testTag("member_address_input")
                            )

                            OutlinedTextField(
                                value = joiningDate,
                                onValueChange = { joiningDate = it },
                                label = { Text("Joining Date (YYYY-MM-DD)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                shape = RoundedCornerShape(12.dp),
                                colors = hisabFormFieldColors(accentColor = NeonPurple),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .hisab3DFieldDepth(accentColor = NeonPurple)
                                    .testTag("member_joining_date_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Active Status",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = GlassTextPrimary
                                    )
                                    Text(
                                        text = if (isActive) "Active (ON)" else "Inactive (OFF)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GlassTextSecondary
                                    )
                                }
                                Switch(
                                    checked = isActive,
                                    onCheckedChange = { isActive = it },
                                    modifier = Modifier.testTag("member_editor_active_switch")
                                )
                            }
                        }
                    }

                    // 3D Card 3: Login Credentials Preview
                    val previewCredential = code.trim().ifBlank { "Member Code" }
                    GlossyInnerMetricTile(
                        accentColor = NeonEmerald,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Member App Login Credentials",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = IncomeEmerald
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Login ID: $previewCredential  •  Password: $previewCredential",
                                style = MaterialTheme.typography.bodySmall,
                                color = GlassTextPrimary
                            )
                            if (editingMember != null && !editingMember.isDefaultPassword && code.isNotBlank() && onResetPassword != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(
                                    onClick = {
                                        onResetPassword(editingMember)
                                        onDismiss()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("reset_member_password_button")
                                ) {
                                    Text("Reset Password to Default ($previewCredential)")
                                }
                            }
                        }
                    }

                    val displayedError = errorMessage ?: if (didAttemptSave) externalSaveError else null
                    if (!displayedError.isNullOrBlank()) {
                        GlossyInnerMetricTile(
                            accentColor = ExpenseCrimson,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = displayedError,
                                style = MaterialTheme.typography.bodySmall,
                                color = ExpenseCrimson,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }

                    // 3D Tactile Push Button
                    val saveInteraction = remember { MutableInteractionSource() }
                    val isSavePressed by saveInteraction.collectIsPressedAsState()
                    val savePressOffset by animateDpAsState(
                        targetValue = if (isSavePressed) 3.dp else 0.dp,
                        animationSpec = spring(stiffness = 750f),
                        label = "member_save_3d_press"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .offset(y = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.28f))
                        )
                        Button(
                            onClick = {
                                if (code.isBlank()) {
                                    errorMessage = "Please enter member code."
                                    return@Button
                                }
                                if (name.isBlank()) {
                                    errorMessage = "Please enter member name."
                                    return@Button
                                }
                                didAttemptSave = true
                                onSave(
                                    editingMember?.id,
                                    code,
                                    name,
                                    designation,
                                    area,
                                    phone,
                                    depot,
                                    isActive,
                                    email,
                                    address,
                                    joiningDate
                                )
                            },
                            enabled = !isSaving,
                            interactionSource = saveInteraction,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandHeroStart,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .offset(y = savePressOffset)
                                .hisab3DButtonSurface(accentColor = NeonCyan, cornerRadius = 14.dp)
                                .testTag("save_member_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isSaving -> "Saving..."
                                    editingMember == null -> "Save Member"
                                    else -> "Update Member"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
