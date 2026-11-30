package com.example.ui.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.model.MemberRole
import com.example.data.model.MemberSlot
import com.example.ui.theme.LocalAermColors

@Composable
fun GoogleSignInLandingScreen(
    isSigningIn: Boolean,
    errorMessage: String?,
    onSignInClick: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, LocalAermColors.current.hairline)
                ) {
                    Column {
                        Image(
                            painter = painterResource(id = R.drawable.img_aerm_banner),
                            contentDescription = "AERM workspace banner illustration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(172.dp)
                        )
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_ams_logo),
                                contentDescription = "AMS logo",
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(CircleShape)
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${stringResource(id = R.string.app_name)} v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(id = R.string.app_powered_by),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center
                                )
                            }

                            Text(
                                text = "Sign in once with your AERM organization Google account to access workspaces, tasks, feed, and meetings.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            if (!errorMessage.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = "Sign-in error",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = errorMessage,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = onSignInClick,
                                enabled = !isSigningIn,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("google_sign_in_button")
                            ) {
                                if (isSigningIn) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text("Connecting Google Account…")
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Login,
                                        contentDescription = null
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text("Continue with Google")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AuthGateScreen(
    viewModel: AuthGateViewModel,
    onSignOutGoogle: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val aermColors = LocalAermColors.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (state.isLoading) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Checking AERM session…", style = MaterialTheme.typography.bodyMedium)
                }
                return@Box
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Brand Header
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_ams_logo),
                        contentDescription = "AMS logo",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                    )
                    Text(
                        text = "${stringResource(id = R.string.app_name)} v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(id = R.string.app_powered_by),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Compact Google Account Pill
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, aermColors.hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = "Signed in email",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = state.userDisplayName.ifBlank { "Google Account" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = state.userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(
                            onClick = onSignOutGoogle,
                            modifier = Modifier.testTag("switch_google_account_button")
                        ) {
                            Text("Switch Account")
                        }
                    }
                }

                state.statusMessage?.let { msg ->
                    Surface(
                        color = aermColors.workspaceContainer,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, aermColors.workspaceAccent.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Status",
                                tint = aermColors.workspaceAccent
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = "Error",
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                if (!state.isSubmitting) {
                                    TextButton(
                                        onClick = { viewModel.refreshContext() },
                                        modifier = Modifier.testTag("retry_connection_button")
                                    ) {
                                        Text("Retry Connection")
                                    }
                                }
                                if (state.emailMismatchNeedsAccountSwitch) {
                                    TextButton(onClick = onSignOutGoogle) {
                                        Text("Switch Google Account")
                                    }
                                }
                            }
                        }
                    }
                }

                AnimatedContent(targetState = state.step, label = "auth_step") { step ->
                    when (step) {
                        AuthStep.OWNER_FIRST_RUN_SETUP -> OwnerBootstrapCard(
                            isReclaim = state.systemConfig != null,
                            isSubmitting = state.isSubmitting,
                            onBootstrap = viewModel::bootstrapOrganizationAsOwner
                        )
                        AuthStep.EMAIL_PASSWORD_LOGIN -> EmailPasswordLoginCard(
                            defaultEmail = state.userEmail,
                            isSubmitting = state.isSubmitting,
                            onLogin = viewModel::loginWithEmailAndPassword,
                            onLoginWithId = viewModel::openLoginWithId,
                            onNewUserActivate = viewModel::openNewUserActivation
                        )
                        AuthStep.ID_LOGIN -> IdAuthCard(
                            title = "Login with ID",
                            subtitle = "Enter your Email and AERM ID to sign in directly without a password.",
                            buttonLabel = "Login",
                            defaultEmail = state.userEmail,
                            defaultMemberId = state.availableMemberships.firstOrNull()?.memberIdDisplay.orEmpty(),
                            pendingSlots = emptyList(),
                            isSubmitting = state.isSubmitting,
                            secondaryActionLabel = if (state.hasExistingPassword && state.hasWorkspaceAccess) "Back to Password Login" else null,
                            onSecondaryAction = viewModel::backToEmailPasswordLogin,
                            onSelectPendingSlot = {},
                            onRefreshStatus = null,
                            onSubmit = { email, id -> viewModel.submitEmailAndId(email, id, isLoginWithIdFlow = true) }
                        )
                        AuthStep.NEW_USER_ID_VERIFY -> IdAuthCard(
                            title = "Activate AERM Account",
                            subtitle = "Enter the Email and AERM ID set by your Admin. Any invite assigned to your email also appears automatically below.",
                            buttonLabel = "Continue",
                            defaultEmail = state.userEmail,
                            defaultMemberId = state.pendingEmailSlots.firstOrNull()?.memberIdDisplay.orEmpty(),
                            pendingSlots = state.pendingEmailSlots,
                            isSubmitting = state.isSubmitting,
                            secondaryActionLabel = if (state.hasExistingPassword && state.hasWorkspaceAccess) "Sign in with Email & Password" else null,
                            onSecondaryAction = viewModel::backToEmailPasswordLogin,
                            onSelectPendingSlot = viewModel::selectPendingSlot,
                            onRefreshStatus = { viewModel.refreshContext() },
                            onSubmit = { email, id -> viewModel.submitEmailAndId(email, id, isLoginWithIdFlow = false) }
                        )
                        AuthStep.NEW_USER_PROFILE -> NewUserProfileCard(
                            workspaceName = state.selectedWorkspace.displayName,
                            memberIdDisplay = state.resolvedSlot?.memberIdDisplay.orEmpty(),
                            teamName = state.resolvedSlot?.teamName.orEmpty(),
                            defaultDesignation = state.resolvedSlot?.designation.orEmpty(),
                            defaultFullName = state.userDisplayName,
                            email = state.userEmail,
                            hasExistingPassword = state.hasExistingPassword,
                            isSubmitting = state.isSubmitting,
                            onSubmit = viewModel::submitNewMemberProfile,
                            onBack = viewModel::backToIdVerify
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerBootstrapCard(
    isReclaim: Boolean,
    isSubmitting: Boolean,
    onBootstrap: (String, String, String) -> Unit
) {
    var ownerId by rememberSaveable { mutableStateOf("AERM-OWN01") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var showPass by rememberSaveable { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalAermColors.current.hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    if (isReclaim) "Reclaim Organization Owner" else "Organization Owner Setup",
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Text(
                if (isReclaim) {
                    "Verify your Owner AERM ID and set your password to restore full Organization Owner control on this account."
                } else {
                    "Initialize your AERM workspace and set your Organization Owner login password."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = ownerId,
                onValueChange = { ownerId = it },
                label = { Text("Owner AERM ID") },
                placeholder = { Text("e.g., AERM-OWN01") },
                leadingIcon = { Icon(Icons.Outlined.Badge, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_id_input")
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Set Password (min 6 chars)") },
                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showPass = !showPass }) {
                        Icon(
                            if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Toggle password visibility"
                        )
                    }
                },
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_passcode_input")
            )
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                label = { Text("Confirm Password") },
                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_confirm_passcode_input")
            )
            Button(
                onClick = { onBootstrap(ownerId, password, confirmPassword) },
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("owner_bootstrap_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("Initialize & Enter Workspace")
                }
            }
        }
    }
}

@Composable
private fun EmailPasswordLoginCard(
    defaultEmail: String,
    isSubmitting: Boolean,
    onLogin: (String, String) -> Unit,
    onLoginWithId: () -> Unit,
    onNewUserActivate: () -> Unit
) {
    var email by rememberSaveable(defaultEmail) { mutableStateOf(defaultEmail) }
    var password by rememberSaveable { mutableStateOf("") }
    var showPass by rememberSaveable { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalAermColors.current.hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Login",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_email_input")
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showPass = !showPass }) {
                        Icon(
                            if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Toggle password visibility"
                        )
                    }
                },
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_password_input")
            )

            Button(
                onClick = { onLogin(email, password) },
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("login_submit_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("Login")
                }
            }

            HorizontalDivider(color = LocalAermColors.current.hairline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onLoginWithId,
                    modifier = Modifier.testTag("login_with_id_button")
                ) {
                    Text("Login with ID")
                }
                TextButton(
                    onClick = onNewUserActivate,
                    modifier = Modifier.testTag("new_user_activate_button")
                ) {
                    Text("Activate New ID")
                }
            }
        }
    }
}

