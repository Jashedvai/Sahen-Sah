package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.contacts.DeviceContactItem
import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.contacts.PhoneNumberOption
import com.example.core.contacts.SelectedContactDetails
import com.example.core.performance.LocalPerformanceConfig
import com.example.core.performance.PerformanceTier
import com.example.data.entity.CustomerEntity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.ContactPickerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class ContactAlphaSection(
    val letter: String,
    val contacts: List<DeviceContactItem>
)

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun ContactInitialsAvatar(
    name: String,
    thumbnailUri: String? = null,
    loadThumbnail: (suspend (String?) -> ImageBitmap?)? = null,
    size: Dp = 48.dp
) {
    val palette = LocalNeuPalette.current
    val perfConfig = LocalPerformanceConfig.current
    val shouldLoadBitmap = thumbnailUri != null &&
        loadThumbnail != null &&
        perfConfig.tier != PerformanceTier.LOW_RAM

    val bitmap by produceState<ImageBitmap?>(initialValue = null, thumbnailUri, shouldLoadBitmap) {
        value = if (shouldLoadBitmap) loadThumbnail.invoke(thumbnailUri) else null
    }

    Box(
        modifier = Modifier
            .size(size)
            .neuInset(cornerRadius = size / 2, surfaceColor = palette.secondarySurface)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = PhoneNumberNormalizer.initials(name),
                style = MaterialTheme.typography.titleSmall,
                color = palette.accent
            )
        }
    }
}

