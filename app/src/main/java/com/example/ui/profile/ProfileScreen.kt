package com.example.ui.profile

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.MemberRole
import com.example.ui.components.AermAvatar
import com.example.ui.components.AermStatusPill
import com.example.ui.components.OnLeaveBadge
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.WorkspaceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    viewModel: WorkspaceViewModel,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val myMembership by viewModel.myMembership.collectAsStateWithLifecycle()
    val userAccount by viewModel.userAccount.collectAsStateWithLifecycle()
    val privatePii by viewModel.myPrivatePii.collectAsStateWithLifecycle()
    val effectiveRole by viewModel.effectiveRole.collectAsStateWithLifecycle()
    val isGlobalOwner by viewModel.isGlobalOwner.collectAsStateWithLifecycle()
    val isTechMember by viewModel.isTechMember.collectAsStateWithLifecycle()
    val isUpdatingProfile by viewModel.isUpdatingProfile.collectAsStateWithLifecycle()
    val onLeaveTodayUids by viewModel.onLeaveTodayUids.collectAsStateWithLifecycle()
    val canEditOwnDesignation = isGlobalOwner ||
        effectiveRole == MemberRole.OWNER ||
        effectiveRole == MemberRole.ADMIN

    val context = LocalContext.current
    val aermColors = LocalAermColors.current

    LaunchedEffect(Unit) {
        viewModel.refreshProfileData()
    }

    val initialName = (myMembership?.displayName ?: userAccount?.displayName ?: "").trim()
    val initialPhone = privatePii?.phoneNumber.orEmpty()
    val initialAadhaar = privatePii?.aadhaarNumber.orEmpty()
    val initialDob = privatePii?.dateOfBirth.orEmpty().trim()
    val savedPhotoBase64 = myMembership?.photoBase64?.takeIf { it.isNotBlank() }
        ?: userAccount?.photoBase64?.takeIf { it.isNotBlank() }
    val initialDesignation = (myMembership?.designation ?: privatePii?.designation ?: if (effectiveRole == MemberRole.OWNER) "Organization Owner" else "").trim()
    val lockedDesignation = initialDesignation.ifBlank { "—" }

    var fullName by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var phoneNumber by rememberSaveable(initialPhone) { mutableStateOf(initialPhone) }
    var aadhaarNumber by rememberSaveable(initialAadhaar) { mutableStateOf(initialAadhaar) }
    var dateOfBirth by rememberSaveable(initialDob) { mutableStateOf(initialDob) }
    var showDobPicker by remember { mutableStateOf(false) }
    var designationInput by rememberSaveable(initialDesignation) { mutableStateOf(initialDesignation) }
    var pendingAvatarUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingPreviewBase64 by remember { mutableStateOf<String?>(null) }
    var clearAvatarFlag by rememberSaveable { mutableStateOf(false) }

    var newPasswordInput by rememberSaveable { mutableStateOf("") }
    var confirmPasswordInput by rememberSaveable { mutableStateOf("") }
    var showPasswords by rememberSaveable { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingAvatarUri = uri
            clearAvatarFlag = false
        }
    }

    LaunchedEffect(pendingAvatarUri) {
        val uri = pendingAvatarUri
        if (uri == null) {
            pendingPreviewBase64 = null
            return@LaunchedEffect
        }
        pendingPreviewBase64 = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bmp = BitmapFactory.decodeStream(input) ?: return@use null
                    val out = ByteArrayOutputStream()
                    val ratio = 200f / maxOf(bmp.width, bmp.height).coerceAtLeast(1)
                    val target = if (ratio < 1f) {
                        android.graphics.Bitmap.createScaledBitmap(
                            bmp,
                            (bmp.width * ratio).toInt().coerceAtLeast(1),
                            (bmp.height * ratio).toInt().coerceAtLeast(1),
                            true
                        )
                    } else bmp
                    target.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
                    if (target !== bmp) target.recycle()
                    bmp.recycle()
                    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                }
            }.getOrNull()
        }
    }

    val displayedPhotoBase64 = when {
        clearAvatarFlag -> null
        pendingPreviewBase64 != null -> pendingPreviewBase64
        else -> savedPhotoBase64
    }
    val hasChanges = fullName.trim() != initialName ||
        phoneNumber.filter(Char::isDigit) != initialPhone.filter(Char::isDigit) ||
        aadhaarNumber.filter(Char::isDigit) != initialAadhaar.filter(Char::isDigit) ||
        dateOfBirth.trim() != initialDob ||
        (canEditOwnDesignation && designationInput.trim() != initialDesignation && designationInput.trim().isNotBlank()) ||
        pendingAvatarUri != null ||
        (clearAvatarFlag && savedPhotoBase64 != null)

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .widthIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Identity Hero + Photo Picker Card
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, aermColors.hairline)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AermAvatar(
                        name = fullName.ifBlank { initialName.ifBlank { "Member" } },
                        photoBase64 = displayedPhotoBase64,
                        size = 88.dp,
                        contentDescription = "Your profile picture"
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = fullName.ifBlank { "AERM Member" },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (viewModel.userId in onLeaveTodayUids) {
                            OnLeaveBadge(modifier = Modifier.testTag("profile_on_leave_badge"))
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AermStatusPill(
                            text = effectiveRole.label + if (isTechMember) " • Tech" else "",
                            containerColor = aermColors.workspaceContainer,
                            contentColor = aermColors.workspaceAccent
                        )
                        myMembership?.memberIdDisplay?.takeIf { it.isNotBlank() }?.let { mid ->
                            AermStatusPill(
                                text = "ID: $mid",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("profile_pick_photo_button")
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (displayedPhotoBase64 != null) "Change Photo" else "Add Photo")
                        }
                        if (displayedPhotoBase64 != null) {
                            TextButton(
                                onClick = {
                                    pendingAvatarUri = null
                                    pendingPreviewBase64 = null
                                    clearAvatarFlag = true
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("profile_remove_photo_button")
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Remove", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    HorizontalDivider(color = aermColors.hairline)

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val emailStr = (myMembership?.email ?: userAccount?.email ?: "—").ifBlank { "—" }
                        val designationStr = (myMembership?.designation ?: if (effectiveRole == MemberRole.OWNER) "Organization Owner" else "—").ifBlank { "—" }
                        val teamsStr = myMembership?.primaryTeamDisplay().orEmpty().ifBlank { "Organization" }

                        ProfileInfoRow(label = "Email", value = emailStr)
                        ProfileInfoRow(
                            label = if (canEditOwnDesignation) "Designation" else "Designation (Locked)",
                            value = designationStr
                        )
                        ProfileInfoRow(label = "Team(s)", value = teamsStr)
                        ProfileInfoRow(label = "Date of Birth", value = initialDob.ifBlank { "Not added" })
                    }
                }
            }

            // Editable Profile Form Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, aermColors.hairline)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Edit Personal Details", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        if (canEditOwnDesignation) {
                            "Update your name, designation, contact phone, Aadhaar ID, and profile photo."
                        } else {
                            "Update your name, contact phone, Aadhaar ID, and profile photo. Your AERM ID, Role, and Designation remain admin-managed."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val nameError = fullName.isBlank()
                    val phoneDigits = phoneNumber.filter(Char::isDigit)
                    val phoneValid = phoneDigits.isEmpty() || phoneDigits.length in 6..10

                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Full Name") },
                        isError = nameError,
                        supportingText = if (nameError) {
                            { Text("Full name cannot be empty.") }
                        } else null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_name_input")
                    )

                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { input ->
                            phoneNumber = input.filter(Char::isDigit).take(10)
                        },
                        label = { Text("Phone Number (6–10 digits)") },
                        placeholder = { Text("Optional 10-digit mobile") },
                        isError = !phoneValid,
                        supportingText = if (!phoneValid) {
                            { Text("Enter 6–10 digits or leave empty.") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_phone_input")
                    )

                    OutlinedTextField(
                        value = aadhaarNumber,
                        onValueChange = { input ->
                            aadhaarNumber = input.filter(Char::isDigit).take(12)
                        },
                        label = { Text("Aadhaar Number (Max 12 digits, Private)") },
                        placeholder = { Text("Optional 12-digit ID") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_aadhaar_input")
                    )

                    OutlinedTextField(
                        value = dateOfBirth,
                        onValueChange = { input ->
                            dateOfBirth = input.filter { it.isDigit() || it == '-' || it == '/' }.take(20)
                        },
                        label = { Text("Date of Birth (DD/MM/YYYY)") },
                        placeholder = { Text("e.g., 24/05/2001") },
                        leadingIcon = {
                            Icon(Icons.Outlined.Cake, contentDescription = null)
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showDobPicker = true },
                                modifier = Modifier.testTag("profile_dob_picker_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CalendarMonth,
                                    contentDescription = "Pick date of birth"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_dob_input")
                    )

                    if (canEditOwnDesignation) {
                        OutlinedTextField(
                            value = designationInput,
                            onValueChange = { designationInput = it },
                            label = { Text("Designation") },
                            placeholder = { Text("e.g., Founder & Owner") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("profile_designation_input")
                        )
                    } else {
                        OutlinedTextField(
                            value = lockedDesignation,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            label = { Text("Designation (Locked by Admin)") },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = "Designation is locked by Admin"
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("profile_locked_designation_field")
                        )
                    }

                    Button(
                        onClick = {
                            viewModel.updateMyProfile(
                                fullName = fullName,
                                phoneNumber = phoneNumber,
                                aadhaarNumber = aadhaarNumber,
                                dateOfBirth = dateOfBirth,
                                pendingAvatarUri = pendingAvatarUri,
                                clearAvatar = clearAvatarFlag,
                                designation = if (canEditOwnDesignation) designationInput else null,
                                onDone = {
                                    pendingAvatarUri = null
                                    clearAvatarFlag = false
                                }
                            )
                        },
                        enabled = !isUpdatingProfile && hasChanges,
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("profile_save_button")
                    ) {
                        if (isUpdatingProfile) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Saving Profile…")
                        } else {
                            Icon(Icons.Outlined.Save, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Save Profile Changes")
                        }
                    }
                }
            }

            if (showDobPicker) {
                val dobPickerState = rememberDatePickerState()
                DatePickerDialog(
                    onDismissRequest = { showDobPicker = false },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                dobPickerState.selectedDateMillis?.let { millis ->
                                    dateOfBirth = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(millis))
                                }
                                showDobPicker = false
                            }
                        ) { Text("Select") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDobPicker = false }) { Text("Cancel") }
                    }
                ) {
                    DatePicker(state = dobPickerState)
                }
            }

            // Security & Change Password Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, aermColors.hairline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.LockReset, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Security & Password", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        "Update your login password anytime. If you forget it on sign-in, unlock directly using your Email & AERM ID.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newPasswordInput,
                        onValueChange = { newPasswordInput = it },
                        label = { Text("New Password (min 6 chars)") },
                        visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPasswords = !showPasswords }) {
                                Icon(
                                    imageVector = if (showPasswords) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showPasswords) "Hide password" else "Show password"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_new_password_input")
                    )
                    OutlinedTextField(
                        value = confirmPasswordInput,
                        onValueChange = { confirmPasswordInput = it },
                        label = { Text("Confirm New Password") },
                        visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_confirm_password_input")
                    )
                    Button(
                        onClick = {
                            viewModel.updatePasswordDirectly(newPasswordInput, confirmPasswordInput) {
                                newPasswordInput = ""
                                confirmPasswordInput = ""
                            }
                        },
                        enabled = newPasswordInput.trim().length >= 6 && confirmPasswordInput == newPasswordInput,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_confirm_password_button")
                    ) {
                        Text("Update Password")
                    }
                }
            }

            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }
            Spacer(Modifier.height(72.dp))
        }
    }
}

@Composable
private fun ProfileInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            color = LocalAermColors.current.subtleSurface,
            shape = MaterialTheme.shapes.small
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