@Composable
private fun IdAuthCard(
    title: String,
    subtitle: String,
    buttonLabel: String,
    defaultEmail: String,
    defaultMemberId: String,
    pendingSlots: List<MemberSlot>,
    isSubmitting: Boolean,
    secondaryActionLabel: String?,
    onSecondaryAction: () -> Unit,
    onSelectPendingSlot: (MemberSlot) -> Unit,
    onRefreshStatus: (() -> Unit)?,
    onSubmit: (String, String) -> Unit
) {
    var email by rememberSaveable(defaultEmail) { mutableStateOf(defaultEmail) }
    var memberId by rememberSaveable(defaultMemberId) { mutableStateOf(defaultMemberId) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalAermColors.current.hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (pendingSlots.isNotEmpty()) {
                pendingSlots.forEach { slot ->
                    Surface(
                        color = LocalAermColors.current.workspaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Invite Ready: ${slot.memberIdDisplay}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${slot.designation} • ${slot.teamName} (${MemberRole.fromKey(slot.role).label})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Button(
                                onClick = { onSelectPendingSlot(slot) },
                                enabled = !isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("activate_discovered_slot_${slot.memberIdNormalized}")
                            ) {
                                Text("Activate ${slot.memberIdDisplay}")
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("id_auth_email_input")
            )
            OutlinedTextField(
                value = memberId,
                onValueChange = { memberId = it },
                label = { Text("AERM ID") },
                placeholder = { Text("e.g., AERM-INV01") },
                leadingIcon = { Icon(Icons.Outlined.Badge, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("id_auth_member_id_input")
            )
            Button(
                onClick = { onSubmit(email, memberId) },
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("id_auth_submit_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(buttonLabel)
                }
            }
            if (onRefreshStatus != null || !secondaryActionLabel.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onRefreshStatus != null) {
                        TextButton(
                            onClick = onRefreshStatus,
                            enabled = !isSubmitting,
                            modifier = Modifier.testTag("id_auth_refresh_button")
                        ) {
                            Text("Refresh Status")
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    if (!secondaryActionLabel.isNullOrBlank()) {
                        TextButton(
                            onClick = onSecondaryAction,
                            modifier = Modifier.testTag("id_auth_secondary_button")
                        ) {
                            Text(secondaryActionLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewUserProfileCard(
    workspaceName: String,
    memberIdDisplay: String,
    teamName: String,
    defaultDesignation: String,
    defaultFullName: String,
    email: String,
    hasExistingPassword: Boolean,
    isSubmitting: Boolean,
    onSubmit: (
        fullName: String,
        phoneNumber: String,
        aadhaarNumber: String,
        password: String,
        confirmPassword: String
    ) -> Unit,
    onBack: () -> Unit
) {
    var fullName by rememberSaveable(defaultFullName) { mutableStateOf(defaultFullName) }
    var phone by rememberSaveable { mutableStateOf("") }
    var aadhaar by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var showPass by rememberSaveable { mutableStateOf(false) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalAermColors.current.hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("reg_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Complete Your Profile", style = MaterialTheme.typography.titleLarge)
            }

            // Pre-filled Admin Assignment Card
            Surface(
                color = LocalAermColors.current.workspaceContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Hub, contentDescription = null, tint = LocalAermColors.current.workspaceAccent)
                    Column {
                        Text(
                            text = "$workspaceName • $memberIdDisplay",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$defaultDesignation • $teamName • $email",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text("Full Name") },
                leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("reg_full_name_input")
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { input ->
                    phone = input.filter { it.isDigit() }.take(10)
                },
                label = { Text("Phone Number (max 10 digits)") },
                supportingText = { Text("${phone.length}/10 digits") },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("reg_phone_input")
            )
            OutlinedTextField(
                value = aadhaar,
                onValueChange = { input ->
                    aadhaar = input.filter { it.isDigit() }.take(12)
                },
                label = { Text("Aadhaar Number (Optional, max 12 digits)") },
                supportingText = { Text("${aadhaar.length}/12 digits") },
                leadingIcon = { Icon(Icons.Outlined.Shield, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("reg_aadhaar_input")
            )
            OutlinedTextField(
                value = defaultDesignation,
                onValueChange = {},
                readOnly = true,
                enabled = false,
                label = { Text("Designation (Assigned by Admin)") },
                leadingIcon = { Icon(Icons.Outlined.WorkOutline, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("reg_designation_input")
            )

            if (!hasExistingPassword) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Set Password (min 6 chars)") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reg_password_input")
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("Confirm Password") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reg_confirm_password_input")
                )
            } else {
                Text(
                    text = "Your existing AERM password will continue to work for $workspaceName.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = { onSubmit(fullName, phone, aadhaar, password, confirmPassword) },
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("reg_submit_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("Create Account & Enter")
                }
            }
        }
    }
}