@Composable
fun ContactPickerDialog(
    viewModel: ContactPickerViewModel,
    onContactSelected: (SelectedContactDetails) -> Unit,
    onManualFallback: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val hasAskedBefore by viewModel.hasAskedPermissionBefore.collectAsStateWithLifecycle()

    var multiNumberTarget by remember { mutableStateOf<DeviceContactItem?>(null) }
    var deniedThisSession by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        deniedThisSession = !granted
        viewModel.refreshPermissionState(loadIfGranted = granted)
        if (granted) {
            viewModel.startObservingDeviceContacts()
        }
    }

    // Check permission & start observer ONLY while picker is open
    DisposableEffect(lifecycleOwner, uiState.hasPermission) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionState(loadIfGranted = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (uiState.hasPermission) {
            viewModel.refreshPermissionState(loadIfGranted = true)
            viewModel.startObservingDeviceContacts()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.releaseTransientState()
        }
    }

    val activity = remember(context) { context.findActivity() }
    val showRationale = remember(activity, uiState.hasPermission, hasAskedBefore, deniedThisSession) {
        activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_CONTACTS)
    }
    val permanentlyDenied = !uiState.hasPermission && (hasAskedBefore || deniedThisSession) && !showRationale

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(min = 340.dp, max = 640.dp)
                .testTag("contact_picker_dialog"),
            shape = RoundedCornerShape(16.dp),
            color = palette.primarySurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Select phone contact",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.primaryText
                        )
                        Text(
                            text = if (uiState.hasPermission) {
                                "${uiState.totalMatchingContacts} contacts on this device"
                            } else {
                                "Import name, phone, and email from device"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    if (uiState.hasPermission) {
                        IconButton(
                            onClick = { viewModel.loadInitialOrRefresh(forceRefresh = true) },
                            modifier = Modifier.testTag("contacts_refresh_button")
                        ) {
                            Icon(
                                Icons.Outlined.Refresh,
                                contentDescription = "Refresh contacts",
                                tint = palette.accent
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Outlined.Clear,
                            contentDescription = "Close contact picker",
                            tint = palette.secondaryText
                        )
                    }
                }

                // Privacy note
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.secondarySurface, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = "On-device privacy",
                        tint = palette.secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Contacts are read locally only when you choose one. No address book upload occurs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }

                if (!uiState.hasPermission) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LedgerCard(padding = 16.dp, flat = true, modifier = Modifier.fillMaxWidth()) {
                        Icon(
                            imageVector = Icons.Outlined.Contacts,
                            contentDescription = "Contacts permission",
                            tint = palette.accent,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (permanentlyDenied) {
                                "Contacts permission is turned off in Android settings"
                            } else {
                                "Read-only contacts access needed"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.primaryText
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (permanentlyDenied) {
                                "Enable Contacts permission in App Settings to pick parties without typing, or enter details manually."
                            } else {
                                "Allow read-only access to browse your phone address book and fill party names, phone numbers, and emails automatically."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        if (permanentlyDenied) {
                            NeuButton(
                                onClick = {
                                    val settingsIntent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    runCatching { context.startActivity(settingsIntent) }
                                },
                                primary = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("open_app_settings_button")
                            ) {
                                Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open App Settings", style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            NeuButton(
                                onClick = {
                                    viewModel.markPermissionAsked()
                                    permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                },
                                primary = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("grant_contacts_permission_button")
                            ) {
                                Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (deniedThisSession) "Grant contacts access" else "Continue to contacts",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        NeuButton(
                            onClick = {
                                onDismiss()
                                onManualFallback()
                            },
                            primary = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Enter details manually", style = MaterialTheme.typography.labelLarge)
                        }
                        }
                    }
                } else {
                    // Search bar
                    NeuTextField(
                        value = uiState.searchQuery,
                        onValueChange = { viewModel.updateSearchQuery(it) },
                        label = "",
                        placeholder = "Search name or phone",
                        leadingIcon = Icons.Outlined.Search,
                        trailingContent = if (uiState.searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { viewModel.updateSearchQuery("") },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Outlined.Clear, contentDescription = "Clear search", tint = palette.secondaryText)
                                }
                            }
                        } else null,
                        modifier = Modifier.testTag("contact_picker_search")
                    )

                    val banner = uiState.errorMessage ?: uiState.noticeMessage
                    if (banner != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (uiState.errorMessage != null) palette.danger.copy(alpha = 0.12f)
                                    else palette.accentSoft,
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.errorMessage != null) palette.danger else palette.accent,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.dismissNotice() }) {
                                Text("Dismiss")
                            }
                        }
                    }

                    if (uiState.isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(32.dp))
                                Text(
                                    text = "Reading device contacts...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.secondaryText
                                )
                            }
                        }
                    } else if (uiState.contacts.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Outlined.PersonOutline,
                            title = if (uiState.searchQuery.isNotBlank()) "No matching contacts" else "No phone contacts found",
                            subtitle = if (uiState.searchQuery.isNotBlank()) {
                                "Try another name or digits, or add the customer manually."
                            } else {
                                "This device address book is empty. You can still enter customer details manually."
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        val groupedSections by produceState<List<ContactAlphaSection>>(
                            initialValue = emptyList(),
                            uiState.contacts
                        ) {
                            value = withContext(Dispatchers.Default) {
                                uiState.contacts
                                    .groupBy { item ->
                                        val first = item.displayName.trim().firstOrNull()?.uppercaseChar()
                                        if (first != null && first in 'A'..'Z') first.toString() else "#"
                                    }
                                    .entries
                                    .sortedBy { (letter, _) -> if (letter == "#") "\uFFFF" else letter }
                                    .map { ContactAlphaSection(it.key, it.value) }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(bottom = 4.dp)
                        ) {
                            groupedSections.forEach { section ->
                                item(key = "header_${section.letter}", contentType = "alpha_header") {
                                    Text(
                                        text = section.letter,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = palette.secondaryText,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                    )
                                }
                                items(
                                    items = section.contacts,
                                    key = { it.contactId },
                                    contentType = { "device_contact" }
                                ) { contact ->
                                    DeviceContactRow(
                                        contact = contact,
                                        enabled = !uiState.isResolvingSelection,
                                        loadThumbnail = { viewModel.loadThumbnail(it) },
                                        onClick = {
                                            if (contact.phoneNumbers.size > 1) {
                                                multiNumberTarget = contact
                                            } else {
                                                viewModel.selectContactDetails(
                                                    contact = contact,
                                                    chosenPhone = contact.primaryPhone
                                                ) { details ->
                                                    onContactSelected(details)
                                                }
                                            }
                                        }
                                    )
                                }
                            }

                            if (uiState.hasMore) {
                                item(contentType = "load_more") {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    NeuButton(
                                        onClick = { viewModel.loadNextPage() },
                                        enabled = !uiState.isLoadingMore,
                                        primary = false,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = if (uiState.isLoadingMore) "Loading more..." else "Load more contacts",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.hairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onManualFallback()
                        }
                    ) {
                        Text("Enter manually")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                }
            }
        }
    }

    // Secondary number picker when a contact has multiple phone numbers
    if (multiNumberTarget != null) {
        val target = multiNumberTarget!!
        AlertDialog(
            onDismissRequest = { multiNumberTarget = null },
            containerColor = palette.primarySurface,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Choose phone for ${target.displayName}",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.primaryText
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    target.phoneNumbers.forEach { option ->
                        LedgerCard(
                            flat = true,
                            padding = 12.dp,
                            onClick = {
                                multiNumberTarget = null
                                viewModel.selectContactDetails(target, option) { details ->
                                    onContactSelected(details)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.displayNumber,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.primaryText
                                    )
                                    if (option.normalizedNumber.isNotEmpty() && option.normalizedNumber != option.displayNumber) {
                                        Text(
                                            text = option.normalizedNumber,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.mutedText
                                        )
                                    }
                                }
                                StatusTag(
                                    text = option.typeLabel,
                                    tone = if (option.isPrimary) StatusTone.Accent else StatusTone.Neutral
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { multiNumberTarget = null }) {
                    Text("Back")
                }
            }
        )
    }
}

@Composable
private fun DeviceContactRow(
    contact: DeviceContactItem,
    enabled: Boolean,
    loadThumbnail: suspend (String?) -> ImageBitmap?,
    onClick: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val primary = contact.primaryPhone
    LedgerCard(
        flat = true,
        padding = 12.dp,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ContactInitialsAvatar(
                name = contact.displayName,
                thumbnailUri = contact.thumbnailUri,
                loadThumbnail = loadThumbnail
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (primary != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Phone,
                            contentDescription = "Phone number",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = primary.displayNumber,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = "No phone number",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mutedText
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (primary != null) {
                    StatusTag(text = primary.typeLabel, tone = StatusTone.Neutral)
                }
                if (contact.phoneNumbers.size > 1) {
                    StatusTag(text = "${contact.phoneNumbers.size} numbers", tone = StatusTone.Accent)
                }
            }
        }
    }
}

@Composable
fun SavedCustomerPickerDialog(
    customers: List<CustomerEntity>,
    onSelectCustomer: (CustomerEntity) -> Unit,
    onImportFromPhone: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(customers, query) {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) customers
        else customers.filter {
            it.name.lowercase().contains(clean) ||
                it.displayPhone.lowercase().contains(clean) ||
                it.normalizedPhone.contains(clean)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Saved parties",
                style = MaterialTheme.typography.titleLarge,
                color = palette.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NeuTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "",
                    placeholder = "Search saved parties",
                    leadingIcon = Icons.Outlined.Search
                )
                if (filtered.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Outlined.PersonOutline,
                        title = "No saved parties",
                        subtitle = "Import from phone contacts or add a party in the Parties tab."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        items(filtered, key = { it.id }) { cus ->
                            LedgerCard(
                                flat = true,
                                padding = 12.dp,
                                onClick = { onSelectCustomer(cus) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cus.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = palette.primaryText
                                        )
                                        Text(
                                            text = cus.displayPhone.ifBlank { "No phone on file" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.secondaryText
                                        )
                                    }
                                    StatusTag(text = cus.phoneType, tone = StatusTone.Neutral)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            NeuButton(
                onClick = {
                    onDismiss()
                    onImportFromPhone()
                },
                primary = true
            ) {
                Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Phone contacts", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
