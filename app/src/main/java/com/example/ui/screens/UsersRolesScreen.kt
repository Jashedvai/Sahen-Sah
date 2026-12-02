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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.entity.BranchEntity
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.RbacGuard
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.FilterSquareChip
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuTextField
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.AuthUiState

@Composable
fun UsersRolesScreen(
    session: AuthenticatedSession,
    users: List<UserEntity>,
    roles: List<RoleEntity>,
    branches: List<BranchEntity>,
    uiState: AuthUiState,
    onCreateUser: (String, String, String, String, String, Set<String>) -> Unit,
    onUpdateUserAccess: (String, String, Set<String>, Boolean) -> Unit,
    onSaveCustomRole: (String?, String, String, Set<AppPermission>) -> Unit,
    onClearMessages: () -> Unit
) {
    val palette = LocalNeuPalette.current
    var showCreateUser by remember { mutableStateOf(false) }
    var editUserTarget by remember { mutableStateOf<UserEntity?>(null) }
    var showRoleEditor by remember { mutableStateOf(false) }
    var editRoleTarget by remember { mutableStateOf<RoleEntity?>(null) }

    val canManageUsers = session.hasPermission(AppPermission.MANAGE_USERS)
    val isOwner = session.role.id == RbacGuard.ROLE_OWNER_ID

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("users_roles_screen"),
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
                        text = "Users and role-based access",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Single-branch access permissions enforced locally",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
                if (canManageUsers) {
                    NeuButton(
                        onClick = { showCreateUser = true },
                        primary = true,
                        modifier = Modifier.testTag("create_user_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add user", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("User", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        if (uiState.actionMessage != null || uiState.errorMessage != null) {
            item {
                val msg = uiState.errorMessage ?: uiState.actionMessage!!
                val isErr = uiState.errorMessage != null
                LedgerCard(padding = 12.dp, highlightBorder = !isErr) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErr) palette.danger else palette.accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearMessages) { Text("Dismiss") }
                    }
                }
            }
        }

        // Roles section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Roles and permissions (${roles.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText
                )
                if (isOwner) {
                    NeuButton(
                        onClick = {
                            editRoleTarget = null
                            showRoleEditor = true
                        },
                        primary = false,
                        modifier = Modifier.testTag("create_custom_role_button")
                    ) {
                        Icon(Icons.Outlined.AdminPanelSettings, contentDescription = "Custom role", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Custom role", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        items(roles, key = { it.id }) { role ->
            val permCount = RbacGuard.parsePermissions(role.permissionsCsv).size
            LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(role.name, style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                            StatusTag(
                                text = if (role.isSystemRole) "System role" else "Custom role",
                                tone = if (role.isSystemRole) StatusTone.Neutral else StatusTone.Accent
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(role.description, style = MaterialTheme.typography.bodySmall, color = palette.secondaryText)
                        Text("$permCount active permissions", style = MaterialTheme.typography.bodySmall, color = palette.accent)
                    }
                    if (isOwner && role.id != RbacGuard.ROLE_OWNER_ID) {
                        IconButton(onClick = {
                            editRoleTarget = role
                            showRoleEditor = true
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit role permissions", tint = palette.accent)
                        }
                    }
                }
            }
        }

        // Users section
        item {
            Text(
                "User accounts (${users.size})",
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        }

        items(users, key = { it.id }) { user ->
            val roleName = roles.firstOrNull { it.id == user.roleId }?.name ?: user.roleId
            LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${user.fullName} (@${user.username})", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                            StatusTag(text = roleName, tone = StatusTone.Accent)
                            if (!user.isActive) {
                                StatusTag(text = "Inactive", tone = StatusTone.Error)
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Horinadighi Branch  |  Phone: ${user.phone.ifBlank { "Not set" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    if (canManageUsers) {
                        IconButton(onClick = { editUserTarget = user }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit user access", tint = palette.accent)
                        }
                    }
                }
            }
        }

        item { CopyrightFooter() }
    }

    if (showCreateUser && roles.isNotEmpty() && branches.isNotEmpty()) {
        CreateUserDialog(
            roles = roles.filter { isOwner || it.id != RbacGuard.ROLE_OWNER_ID },
            branches = branches,
            onDismiss = { showCreateUser = false },
            onCreate = { u, full, phone, pass, rId, brSet ->
                onCreateUser(u, full, phone, pass, rId, brSet)
                showCreateUser = false
            }
        )
    }

    if (editUserTarget != null && roles.isNotEmpty() && branches.isNotEmpty()) {
        EditUserAccessDialog(
            user = editUserTarget!!,
            roles = roles.filter { isOwner || it.id != RbacGuard.ROLE_OWNER_ID },
            branches = branches,
            onDismiss = { editUserTarget = null },
            onSave = { rId, brSet, active ->
                onUpdateUserAccess(editUserTarget!!.id, rId, brSet, active)
                editUserTarget = null
            }
        )
    }

    if (showRoleEditor) {
        CustomRoleEditorDialog(
            existing = editRoleTarget,
            onDismiss = { showRoleEditor = false },
            onSave = { name, desc, perms ->
                onSaveCustomRole(editRoleTarget?.id, name, desc, perms)
                showRoleEditor = false
            }
        )
    }
}

@Composable
private fun CreateUserDialog(
    roles: List<RoleEntity>,
    branches: List<BranchEntity>,
    onDismiss: () -> Unit,
    onCreate: (String, String, String, String, String, Set<String>) -> Unit
) {
    val palette = LocalNeuPalette.current
    var username by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var passcode by remember { mutableStateOf("") }
    var roleId by remember { mutableStateOf(roles.first().id) }
    var selectedBranches by remember { mutableStateOf(setOf(branches.first().id)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Create user account", style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NeuTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = "Username",
                    placeholder = "staff_01"
                )
                NeuTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = "Full name"
                )
                NeuTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = "Phone"
                )
                NeuTextField(
                    value = passcode,
                    onValueChange = { passcode = it },
                    label = "Passcode (min 6 chars)",
                    visualTransformation = PasswordVisualTransformation()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(roles, key = { it.id }) { role ->
                        FilterSquareChip(label = role.name, selected = roleId == role.id, onClick = { roleId = role.id })
                    }
                }
                branches.forEach { br ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = br.id in selectedBranches,
                            onCheckedChange = { checked ->
                                selectedBranches = if (checked) selectedBranches + br.id else selectedBranches - br.id
                            }
                        )
                        Text(br.name, style = MaterialTheme.typography.bodySmall, color = palette.primaryText)
                    }
                }
            }
        },
        confirmButton = {
            NeuButton(
                onClick = { onCreate(username, fullName, phone, passcode, roleId, selectedBranches) },
                enabled = username.trim().length >= 3 && fullName.trim().isNotEmpty() && passcode.length >= 6 && selectedBranches.isNotEmpty(),
                primary = true
            ) {
                Text("Create user", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditUserAccessDialog(
    user: UserEntity,
    roles: List<RoleEntity>,
    branches: List<BranchEntity>,
    onDismiss: () -> Unit,
    onSave: (String, Set<String>, Boolean) -> Unit
) {
    val palette = LocalNeuPalette.current
    var roleId by remember { mutableStateOf(user.roleId) }
    var selectedBranches by remember { mutableStateOf(RbacGuard.parseBranchIds(user.assignedBranchIdsCsv)) }
    var isActive by remember { mutableStateOf(user.isActive) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Update access: ${user.fullName}", style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(roles, key = { it.id }) { role ->
                        FilterSquareChip(label = role.name, selected = roleId == role.id, onClick = { roleId = role.id })
                    }
                }
                branches.forEach { br ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = br.id in selectedBranches,
                            onCheckedChange = { checked ->
                                selectedBranches = if (checked) selectedBranches + br.id else selectedBranches - br.id
                            }
                        )
                        Text(br.name, style = MaterialTheme.typography.bodySmall, color = palette.primaryText)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isActive, onCheckedChange = { isActive = it })
                    Text("Account active", style = MaterialTheme.typography.bodySmall, color = palette.primaryText)
                }
            }
        },
        confirmButton = {
            NeuButton(
                onClick = { onSave(roleId, selectedBranches, isActive) },
                enabled = selectedBranches.isNotEmpty(),
                primary = true
            ) {
                Text("Apply access", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun CustomRoleEditorDialog(
    existing: RoleEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Set<AppPermission>) -> Unit
) {
    val palette = LocalNeuPalette.current
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var selectedPerms by remember {
        mutableStateOf(
            existing?.let { RbacGuard.parsePermissions(it.permissionsCsv) }
                ?: setOf(AppPermission.VIEW_DASHBOARD, AppPermission.VIEW_CUSTOMERS, AppPermission.VIEW_ACCOUNTING)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text(if (existing == null) "Create custom role" else "Edit ${existing.name}", style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
        text = {
            LazyColumn(
                modifier = Modifier.height(320.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item {
                    NeuTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "Role name",
                        placeholder = "Counter assistant"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    NeuTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = "Description"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                items(AppPermission.entries) { perm ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = perm in selectedPerms,
                            onCheckedChange = { checked ->
                                selectedPerms = if (checked) selectedPerms + perm else selectedPerms - perm
                            }
                        )
                        Text(perm.label, style = MaterialTheme.typography.bodySmall, color = palette.primaryText)
                    }
                }
            }
        },
        confirmButton = {
            NeuButton(
                onClick = { onSave(name, description, selectedPerms) },
                enabled = name.trim().isNotEmpty() && selectedPerms.isNotEmpty(),
                primary = true
            ) {
                Text("Save role", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
