package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.KeycapBadge
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuTextField
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.components.appleCard
import com.example.ui.components.appleInsetSurface
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.AuthUiState

private data class QuickRoleAccount(
    val username: String,
    val roleLabel: String,
    val branchScope: String
)

private val quickAccounts = listOf(
    QuickRoleAccount("jashim", "Owner", "Jashim Uddin · Full register access"),
    QuickRoleAccount("viewer", "Viewer", "Read-only · View parties and totals only")
)

@Composable
fun LoginScreen(
    uiState: AuthUiState,
    hasAnyUsers: Boolean = true,
    onLogin: (String, String) -> Unit,
    onSetupOwner: (username: String, fullName: String, phone: String, password: String) -> Unit = { _, _, _, _ -> }
) {
    val palette = LocalNeuPalette.current
    var username by remember { mutableStateOf("jashim") }
    var password by remember { mutableStateOf("") }
    var setupUsername by remember { mutableStateOf("") }
    var setupFullName by remember { mutableStateOf("") }
    var setupPhone by remember { mutableStateOf("") }
    var setupPassword by remember { mutableStateOf("") }
    var openDoc by remember { mutableStateOf<LegalDocumentType?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.mainBackground)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .appleCard(
                            cornerRadius = 12.dp,
                            surfaceColor = palette.primarySurface
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccountBalance,
                        contentDescription = "J.H. Medicine",
                        tint = palette.accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column {
                    Text(
                        text = "J.H. Medicine",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Horinadighi Branch · Digital Due Register",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
            }

            if (hasAnyUsers) {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sign in to register",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.primaryText
                        )
                        StatusTag(text = "Offline-ready", tone = StatusTone.Accent)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Solaiman Building, Harinadighi",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    NeuTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = "Username",
                        placeholder = "jashim",
                        leadingIcon = Icons.Outlined.PersonOutline,
                        modifier = Modifier.testTag("login_username_input")
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    NeuTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "Passcode",
                        placeholder = "Enter passcode",
                        leadingIcon = Icons.Outlined.Lock,
                        trailingContent = { KeycapBadge(label = "Enter") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.testTag("login_password_input")
                    )

                    if (uiState.errorMessage != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.danger.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                                .border(1.dp, palette.danger.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = uiState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.danger
                            )
                        }
                    } else if (uiState.actionMessage != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.accentSoft, RoundedCornerShape(8.dp))
                                .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = uiState.actionMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    NeuButton(
                        onClick = { onLogin(username, password) },
                        enabled = !uiState.isLoading,
                        primary = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("login_submit_button")
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Text("Sign in", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Authorized accounts",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.primaryText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Select Owner for full register control or Viewer for read-only access, then enter your passcode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickAccounts.forEach { acc ->
                            val selected = username.equals(acc.username, ignoreCase = true)
                            val rowMod = if (selected) {
                                Modifier
                                    .fillMaxWidth()
                                    .appleCard(
                                        cornerRadius = 12.dp,
                                        surfaceColor = palette.accentSoft,
                                        borderColor = palette.accent.copy(alpha = 0.45f)
                                    )
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .appleInsetSurface(
                                        cornerRadius = 12.dp,
                                        surfaceColor = palette.secondarySurface
                                    )
                            }

                            Row(
                                modifier = rowMod
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        username = acc.username
                                        password = ""
                                    }
                                    .padding(12.dp)
                                    .testTag("quick_role_${acc.username}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${acc.roleLabel} (${acc.username})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) palette.accent else palette.primaryText
                                    )
                                    Text(
                                        text = acc.branchScope,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.secondaryText
                                    )
                                }
                                KeycapBadge(label = if (selected) "Selected" else "Choose")
                            }
                        }
                    }
                }
            } else {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Create owner account",
                        style = MaterialTheme.typography.headlineSmall,
                        color = palette.primaryText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "No user accounts exist on this device. Set up the Owner profile for Horinadighi Branch.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    NeuTextField(
                        value = setupFullName,
                        onValueChange = { setupFullName = it },
                        label = "Owner full name",
                        placeholder = "Jashim Uddin",
                        leadingIcon = Icons.Outlined.PersonOutline
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    NeuTextField(
                        value = setupUsername,
                        onValueChange = { setupUsername = it },
                        label = "Username",
                        placeholder = "Minimum 3 characters",
                        leadingIcon = Icons.Outlined.PersonOutline
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    NeuTextField(
                        value = setupPhone,
                        onValueChange = { setupPhone = it },
                        label = "Phone number",
                        placeholder = "01812901786",
                        leadingIcon = Icons.Outlined.Phone
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    NeuTextField(
                        value = setupPassword,
                        onValueChange = { setupPassword = it },
                        label = "Passcode",
                        placeholder = "Minimum 6 characters",
                        leadingIcon = Icons.Outlined.Lock,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (uiState.errorMessage != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = uiState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.danger
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    NeuButton(
                        onClick = { onSetupOwner(setupUsername, setupFullName, setupPhone, setupPassword) },
                        enabled = !uiState.isLoading,
                        primary = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Create Owner account", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { openDoc = LegalDocumentType.PRIVACY_POLICY }) {
                    Text("Privacy policy")
                }
                TextButton(onClick = { openDoc = LegalDocumentType.TERMS_OF_SERVICE }) {
                    Text("Terms")
                }
                TextButton(onClick = { openDoc = LegalDocumentType.STORE_DISCLOSURES }) {
                    Text("Data disclosures")
                }
            }

            CopyrightFooter()
        }
    }

    openDoc?.let { doc ->
        LegalDocumentDialog(doc = doc, onDismiss = { openDoc = null })
    }
}
