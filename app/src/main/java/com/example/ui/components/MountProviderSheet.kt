package com.example.ui.components

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.ProviderAuthType
import com.example.model.RcloneProvider
import com.example.ui.AuthFlowState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MountProviderSheet(
    state: AuthFlowState,
    existingAccountCount: Int,
    onDismiss: () -> Unit,
    onFieldChange: (String, String) -> Unit,
    onTokenJsonChange: (String) -> Unit,
    onStartBrowserOAuth: ((String) -> Unit) -> Unit,
    onCancelBrowserOAuth: () -> Unit,
    onProceedToNaming: () -> Unit,
    onBackToAuth: () -> Unit,
    onVolumeNameChange: (String) -> Unit,
    onAccountLabelChange: (String) -> Unit,
    onConfirmMount: () -> Unit,
    onAddAnotherAccount: (RcloneProvider) -> Unit,
    onOpenNativePicker: () -> Unit
) {
    val provider = state.provider ?: return
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showTokenManual by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (state.step == 2 && state.mountedSuccessVolume == null) {
                        IconButton(onClick = onBackToAuth) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to authentication"
                            )
                        }
                    }
                    Surface(
                        color = provider.accentColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = iconForProvider(provider),
                                contentDescription = provider.displayName,
                                tint = provider.accentColor
                            )
                        }
                    }
                    Column {
                        Text(
                            text = provider.displayName,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = when {
                                state.mountedSuccessVolume != null -> "Mounted to System File Picker"
                                state.step == 1 -> "Step 1 of 2 • Authenticate"
                                else -> "Step 2 of 2 • Give a Unique Name"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            if (existingAccountCount > 0 && state.mountedSuccessVolume == null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "$existingAccountCount ${provider.displayName} account(s) already mounted. Authenticate another account and give it a unique volume name.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            if (state.mountedSuccessVolume != null) {
                val mounted = state.mountedSuccessVolume
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "\"${mounted.volumeName}\" is live!",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = "This volume now appears in Android's native file picker and system save dialogs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { onAddAnotherAccount(provider) },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("add_second_account_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Add 2nd Account")
                    }
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenNativePicker()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("browse_after_mount_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Open Picker")
                    }
                }
            } else if (state.step == 1) {
                // Step 1: Authenticate
                if (provider.authType == ProviderAuthType.OAUTH2) {
                    if (provider.oauthNote.isNotBlank()) {
                        Text(
                            text = provider.oauthNote,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = {
                            onStartBrowserOAuth { url ->
                                runCatching {
                                    CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
                                }.onFailure {
                                    runCatching {
                                        val fallback = android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            Uri.parse(url)
                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(fallback)
                                    }
                                }
                            }
                        },
                        enabled = !state.isAuthorizingBrowser,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("oauth_browser_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        if (state.isAuthorizingBrowser) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.size(10.dp))
                            Text("Waiting for browser OAuth…")
                        } else {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Sign in with ${provider.displayName}")
                        }
                    }

                    if (state.isAuthorizingBrowser) {
                        TextButton(
                            onClick = onCancelBrowserOAuth,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text("Cancel Browser Sign-In")
                        }
                    }

                    TextButton(
                        onClick = { showTokenManual = !showTokenManual },
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Text("Paste rclone token JSON or custom OAuth keys")
                        Spacer(Modifier.size(4.dp))
                        Icon(
                            imageVector = if (showTokenManual) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null
                        )
                    }

                    AnimatedVisibility(visible = showTokenManual || state.oauthTokenJson.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = state.oauthTokenJson,
                                onValueChange = onTokenJsonChange,
                                label = { Text("rclone OAuth Token JSON") },
                                placeholder = { Text("{\"access_token\":\"...\",\"token_type\":\"Bearer\"}") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("oauth_token_input"),
                                shape = RoundedCornerShape(16.dp)
                            )
                            provider.fields.forEach { field ->
                                ProviderFieldInput(
                                    field = field,
                                    value = state.fieldValues[field.key].orEmpty(),
                                    onValueChange = { onFieldChange(field.key, it) }
                                )
                            }
                        }
                    }
                } else {
                    // Credentials / Keys / Overlay / Path fields
                    if (provider.fields.isEmpty()) {
                        Text(
                            text = "${provider.displayName} is ready to mount directly into the native file picker.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        provider.fields.forEach { field ->
                            ProviderFieldInput(
                                field = field,
                                value = state.fieldValues[field.key].orEmpty(),
                                onValueChange = { onFieldChange(field.key, it) }
                            )
                        }
                    }
                }

                state.authError?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onProceedToNaming,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("continue_to_name_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Continue to Name Volume")
                }
            } else {
                // Step 2: Unique Volume Name
                Text(
                    text = "Give this authenticated volume a unique name. This name appears in Android's native file picker sidebar.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = state.volumeName,
                    onValueChange = onVolumeNameChange,
                    label = { Text("Unique Volume Name") },
                    placeholder = { Text("e.g., ${provider.displayName} (Work)") },
                    isError = !state.isNameUnique || state.volumeName.isBlank(),
                    supportingText = {
                        if (state.volumeName.isBlank()) {
                            Text("Volume name is required")
                        } else if (!state.isNameUnique) {
                            Text("Name already used by another mounted volume")
                        } else {
                            Text("Unique name available")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("volume_name_input"),
                    shape = RoundedCornerShape(16.dp)
                )

                OutlinedTextField(
                    value = state.accountLabel,
                    onValueChange = onAccountLabelChange,
                    label = { Text("Account Label (Optional)") },
                    placeholder = { Text("e.g., personal@gmail.com or Work Team") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                )

                state.authError?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = onConfirmMount,
                    enabled = !state.isMounting && state.isNameUnique && state.volumeName.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("confirm_mount_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    if (state.isMounting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.size(10.dp))
                        Text("Mounting to File Picker…")
                    } else {
                        Text("Mount to Native File Picker")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderFieldInput(
    field: com.example.model.ProviderConfigField,
    value: String,
    onValueChange: (String) -> Unit
) {
    var revealed by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(if (field.isRequired) "${field.label} *" else field.label) },
        placeholder = { if (field.hint.isNotBlank()) Text(field.hint) },
        singleLine = true,
        visualTransformation = if (field.isSecret && !revealed) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = if (field.isNumeric) {
            KeyboardOptions(keyboardType = KeyboardType.Number)
        } else {
            KeyboardOptions.Default
        },
        trailingIcon = if (field.isSecret) {
            {
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(
                        imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (revealed) "Hide secret" else "Show secret"
                    )
                }
            }
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("field_${field.key}"),
        shape = RoundedCornerShape(16.dp)
    )
}
