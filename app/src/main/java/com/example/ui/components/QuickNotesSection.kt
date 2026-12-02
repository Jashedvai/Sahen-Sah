package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.format.Formatters
import com.example.data.Note
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.NoteSaveStatus
import com.example.ui.viewmodel.QuickNoteEditorState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Formats epoch millis in the device's current local date and time for Quick Notes.
 */
fun formatDeviceLocalNoteTimestamp(epochMillis: Long): String {
    val pattern = "dd MMM yyyy, hh:mm a"
    val sdf = SimpleDateFormat(pattern, Locale.getDefault()).apply {
        timeZone = TimeZone.getDefault()
    }
    return sdf.format(Date(epochMillis))
}

fun buildNoteShareChooserIntent(
    noteContent: String,
    chooserTitle: String = "Share note"
): Intent {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, noteContent)
    }
    return Intent.createChooser(sendIntent, chooserTitle).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

fun launchNoteShare(
    context: Context,
    noteContent: String,
    onFeedback: (String) -> Unit
): Boolean {
    if (noteContent.isBlank()) {
        onFeedback("Type a note before sharing.")
        return false
    }
    return try {
        val chooser = buildNoteShareChooserIntent(noteContent)
        context.startActivity(chooser)
        true
    } catch (_: ActivityNotFoundException) {
        onFeedback("No compatible app is available to share plain text.")
        false
    } catch (_: Exception) {
        onFeedback("Unable to open sharing options on this device.")
        false
    }
}

fun copyNoteToClipboard(
    context: Context,
    noteContent: String,
    onFeedback: (String) -> Unit
): Boolean {
    if (noteContent.isEmpty()) {
        onFeedback("Nothing to copy yet.")
        return false
    }
    return try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            onFeedback("Clipboard is unavailable on this device.")
            false
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("Quick note", noteContent))
            onFeedback("Copied to clipboard.")
            true
        }
    } catch (_: Exception) {
        onFeedback("Unable to copy note.")
        false
    }
}

