package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.format.Formatters
import com.example.data.entity.FinancialTransactionEntity
import com.example.domain.TransactionSummaryFormatter
import com.example.domain.TransactionSummaryReport
import com.example.ui.theme.LocalNeuPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TransactionSummaryDialog(
    transactions: List<FinancialTransactionEntity>,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val context = LocalContext.current
    var actionNotice by remember { mutableStateOf<String?>(null) }

    val syncReport = remember(transactions) {
        if (transactions.size <= 200) TransactionSummaryFormatter.generate(transactions) else null
    }
    val asyncReport by produceState<TransactionSummaryReport?>(initialValue = syncReport, transactions) {
        value = syncReport ?: withContext(Dispatchers.Default) {
            TransactionSummaryFormatter.generate(transactions)
        }
    }
    val report = syncReport ?: asyncReport

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.testTag("summary_report_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = "Financial summary report",
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Financial summary report",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Horinadighi Branch · All recorded transactions",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
            }
        },
        text = {
            val currentReport = report
            if (currentReport == null) {
                Text(
                    text = "Preparing summary report...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondaryText
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .appleInsetSurface(cornerRadius = 12.dp)
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            KeyValueRow("Active transactions", Formatters.count(currentReport.totalActiveTransactions))
                            KeyValueRow("Medicine cost", Formatters.currency(currentReport.totalMedicineCostPaisa))
                            KeyValueRow("Collected", Formatters.currency(currentReport.totalCollectedPaisa), highlight = true)
                            KeyValueRow("Remaining due", Formatters.currency(currentReport.totalRemainingDuePaisa))
                        }
                    }

                    HorizontalDivider(color = palette.hairline, thickness = 1.dp)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 320.dp)
                            .appleInsetSurface(cornerRadius = 12.dp)
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                    ) {
                        SelectionContainer {
                            Text(
                                text = currentReport.formattedText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 18.sp
                                ),
                                color = palette.primaryText,
                                modifier = Modifier.testTag("summary_report_text")
                            )
                        }
                    }

                    if (actionNotice != null) {
                        Text(
                            text = actionNotice!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.accent
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeuButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText(
                                        "J.H. Medicine Summary Report",
                                        currentReport.formattedText
                                    )
                                )
                                actionNotice = "Summary copied to clipboard."
                            },
                            primary = false,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("summary_report_copy_button")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy text", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy text", style = MaterialTheme.typography.labelMedium)
                        }

                        NeuButton(
                            onClick = {
                                runCatching {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "J.H. Medicine Financial Summary Report")
                                        putExtra(Intent.EXTRA_TEXT, currentReport.formattedText)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share summary report")
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }.onFailure {
                                    actionNotice = "No compatible sharing app is available."
                                }
                            },
                            primary = true,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("summary_report_share_button")
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = "Share summary", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share text", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("summary_report_close_button")
            ) {
                Text("Close")
            }
        }
    )
}
