package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.format.Formatters
import com.example.core.performance.LocalPerformanceConfig
import com.example.data.entity.AuditLogEntity
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilterSquareChip
import com.example.ui.components.KeycapBadge
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuTextField
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.SecurityUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class AuditLogsDerivedState(
    val actions: List<String> = emptyList(),
    val filtered: List<AuditLogEntity> = emptyList()
)

@Composable
fun AuditLogsScreen(
    logs: List<AuditLogEntity>,
    uiState: SecurityUiState,
    onVerifyChain: () -> Unit,
    onClearMessage: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val perfConfig = LocalPerformanceConfig.current
    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var actionFilter by remember { mutableStateOf<String?>(null) }
    var visibleLimit by remember(debouncedQuery, actionFilter, perfConfig.listPageSize) {
        mutableIntStateOf(perfConfig.listPageSize)
    }

    LaunchedEffect(searchQuery, perfConfig.searchDebounceMs) {
        if (searchQuery.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(perfConfig.searchDebounceMs)
            debouncedQuery = searchQuery
        }
    }

    val derived by produceState(
        initialValue = AuditLogsDerivedState(),
        logs, debouncedQuery, actionFilter
    ) {
        value = withContext(Dispatchers.Default) {
            val actionSet = LinkedHashSet<String>()
            val filteredList = ArrayList<AuditLogEntity>(logs.size)
            for (log in logs) {
                actionSet.add(log.action)
                val matchAction = actionFilter == null || log.action == actionFilter
                val matchQuery = debouncedQuery.isBlank() ||
                    log.summary.contains(debouncedQuery, true) ||
                    log.userName.contains(debouncedQuery, true) ||
                    log.entityId.contains(debouncedQuery, true)
                if (matchAction && matchQuery) {
                    filteredList.add(log)
                }
            }
            AuditLogsDerivedState(actions = actionSet.toList(), filtered = filteredList)
        }
    }
    val actions = derived.actions
    val filtered = derived.filtered
    val visibleLogs = remember(filtered, visibleLimit) { filtered.take(visibleLimit) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("audit_logs_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Audit trail",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Append-only tamper-evident SHA-256 hash chain",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
                NeuButton(
                    onClick = onVerifyChain,
                    primary = false,
                    modifier = Modifier.testTag("verify_audit_chain_button")
                ) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = "Verify hash chain", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Verify", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (uiState.message != null) {
            item {
                LedgerCard(padding = 12.dp, highlightBorder = !uiState.isError) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = uiState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isError) palette.danger else palette.success,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearMessage) { Text("Dismiss") }
                    }
                }
            }
        }

        item {
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NeuTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "Search audit trail",
                        placeholder = "User, entity, or detail",
                        leadingIcon = Icons.Outlined.Search,
                        trailingContent = { KeycapBadge(label = "/") }
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterSquareChip(
                                label = "All events",
                                selected = actionFilter == null,
                                onClick = { actionFilter = null }
                            )
                        }
                        items(actions) { act ->
                            FilterSquareChip(
                                label = act,
                                selected = actionFilter == act,
                                onClick = { actionFilter = act }
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.History,
                    title = "No audit entries found",
                    subtitle = "Security and financial changes are recorded automatically."
                )
            }
        } else {
            items(visibleLogs, key = { it.id }, contentType = { "audit_log_card" }) { log ->
                LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${log.action}  |  ${log.userName}", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                        StatusTag(
                            text = log.userRole,
                            tone = if (log.action == "Failed login") StatusTone.Error else StatusTone.Neutral
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(log.summary, style = MaterialTheme.typography.bodySmall, color = palette.primaryText)
                    if (log.reason.isNotBlank()) {
                        Text("Reason: ${log.reason}", style = MaterialTheme.typography.bodySmall, color = palette.secondaryText)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${Formatters.dateTime(log.createdAt)}  |  Hash: ${log.integrityHash.take(12)}...",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mutedText
                    )
                }
            }
            if (visibleLogs.size < filtered.size) {
                item(contentType = "pagination_action") {
                    TextButton(
                        onClick = { visibleLimit += perfConfig.listPageSize },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Show more (${filtered.size - visibleLogs.size} remaining)")
                    }
                }
            }
        }

        item { CopyrightFooter() }
    }
}
