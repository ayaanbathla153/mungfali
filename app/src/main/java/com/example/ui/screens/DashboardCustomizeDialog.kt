package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.DashboardPanelConfig
import com.example.domain.DashboardPreferenceManager
import com.example.ui.components.KhataCard

@Composable
fun DashboardCustomizeDialog(
    currentPanels: List<DashboardPanelConfig>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<DashboardPanelConfig>) -> Unit,
    onResetDefault: () -> Unit
) {
    var draftPanels by remember(currentPanels) { mutableStateOf(currentPanels) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Customize Dashboard", fontWeight = FontWeight.Bold)
                TextButton(
                    onClick = {
                        draftPanels = DashboardPreferenceManager.resetToDefault()
                        onResetDefault()
                    },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("dashboard_reset_default_button")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Show, hide, or reorder dashboard panels. Hidden panels do not affect accounting or reports.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                draftPanels.forEachIndexed { index, panel ->
                    KhataCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_panel_item_${panel.id.name}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = {
                                        draftPanels = DashboardPreferenceManager.movePanel(draftPanels, index, index - 1)
                                    },
                                    enabled = index > 0 && !isBusy,
                                    modifier = Modifier.size(28.dp).testTag("panel_up_${panel.id.name}")
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = {
                                        draftPanels = DashboardPreferenceManager.movePanel(draftPanels, index, index + 1)
                                    },
                                    enabled = index < draftPanels.lastIndex && !isBusy,
                                    modifier = Modifier.size(28.dp).testTag("panel_down_${panel.id.name}")
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(16.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = panel.id.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = panel.id.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = panel.enabled,
                                onCheckedChange = { checked ->
                                    draftPanels = DashboardPreferenceManager.toggleVisibility(draftPanels, panel.id, checked)
                                },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("panel_toggle_${panel.id.name}")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draftPanels) },
                enabled = !isBusy,
                modifier = Modifier.testTag("dashboard_save_button")
            ) {
                Text(if (isBusy) "Saving..." else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("Cancel")
            }
        }
    )
}
