package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.Formatters
import com.example.model.MemberProfile
import com.example.model.PartyRecord
import com.example.model.PaymentMode
import com.example.ui.theme.KhataTheme

@Composable
fun KhataCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardModifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    Surface(
        modifier = cardModifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

/**
 * Impossible-to-miss, WCAG-compliant error banner for critical validation issues
 * (e.g. insufficient stock, payment exceeding balance, missing required justification).
 */
@Composable
fun KhataErrorBanner(
    title: String,
    messages: List<String>,
    hint: String? = null,
    modifier: Modifier = Modifier,
    testTag: String = "khata_error_banner"
) {
    val khataColors = KhataTheme.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        color = khataColors.negativeContainer,
        border = BorderStroke(2.dp, khataColors.negativeBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Error,
                contentDescription = "Validation error",
                tint = khataColors.negativeText,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(24.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = khataColors.onNegativeContainer
                )
                messages.forEach { msg ->
                    Text(
                        text = "• $msg",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = khataColors.onNegativeContainer
                    )
                }
                if (!hint.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = khataColors.negativeText
                    )
                }
            }
        }
    }
}

/**
 * High-contrast warning banner for important alerts (legacy review, high wastage, etc.).
 */
@Composable
fun KhataWarningBanner(
    title: String,
    message: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    testTag: String = ""
) {
    val khataColors = KhataTheme.colors
    val baseMod = modifier
        .fillMaxWidth()
        .let { if (testTag.isNotBlank()) it.testTag(testTag) else it }
        .let { if (onActionClick != null) it.clickable(onClick = onActionClick) else it }

    Surface(
        modifier = baseMod,
        shape = MaterialTheme.shapes.medium,
        color = khataColors.warningContainer,
        border = BorderStroke(1.5.dp, khataColors.warningBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "Warning",
                    tint = khataColors.warningText,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = khataColors.onWarningContainer
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = khataColors.onWarningContainer
                    )
                }
            }
            if (!actionLabel.isNullOrBlank() && onActionClick != null) {
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onActionClick,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = khataColors.warningBorder.copy(alpha = 0.22f),
                        contentColor = khataColors.onWarningContainer
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(actionLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Standard high-contrast OutlinedTextField color configuration ensuring clear
 * borders, readable placeholders, and unmistakable red error highlighting in
 * both Light and Dark themes.
 */
@Composable
fun khataTextFieldColors(): TextFieldColors {
    val cs = MaterialTheme.colorScheme
    val kc = KhataTheme.colors
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = cs.onSurface,
        unfocusedTextColor = cs.onSurface,
        disabledTextColor = kc.disabledText,
        errorTextColor = cs.onSurface,
        focusedContainerColor = cs.surface,
        unfocusedContainerColor = cs.surface,
        disabledContainerColor = cs.surfaceVariant,
        errorContainerColor = kc.negativeContainer.copy(alpha = 0.45f),
        cursorColor = cs.primary,
        errorCursorColor = kc.negativeText,
        focusedBorderColor = cs.primary,
        unfocusedBorderColor = cs.outline,
        disabledBorderColor = cs.outlineVariant,
        errorBorderColor = kc.negativeBorder,
        focusedLabelColor = cs.primary,
        unfocusedLabelColor = cs.onSurfaceVariant,
        disabledLabelColor = kc.disabledText,
        errorLabelColor = kc.negativeText,
        focusedPlaceholderColor = cs.onSurfaceVariant,
        unfocusedPlaceholderColor = cs.onSurfaceVariant,
        focusedSupportingTextColor = cs.onSurfaceVariant,
        unfocusedSupportingTextColor = cs.onSurfaceVariant,
        errorSupportingTextColor = kc.negativeText
    )
}

@Composable
fun BigActionButton(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val kc = KhataTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 56.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        border = border,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = kc.disabledText
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncAndOperatorTopBar(
    businessName: String,
    operator: MemberProfile?,
    isOnline: Boolean,
    hasPendingWrites: Boolean,
    pendingSheetsCount: Int,
    onSwitchOperatorClick: () -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val kc = KhataTheme.colors
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = businessName.ifBlank { "Mungfali Khata" },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Operator Switcher Chip
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(onClick = onSwitchOperatorClick)
                                    .testTag("switch_operator_pill"),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = "Current Operator",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "${operator?.name ?: "Owner"} (${operator?.role ?: "OWNER"})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1
                                    )
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = "Switch User",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            // Sync Status Indicator
                            val (dotColor, statusText) = when {
                                !isOnline -> kc.negativeText to "Offline"
                                hasPendingWrites -> kc.warningText to "Syncing..."
                                pendingSheetsCount > 0 -> kc.warningText to "Synced • $pendingSheetsCount sheet"
                                else -> kc.positiveText to "Synced"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.testTag("sync_status_indicator")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onSearchClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("top_search_button")
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "Search entries",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = onSettingsClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("top_settings_button")
                        ) {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
fun NumericTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    prefixText: String? = null,
    suffixText: String? = null,
    allowDecimal: Boolean = true,
    enableVoice: Boolean = false,
    isError: Boolean = false,
    supportingErrorText: String? = null,
    testTag: String = ""
) {
    val kc = KhataTheme.colors
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            val extracted = Regex("[0-9]+(\\.[0-9]+)?").find(spoken.replace(",", ""))?.value
            if (!extracted.isNullOrBlank()) {
                onValueChange(extracted)
            }
        }
    }

    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val filtered = if (allowDecimal) {
                raw.filter { it.isDigit() || it == '.' }
            } else {
                raw.filter { it.isDigit() }
            }
            if (filtered.count { it == '.' } <= 1) {
                onValueChange(filtered)
            }
        },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = if (isError && !supportingErrorText.isNullOrBlank()) {
            {
                Text(
                    text = supportingErrorText,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = kc.negativeText
                )
            }
        } else null,
        prefix = prefixText?.let { { Text(it, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) } },
        suffix = suffixText?.let { { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        trailingIcon = when {
            isError && !enableVoice -> {
                {
                    Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = "Invalid value",
                        tint = kc.negativeText
                    )
                }
            }
            enableVoice -> {
                {
                    IconButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak $label")
                            }
                            try {
                                voiceLauncher.launch(intent)
                            } catch (_: Exception) {
                                // Device does not have speech recognizer installed
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isError) Icons.Default.Error else Icons.Default.Mic,
                            contentDescription = if (isError) "Invalid value" else "Voice number entry",
                            tint = if (isError) kc.negativeText else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            else -> null
        },
        colors = khataTextFieldColors(),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (allowDecimal) KeyboardType.Decimal else KeyboardType.Number
        ),
        modifier = modifier.let { if (testTag.isNotBlank()) it.testTag(testTag) else it }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateSelectorField(
    label: String,
    dateMillis: Long,
    onDateSelected: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPicker by remember { mutableStateOf(false) }
    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable { showPicker = true },
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text(
                    Formatters.formatFullDate(dateMillis),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Icon(Icons.Default.CalendarToday, contentDescription = "Pick Date", tint = MaterialTheme.colorScheme.primary)
        }
    }

    if (showPicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = dateMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onDateSelected(it) }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
fun PaymentModeSelector(
    selected: PaymentMode,
    onSelect: (PaymentMode) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(PaymentMode.entries) { mode ->
            FilterChip(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                label = {
                    Text(
                        when (mode) {
                            PaymentMode.CASH -> "Cash"
                            PaymentMode.UPI -> "UPI"
                            PaymentMode.BANK_TRANSFER -> "Bank"
                            PaymentMode.CHEQUE -> "Cheque"
                            PaymentMode.OTHER -> "Other"
                        }
                    )
                }
            )
        }
    }
}