@Composable
fun QuickNotesDashboardCard(
    notes: List<Note>,
    feedbackMessage: String?,
    onCreateNewNote: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onToggleComplete: (Long) -> Unit,
    onShareNote: (Note) -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    var showAllNotes by remember { mutableStateOf(false) }
    val visibleNotes = remember(notes, showAllNotes) {
        if (showAllNotes || notes.size <= 4) notes else notes.take(4)
    }

    LedgerCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("quick_notes_dashboard_card"),
        padding = 16.dp,
        cornerRadius = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(palette.secondarySurface, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EditNote,
                        contentDescription = "Quick notes",
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Quick notes",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.primaryText
                    )
                    Text(
                        text = if (notes.isEmpty()) {
                            "Auto-saving personal notepad"
                        } else {
                            "${Formatters.count(notes.size)} saved locally"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
            }
            IconButton(
                onClick = onCreateNewNote,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("quick_notes_add_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "New quick note",
                    tint = palette.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        if (!feedbackMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.accentSoft)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("quick_notes_feedback_banner"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = feedbackMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.primaryText,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismissFeedback,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss message",
                        tint = palette.secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (notes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
                    .padding(12.dp)
                    .testTag("quick_notes_empty_state")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "No notes yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Tap + to jot down reminders, to-do lists, or instructions. Writing saves automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleNotes.forEach { note ->
                    QuickNotePreviewRow(
                        note = note,
                        onOpen = { onOpenNote(note.id) },
                        onToggleComplete = { onToggleComplete(note.id) },
                        onShare = { onShareNote(note) }
                    )
                }
                if (notes.size > 4) {
                    TextButton(
                        onClick = { showAllNotes = !showAllNotes },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("quick_notes_toggle_expand")
                    ) {
                        Text(
                            text = if (showAllNotes) {
                                "Show recent 4"
                            } else {
                                "Show all (${Formatters.count(notes.size)})"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickNotePreviewRow(
    note: Note,
    onOpen: () -> Unit,
    onToggleComplete: () -> Unit,
    onShare: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val shape = RoundedCornerShape(12.dp)
    val previewText = note.content.trim().ifEmpty { "Empty note" }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
            .clickable(onClick = onOpen)
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .testTag("quick_note_card_${note.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onToggleComplete,
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("quick_note_toggle_${note.id}")
        ) {
            Icon(
                imageVector = if (note.isCompleted) {
                    Icons.Outlined.CheckCircleOutline
                } else {
                    Icons.Outlined.RadioButtonUnchecked
                },
                contentDescription = if (note.isCompleted) "Mark note incomplete" else "Mark note completed",
                tint = if (note.isCompleted) palette.accent else palette.secondaryText,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = previewText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDecoration = if (note.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                ),
                color = if (note.isCompleted || note.content.isBlank()) {
                    palette.mutedText
                } else {
                    palette.primaryText
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatDeviceLocalNoteTimestamp(note.updatedAt),
                style = MaterialTheme.typography.bodySmall,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onShare,
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("quick_note_share_${note.id}")
        ) {
            Icon(
                imageVector = Icons.Outlined.Share,
                contentDescription = "Share note",
                tint = palette.secondaryText,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun QuickNoteEditorDialog(
    editorState: QuickNoteEditorState,
    onContentChanged: (String) -> Unit,
    onToggleCompletion: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onRequestDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onFlushBackground: () -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var editorFeedback by remember(editorState.sessionKey) { mutableStateOf<String?>(null) }

    BackHandler {
        onClose()
    }

    DisposableEffect(lifecycleOwner, editorState.sessionKey) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                onFlushBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onFlushBackground()
        }
    }

    val statusText = when (editorState.saveStatus) {
        NoteSaveStatus.NEW_DRAFT -> "Auto-saves as you type"
        NoteSaveStatus.TYPING -> "Typing..."
        NoteSaveStatus.SAVING -> "Saving..."
        NoteSaveStatus.SAVED -> "Saved · ${formatDeviceLocalNoteTimestamp(editorState.lastSavedAt ?: editorState.updatedAt)}"
        NoteSaveStatus.ERROR -> editorState.errorMessage ?: "Unable to save"
    }

    val canDelete = !editorState.openedAsNewDraft || editorState.hasPersistedInDb

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(12.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .appleCard(cornerRadius = 20.dp, surfaceColor = palette.primarySurface)
                    .clip(RoundedCornerShape(20.dp))
                    .padding(16.dp)
                    .testTag("quick_note_editor_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top action bar: Back/Close, auto-save status, Copy, Delete, Share (NO Save or Cancel buttons)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("note_editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Close note editor",
                            tint = palette.primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Quick note",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (editorState.saveStatus == NoteSaveStatus.ERROR) {
                                palette.danger
                            } else {
                                palette.secondaryText
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("note_editor_status")
                        )
                    }

                    IconButton(
                        onClick = {
                            val copied = copyNoteToClipboard(context, editorState.content) { msg ->
                                editorFeedback = msg
                            }
                            if (copied) {
                                onCopy()
                            }
                        },
                        enabled = editorState.content.isNotEmpty(),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("note_editor_copy_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy note",
                            tint = if (editorState.content.isNotEmpty()) palette.primaryText else palette.mutedText,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (canDelete) {
                        IconButton(
                            onClick = onRequestDelete,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("note_editor_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete note",
                                tint = palette.danger,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    NeuButton(
                        onClick = {
                            if (editorState.content.isBlank()) {
                                editorFeedback = "Type a note before sharing."
                            } else {
                                onShare()
                            }
                        },
                        enabled = editorState.content.isNotBlank(),
                        primary = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("note_editor_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = "Share note",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (!editorFeedback.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.accentSoft)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("note_editor_feedback"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = editorFeedback.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.primaryText,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { editorFeedback = null },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss feedback",
                                tint = palette.secondaryText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // Comfortable multiline writing surface (concentric 12.dp inner corners inside 20.dp card)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 360.dp)
                        .appleInsetSurface(
                            cornerRadius = 12.dp,
                            surfaceColor = palette.secondarySurface
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    if (editorState.content.isEmpty()) {
                        Text(
                            text = "Start writing anything...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.mutedText
                        )
                    }
                    BasicTextField(
                        value = editorState.content,
                        onValueChange = {
                            editorFeedback = null
                            onContentChanged(it)
                        },
                        singleLine = false,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = palette.primaryText,
                            textDecoration = if (editorState.isCompleted) {
                                TextDecoration.LineThrough
                            } else {
                                TextDecoration.None
                            }
                        ),
                        cursorBrush = SolidColor(palette.accent),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 148.dp)
                            .testTag("note_editor_content_input")
                    )
                }

                HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f), thickness = 1.dp)

                // Footer metadata and completion toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Created ${formatDeviceLocalNoteTimestamp(editorState.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleCompletion)
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("note_editor_complete_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (editorState.isCompleted) {
                                Icons.Outlined.CheckCircleOutline
                            } else {
                                Icons.Outlined.RadioButtonUnchecked
                            },
                            contentDescription = if (editorState.isCompleted) "Mark incomplete" else "Mark completed",
                            tint = if (editorState.isCompleted) palette.accent else palette.secondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (editorState.isCompleted) "Completed" else "Mark done",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (editorState.isCompleted) palette.accent else palette.secondaryText
                        )
                    }
                }
            }
        }
    }

    if (editorState.showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = onDismissDelete,
            containerColor = palette.primarySurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.testTag("note_delete_confirm_dialog"),
            title = {
                Text(
                    text = "Delete note",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.primaryText
                )
            },
            text = {
                Text(
                    text = "Delete this note permanently from this device? Customer and financial records are not affected.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmDelete,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.danger,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("note_delete_confirm_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = onDismissDelete,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier.testTag("note_delete_keep_button")
                ) {
                    Text("Keep")
                }
            }
        )
    }
}