@Composable
fun SearchablePartySelector(
    label: String,
    parties: List<PartyRecord>,
    selectedParty: PartyRecord?,
    onSelect: (PartyRecord) -> Unit,
    onQuickAddClick: () -> Unit,
    testTag: String = "party_selector"
) {
    var showDialog by remember { mutableStateOf(false) }

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showDialog = true }
            .testTag(testTag),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (selectedParty == null) 1.5.dp else 1.dp,
            color = if (selectedParty == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = selectedParty?.name ?: "Tap to choose $label",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selectedParty != null) FontWeight.Bold else FontWeight.Medium,
                    color = if (selectedParty != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!selectedParty?.phone.isNullOrBlank()) {
                    Text(selectedParty!!.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = "Select $label",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }

    if (showDialog) {
        var query by remember { mutableStateOf("") }
        val filtered = remember(parties, query) {
            val q = query.trim().lowercase()
            parties.filter { it.active }.filter {
                q.isEmpty() || it.name.lowercase().contains(q) || it.phone.lowercase().contains(q)
            }
        }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Select $label")
                    TextButton(onClick = {
                        showDialog = false
                        onQuickAddClick()
                    }) {
                        Text("+ New")
                    }
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search name or phone...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        colors = khataTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    if (filtered.isEmpty()) {
                        Text(
                            "No $label found. Tap '+ New' above to add.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(filtered, key = { it.id }) { party ->
                                val isSelected = party.id == selectedParty?.id
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelect(party)
                                            showDialog = false
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            party.name,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (party.phone.isNotBlank() || party.location.isNotBlank()) {
                                            Text(
                                                listOf(party.phone, party.location).filter { it.isNotBlank() }.joinToString(" • "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
fun OperatorSwitcherDialog(
    members: List<MemberProfile>,
    activeMember: MemberProfile?,
    onSelectMember: (MemberProfile) -> Unit,
    onDismiss: () -> Unit
) {
    var pendingPinMember by remember { mutableStateOf<MemberProfile?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Switch User / Operator") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pendingPinMember != null) {
                    val m = pendingPinMember!!
                    Text("Enter PIN for ${m.name} (${m.role})", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it.filter { c -> c.isDigit() }.take(6); pinError = null },
                        label = { Text("PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pinError != null,
                        supportingText = pinError?.let { { Text(it, fontWeight = FontWeight.SemiBold) } },
                        colors = khataTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { pendingPinMember = null; pinInput = ""; pinError = null }) {
                            Text("Back")
                        }
                        Button(onClick = {
                            if (Formatters.hashPin(pinInput) == m.pinHash) {
                                onSelectMember(m)
                                onDismiss()
                            } else {
                                pinError = "Incorrect PIN"
                            }
                        }) { Text("Confirm") }
                    }
                } else {
                    val activeList = members.filter { it.active }
                    if (activeList.isEmpty()) {
                        Text("No active members configured yet.")
                    } else {
                        activeList.forEach { member ->
                            val isSelected = member.id == activeMember?.id
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (member.pinHash.isNotBlank() && !isSelected) {
                                            pendingPinMember = member
                                            pinInput = ""
                                            pinError = null
                                        } else {
                                            onSelectMember(member)
                                            onDismiss()
                                        }
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            member.name,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            member.role,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (member.pinHash.isNotBlank()) {
                                            Icon(Icons.Default.Lock, contentDescription = "PIN protected", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        if (isSelected) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
