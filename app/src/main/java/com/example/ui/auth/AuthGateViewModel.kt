package com.example.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.core.CryptoUtils
import com.example.core.SessionPreferences
import com.example.data.model.MemberSlot
import com.example.data.model.SystemConfig
import com.example.data.model.UserAccount
import com.example.data.model.WorkspaceId
import com.example.data.model.WorkspaceMembership
import com.example.data.remote.GeminiEmailDrafter
import com.example.data.remote.SmtpDeliveryResult
import com.example.data.remote.SmtpMailer
import com.example.data.repository.AermRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class AuthStep {
    OWNER_FIRST_RUN_SETUP,
    EMAIL_PASSWORD_LOGIN,
    ID_LOGIN,
    NEW_USER_ID_VERIFY,
    NEW_USER_PROFILE
}

data class AuthGateUiState(
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val isUnlocked: Boolean = false,
    val unlockedWorkspaceId: WorkspaceId = WorkspaceId.AERM_MAIN,
    val selectedWorkspace: WorkspaceId = WorkspaceId.AERM_MAIN,
    val step: AuthStep = AuthStep.NEW_USER_ID_VERIFY,
    val userEmail: String = "",
    val userDisplayName: String = "",
    val userAccount: UserAccount? = null,
    val systemConfig: SystemConfig? = null,
    val availableMemberships: List<WorkspaceMembership> = emptyList(),
    val pendingEmailSlots: List<MemberSlot> = emptyList(),
    val resolvedSlot: MemberSlot? = null,
    val resolvedMembership: WorkspaceMembership? = null,
    val hasExistingPassword: Boolean = false,
    val hasWorkspaceAccess: Boolean = false,
    val emailMismatchNeedsAccountSwitch: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class AuthGateViewModel(
    private val repository: AermRepository,
    private val geminiDrafter: GeminiEmailDrafter,
    private val smtpMailer: SmtpMailer,
    private val currentUid: String,
    private val googleEmail: String,
    private val googleName: String,
    private val sessionPreferences: SessionPreferences? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthGateUiState(
            userEmail = googleEmail,
            userDisplayName = googleName
        )
    )
    val uiState: StateFlow<AuthGateUiState> = _uiState.asStateFlow()

    init {
        loadInitialContext()
    }

    fun loadInitialContext() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, emailMismatchNeedsAccountSwitch = false) }
            val sysRes = repository.getSystemConfig()
            if (sysRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = sysRes.exceptionOrNull()?.localizedMessage
                            ?: "Unable to reach workspace database. Check internet connection and retry."
                    )
                }
                return@launch
            }
            val sysConfig = sysRes.getOrNull()
            val ensureRes = repository.ensureUserAccount(
                email = googleEmail.ifBlank { "member@aerm.local" },
                displayName = googleName.ifBlank { "AERM Member" }
            )
            val userAcc = ensureRes.getOrNull() ?: repository.getUserAccount(currentUid).getOrNull()
            if (ensureRes.isFailure && userAcc == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = ensureRes.exceptionOrNull()?.localizedMessage
                            ?: "Unable to sync your user profile with AERM. Tap Retry Connection."
                    )
                }
                return@launch
            }

            if (sysConfig == null) {
                val matchesOwner = googleEmail.trim().equals(AermRepository.DESIGNATED_OWNER_EMAIL, ignoreCase = true)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        systemConfig = null,
                        userAccount = userAcc,
                        hasExistingPassword = !userAcc?.passcodeHash.isNullOrBlank(),
                        step = if (matchesOwner) AuthStep.OWNER_FIRST_RUN_SETUP else AuthStep.NEW_USER_ID_VERIFY,
                        statusMessage = if (matchesOwner) {
                            "Initialize AERM as Organization Owner."
                        } else {
                            "Waiting for Organization Owner (${AermRepository.DESIGNATED_OWNER_EMAIL}) to initialize AERM."
                        }
                    )
                }
                return@launch
            }

            val membershipsRes = repository.getMembershipsAcrossWorkspaces(currentUid)
            if (membershipsRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        systemConfig = sysConfig,
                        userAccount = userAcc,
                        hasExistingPassword = !userAcc?.passcodeHash.isNullOrBlank(),
                        errorMessage = membershipsRes.exceptionOrNull()?.localizedMessage
                            ?: "Unable to verify your AERM workspace membership. Tap Retry Connection."
                    )
                }
                return@launch
            }
            val allMemberships = membershipsRes.getOrDefault(emptyList())
            val aermMembership = allMemberships.firstOrNull { it.workspaceId == WorkspaceId.AERM_MAIN.id }
            val isDesignatedOwner = googleEmail.trim().equals(AermRepository.DESIGNATED_OWNER_EMAIL, ignoreCase = true)
            val hasPasswordSet = !userAcc?.passcodeHash.isNullOrBlank()
            val ownerNeedsBootstrapOrReclaim = isDesignatedOwner &&
                (sysConfig.ownerUid != currentUid || aermMembership == null || !hasPasswordSet)

            if (ownerNeedsBootstrapOrReclaim) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        systemConfig = sysConfig,
                        userAccount = userAcc,
                        availableMemberships = allMemberships,
                        pendingEmailSlots = emptyList(),
                        selectedWorkspace = WorkspaceId.AERM_MAIN,
                        hasExistingPassword = hasPasswordSet,
                        hasWorkspaceAccess = false,
                        step = AuthStep.OWNER_FIRST_RUN_SETUP,
                        statusMessage = if (sysConfig.ownerUid != currentUid) {
                            "Reclaim Organization Owner access for ${AermRepository.DESIGNATED_OWNER_EMAIL} on this device."
                        } else {
                            "Finish initializing your AERM Organization Owner workspace."
                        }
                    )
                }
                return@launch
            }

            val hasAccess = aermMembership != null || (sysConfig.ownerUid == currentUid && isDesignatedOwner)
            val pendingSlots = if (!hasAccess) {
                repository.findMemberSlotsForUser(WorkspaceId.AERM_MAIN.id, googleEmail, currentUid)
                    .getOrDefault(emptyList())
            } else {
                emptyList()
            }

            // Instagram-style single login: auto-unlock if this Google UID has a persisted unlocked session
            val savedSession = sessionPreferences?.readSession()
            if (savedSession != null && savedSession.uid == currentUid && hasPasswordSet && hasAccess) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        systemConfig = sysConfig,
                        userAccount = userAcc,
                        availableMemberships = allMemberships,
                        pendingEmailSlots = emptyList(),
                        selectedWorkspace = WorkspaceId.AERM_MAIN,
                        resolvedMembership = aermMembership,
                        hasExistingPassword = true,
                        hasWorkspaceAccess = true,
                        isUnlocked = true,
                        unlockedWorkspaceId = WorkspaceId.AERM_MAIN
                    )
                }
                return@launch
            }

            // Determine New vs Returning strictly by whether password is set AND workspace membership exists
            val initialStep = if (hasPasswordSet && hasAccess) {
                AuthStep.EMAIL_PASSWORD_LOGIN
            } else {
                AuthStep.NEW_USER_ID_VERIFY
            }

            val initialStatus = when {
                initialStep == AuthStep.EMAIL_PASSWORD_LOGIN -> null
                pendingSlots.isNotEmpty() ->
                    "Admin invite found for $googleEmail (${pendingSlots.first().memberIdDisplay} • ${pendingSlots.first().designation}). Tap Activate below to enter."
                hasPasswordSet ->
                    "Your password is saved, but $googleEmail does not have an active AERM membership yet. Enter an Admin-assigned AERM ID below, or ask your Admin (${AermRepository.DESIGNATED_OWNER_EMAIL}) to invite you."
                else ->
                    "Enter your Email & Admin-assigned AERM ID to get started."
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    systemConfig = sysConfig,
                    userAccount = userAcc,
                    availableMemberships = allMemberships,
                    pendingEmailSlots = pendingSlots,
                    selectedWorkspace = WorkspaceId.AERM_MAIN,
                    resolvedMembership = aermMembership,
                    hasExistingPassword = hasPasswordSet,
                    hasWorkspaceAccess = hasAccess,
                    step = initialStep,
                    statusMessage = initialStatus
                )
            }
        }
    }

    fun refreshContext() {
        loadInitialContext()
    }

    fun openLoginWithId() {
        _uiState.update {
            it.copy(
                step = AuthStep.ID_LOGIN,
                errorMessage = null,
                statusMessage = "Enter your registered Email & AERM ID to sign in immediately.",
                emailMismatchNeedsAccountSwitch = false
            )
        }
    }

    fun openNewUserActivation() {
        _uiState.update {
            it.copy(
                step = AuthStep.NEW_USER_ID_VERIFY,
                resolvedSlot = null,
                errorMessage = null,
                statusMessage = "Enter your Email & the AERM ID assigned by your Admin.",
                emailMismatchNeedsAccountSwitch = false
            )
        }
    }

    fun backToEmailPasswordLogin() {
        _uiState.update {
            it.copy(
                step = AuthStep.EMAIL_PASSWORD_LOGIN,
                resolvedSlot = null,
                errorMessage = null,
                statusMessage = null,
                emailMismatchNeedsAccountSwitch = false
            )
        }
    }

    fun backToIdVerify() {
        _uiState.update {
            it.copy(
                step = AuthStep.NEW_USER_ID_VERIFY,
                resolvedSlot = null,
                errorMessage = null,
                statusMessage = "Enter your Email & Admin-assigned AERM ID.",
                emailMismatchNeedsAccountSwitch = false
            )
        }
    }

    fun selectPendingSlot(slot: MemberSlot) {
        _uiState.update {
            it.copy(
                resolvedSlot = slot,
                selectedWorkspace = WorkspaceId.AERM_MAIN,
                step = AuthStep.NEW_USER_PROFILE,
                errorMessage = null,
                emailMismatchNeedsAccountSwitch = false,
                statusMessage = "Verified ${slot.memberIdDisplay} • ${slot.designation} (${slot.teamName}). Complete your details below."
            )
        }
    }

    fun bootstrapOrganizationAsOwner(
        ownerIdInput: String,
        passwordInput: String,
        confirmPasswordInput: String
    ) {
        if (!googleEmail.trim().equals(AermRepository.DESIGNATED_OWNER_EMAIL, ignoreCase = true)) {
            _uiState.update {
                it.copy(errorMessage = "Only ${AermRepository.DESIGNATED_OWNER_EMAIL} can initialize Owner.")
            }
            return
        }
        val cleanId = ownerIdInput.trim()
        val cleanPassword = passwordInput.trim()
        val cleanConfirm = confirmPasswordInput.trim()
        if (!CryptoUtils.isValidFlexibleMemberId(cleanId)) {
            _uiState.update { it.copy(errorMessage = "Owner ID must be 2–40 chars (letters, numbers, hyphens).") }
            return
        }
        if (cleanPassword.length < 6) {
            _uiState.update { it.copy(errorMessage = "Set an Owner password of at least 6 characters.") }
            return
        }
        if (cleanPassword != cleanConfirm) {
            _uiState.update { it.copy(errorMessage = "Passwords do not match.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            val result = repository.bootstrapAsOwner(
                email = googleEmail.trim(),
                displayName = googleName.ifBlank { "Organization Owner" },
                initialPasscode = cleanPassword,
                ownerMemberId = cleanId
            )
            if (result.isSuccess) {
                val config = repository.getSystemConfig().getOrNull()
                val userAcc = repository.getUserAccount(currentUid).getOrNull()
                sessionPreferences?.saveSession(currentUid, WorkspaceId.AERM_MAIN.id)
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        systemConfig = config,
                        userAccount = userAcc,
                        hasExistingPassword = true,
                        isUnlocked = true,
                        unlockedWorkspaceId = WorkspaceId.AERM_MAIN
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Failed to initialize organization."
                    )
                }
            }
        }
    }

    fun loginWithEmailAndPassword(emailInput: String, passwordInput: String) {
        val cleanEmail = emailInput.trim()
        val candidate = passwordInput.trim()
        if (!cleanEmail.contains("@") || cleanEmail.length < 5) {
            _uiState.update { it.copy(errorMessage = "Enter a valid email address.") }
            return
        }
        if (googleEmail.isNotBlank() && !cleanEmail.equals(googleEmail.trim(), ignoreCase = true)) {
            _uiState.update {
                it.copy(
                    errorMessage = "You are connected with Google as $googleEmail, not $cleanEmail. Tap 'Switch Account' below to sign in with $cleanEmail.",
                    emailMismatchNeedsAccountSwitch = true
                )
            }
            return
        }
        if (candidate.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter your password.") }
            return
        }

        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, errorMessage = null, emailMismatchNeedsAccountSwitch = false)
            }

            val userAcc = repository.getUserAccount(currentUid).getOrNull() ?: state.userAccount
            if (userAcc == null || userAcc.passcodeHash.isBlank()) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        hasExistingPassword = false,
                        step = AuthStep.NEW_USER_ID_VERIFY,
                        statusMessage = "No password is set for $cleanEmail yet. Enter your Email & AERM ID to complete onboarding and set a password."
                    )
                }
                return@launch
            }

            val verifyRes = repository.verifyWorkspacePasscode(currentUid, candidate)
            if (verifyRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = verifyRes.exceptionOrNull()?.localizedMessage ?: "Could not verify password."
                    )
                }
                return@launch
            }

            if (!verifyRes.getOrDefault(false)) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = "Incorrect password. Tap 'Login with ID' below if you don't remember it."
                    )
                }
                return@launch
            }

            val membershipsRes = repository.getMembershipsAcrossWorkspaces(currentUid)
            if (membershipsRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = membershipsRes.exceptionOrNull()?.localizedMessage
                            ?: "Could not verify your AERM membership. Check connection and try again."
                    )
                }
                return@launch
            }
            val memberships = membershipsRes.getOrDefault(emptyList())
            val sysConfig = state.systemConfig ?: repository.getSystemConfig().getOrNull()
            val isDesignatedOwner = cleanEmail.equals(AermRepository.DESIGNATED_OWNER_EMAIL, ignoreCase = true)

            if (memberships.isEmpty()) {
                if (isDesignatedOwner) {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            hasWorkspaceAccess = false,
                            step = AuthStep.OWNER_FIRST_RUN_SETUP,
                            statusMessage = "Restore your Organization Owner profile to enter AERM."
                        )
                    }
                    return@launch
                }

                // Auto-check whether Admin already created a pending invite for this email
                val pendingSlots = repository.findMemberSlotsForUser(WorkspaceId.AERM_MAIN.id, cleanEmail, currentUid)
                    .getOrDefault(emptyList())
                if (pendingSlots.isNotEmpty()) {
                    val slot = pendingSlots.first()
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            userAccount = userAcc,
                            hasExistingPassword = true,
                            hasWorkspaceAccess = false,
                            pendingEmailSlots = pendingSlots,
                            resolvedSlot = slot,
                            step = AuthStep.NEW_USER_PROFILE,
                            errorMessage = null,
                            statusMessage = "Password verified! Found your Admin invite ${slot.memberIdDisplay} (${slot.designation} • ${slot.teamName}). Confirm your details to enter."
                        )
                    }
                    return@launch
                }

                // No membership & no pending invite — prevent infinite loop by disabling password-login toggle until activated
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        userAccount = userAcc,
                        hasExistingPassword = true,
                        hasWorkspaceAccess = false,
                        pendingEmailSlots = emptyList(),
                        step = AuthStep.NEW_USER_ID_VERIFY,
                        statusMessage = null,
                        errorMessage = "Password verified, but $cleanEmail is not yet a member of AERM and has no pending Admin invite. Enter your Admin-assigned AERM ID below, or ask Admin (${AermRepository.DESIGNATED_OWNER_EMAIL}) to invite $cleanEmail in Admin → Invites."
                    )
                }
                return@launch
            }

            val resolvedMembership = memberships.firstOrNull()
            repository.updateActiveWorkspacePreference(currentUid, WorkspaceId.AERM_MAIN.id)
            sessionPreferences?.saveSession(currentUid, WorkspaceId.AERM_MAIN.id)
            _uiState.update {
                it.copy(
                    isSubmitting = false,
                    userAccount = userAcc,
                    availableMemberships = memberships,
                    resolvedMembership = resolvedMembership,
                    hasWorkspaceAccess = true,
                    selectedWorkspace = WorkspaceId.AERM_MAIN,
                    unlockedWorkspaceId = WorkspaceId.AERM_MAIN,
                    isUnlocked = true
                )
            }
        }
    }

    fun submitEmailAndId(
        emailInput: String,
        memberIdInput: String,
        isLoginWithIdFlow: Boolean
    ) {
        val cleanEmail = emailInput.trim()
        val rawId = memberIdInput.trim()
        if (!cleanEmail.contains("@") || cleanEmail.length < 5) {
            _uiState.update { it.copy(errorMessage = "Enter a valid email address.") }
            return
        }
        if (googleEmail.isNotBlank() && !cleanEmail.equals(googleEmail.trim(), ignoreCase = true)) {
            _uiState.update {
                it.copy(
                    errorMessage = "You are connected with Google as $googleEmail, not $cleanEmail. Tap 'Switch Account' below to sign in with $cleanEmail.",
                    emailMismatchNeedsAccountSwitch = true
                )
            }
            return
        }
        val compactCheck = rawId.replace(Regex("[\\s_\\-]+"), "")
        if (rawId.length < 2 || rawId.length > 40 || compactCheck.length < 2 || !compactCheck.all { it.isLetterOrDigit() }) {
            _uiState.update {
                it.copy(errorMessage = "Enter a valid AERM ID (letters, numbers, hyphens; 2–40 chars).")
            }
            return
        }

        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, errorMessage = null, emailMismatchNeedsAccountSwitch = false)
            }

            val isDesignatedOwner = cleanEmail.equals(AermRepository.DESIGNATED_OWNER_EMAIL, ignoreCase = true)
            val sysConfig = state.systemConfig ?: repository.getSystemConfig().getOrNull()
            if (sysConfig == null) {
                if (isDesignatedOwner) {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            step = AuthStep.OWNER_FIRST_RUN_SETUP,
                            statusMessage = "Initialize AERM as Organization Owner."
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = "Organization has not been initialized yet. Sign in with ${AermRepository.DESIGNATED_OWNER_EMAIL} first."
                    )
                }
                return@launch
            }

            val userAcc = repository.getUserAccount(currentUid).getOrNull() ?: state.userAccount
            val hasPassword = !userAcc?.passcodeHash.isNullOrBlank()
            val membershipsRes = repository.getMembershipsAcrossWorkspaces(currentUid)
            if (membershipsRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = membershipsRes.exceptionOrNull()?.localizedMessage
                            ?: "Unable to check your AERM membership. Tap Retry Connection."
                    )
                }
                return@launch
            }
            val memberships = membershipsRes.getOrDefault(emptyList())
            val normalizedId = CryptoUtils.normalizeMemberId(rawId)
            val compactInput = compactCheck.uppercase(java.util.Locale.ROOT)

            val matchedMembership = memberships.firstOrNull { m ->
                m.memberIdNormalized == normalizedId ||
                    m.memberIdNormalized.replace("-", "") == compactInput
            }

            // Returning user using "Login with ID" (or re-entering their own active ID)
            if (matchedMembership != null && (isLoginWithIdFlow || hasPassword)) {
                repository.updateActiveWorkspacePreference(currentUid, WorkspaceId.AERM_MAIN.id)
                sessionPreferences?.saveSession(currentUid, WorkspaceId.AERM_MAIN.id)
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        userAccount = userAcc,
                        availableMemberships = memberships,
                        resolvedMembership = matchedMembership,
                        selectedWorkspace = WorkspaceId.AERM_MAIN,
                        unlockedWorkspaceId = WorkspaceId.AERM_MAIN,
                        hasExistingPassword = hasPassword,
                        hasWorkspaceAccess = true,
                        isUnlocked = true
                    )
                }
                return@launch
            }

            if (memberships.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        hasWorkspaceAccess = true,
                        errorMessage = "ID '$rawId' did not match your assigned AERM ID (${memberships.first().memberIdDisplay})."
                    )
                }
                return@launch
            }

            if (isDesignatedOwner) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        step = AuthStep.OWNER_FIRST_RUN_SETUP,
                        statusMessage = "Set up or reclaim your Organization Owner account for ${AermRepository.DESIGNATED_OWNER_EMAIL}."
                    )
                }
                return@launch
            }

            // Discover any slots assigned to this user's email or claimed by their UID
            val discoveredSlots = repository.findMemberSlotsForUser(WorkspaceId.AERM_MAIN.id, cleanEmail, currentUid)
                .getOrDefault(state.pendingEmailSlots)

            // Look up Admin-provisioned slot in AERM (exact or flexible hyphen/space variation)
            val slotRes = repository.lookupMemberSlotFlexible(WorkspaceId.AERM_MAIN.id, rawId)
            val directSlot = slotRes.getOrNull()
            val slot = directSlot ?: discoveredSlots.firstOrNull { candidate ->
                candidate.memberIdNormalized == normalizedId ||
                    candidate.memberIdNormalized.replace("-", "") == compactInput
            }

            if (slot == null) {
                if (slotRes.isFailure && discoveredSlots.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = slotRes.exceptionOrNull()?.localizedMessage ?: "Failed to verify AERM ID."
                        )
                    }
                    return@launch
                }
                val helpfulError = if (discoveredSlots.isNotEmpty()) {
                    val assigned = discoveredSlots.first()
                    "AERM ID '$rawId' was not found, but your Admin assigned ID '${assigned.memberIdDisplay}' (${assigned.designation} • ${assigned.teamName}) to $cleanEmail. Tap 'Activate ${assigned.memberIdDisplay}' above to continue."
                } else {
                    "AERM ID '$rawId' was not found, and no pending invite exists for $cleanEmail yet. Ask your Admin (${AermRepository.DESIGNATED_OWNER_EMAIL}) to create your invite in Admin → Invites (with your Email & AERM ID), then tap Refresh Status."
                }
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        pendingEmailSlots = discoveredSlots,
                        hasWorkspaceAccess = false,
                        errorMessage = helpfulError
                    )
                }
                return@launch
            }

            if (slot.claimedByUid.isNotBlank() && slot.claimedByUid != currentUid) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = "AERM ID '${slot.memberIdDisplay}' has already been activated by another account."
                    )
                }
                return@launch
            }

            if (!slot.assignedEmail.isNullOrBlank() &&
                !slot.assignedEmail.trim().equals(cleanEmail, ignoreCase = true)
            ) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = "ID '${slot.memberIdDisplay}' is assigned to ${slot.assignedEmail}, not $cleanEmail.",
                        emailMismatchNeedsAccountSwitch = true
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isSubmitting = false,
                    userEmail = cleanEmail,
                    userAccount = userAcc,
                    hasExistingPassword = hasPassword,
                    pendingEmailSlots = discoveredSlots,
                    selectedWorkspace = WorkspaceId.AERM_MAIN,
                    resolvedSlot = slot,
                    step = AuthStep.NEW_USER_PROFILE,
                    statusMessage = "Verified ${slot.memberIdDisplay} • ${slot.designation} (${slot.teamName}). Complete your details below."
                )
            }
        }
    }

    fun submitNewMemberProfile(
        fullName: String,
        phoneNumber: String,
        aadhaarNumber: String,
        password: String,
        confirmPassword: String
    ) {
        val state = _uiState.value
        val slot = state.resolvedSlot ?: return
        val cleanName = fullName.trim()
        val cleanEmail = state.userEmail.ifBlank { googleEmail }.trim()
        val cleanPhone = phoneNumber.filter { it.isDigit() }
        val cleanAadhaar = aadhaarNumber.filter { it.isDigit() }
        val cleanPassword = password.trim()
        val cleanConfirm = confirmPassword.trim()

        if (cleanName.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter your Full Name.") }
            return
        }
        if (cleanPhone.length !in 6..10) {
            _uiState.update { it.copy(errorMessage = "Phone Number must be 6–10 digits.") }
            return
        }
        if (cleanAadhaar.length > 12) {
            _uiState.update { it.copy(errorMessage = "Aadhaar Number cannot exceed 12 digits.") }
            return
        }
        if (cleanName.length > 100 || cleanEmail.length > 120) {
            _uiState.update { it.copy(errorMessage = "Name or email exceeds character limit.") }
            return
        }
        if (!state.hasExistingPassword) {
            if (cleanPassword.length < 6) {
                _uiState.update { it.copy(errorMessage = "Set a password of at least 6 characters.") }
                return
            }
            if (cleanPassword != cleanConfirm) {
                _uiState.update { it.copy(errorMessage = "Password and Confirm Password do not match.") }
                return
            }
        }

        val appShareUrl = BuildConfig.APP_SHARE_URL.ifBlank {
            "https://ais-pre-lcgwoemocbd4qyfhgttyvr-416878915196.asia-east1.run.app"
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            val regRes = repository.completeMemberRegistration(
                workspaceId = WorkspaceId.AERM_MAIN.id,
                slot = slot,
                fullName = cleanName,
                email = cleanEmail,
                phoneNumber = cleanPhone,
                aadhaarNumber = cleanAadhaar,
                dateOfBirth = "",
                password = cleanPassword
            )
            if (regRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = regRes.exceptionOrNull()?.localizedMessage ?: "Profile setup failed."
                    )
                }
                return@launch
            }
            val membership = regRes.getOrThrow()

            sessionPreferences?.saveSession(currentUid, WorkspaceId.AERM_MAIN.id)

            // Unlock immediately so the new member enters AERM without waiting on email/Gemini network latency
            _uiState.update {
                it.copy(
                    isSubmitting = false,
                    resolvedMembership = membership,
                    selectedWorkspace = WorkspaceId.AERM_MAIN,
                    hasExistingPassword = true,
                    isUnlocked = true,
                    unlockedWorkspaceId = WorkspaceId.AERM_MAIN,
                    statusMessage = "Account ready!"
                )
            }

            // Dispatch welcome email in a detached background scope so navigating out of AuthGate never cancels delivery
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    val onboardingLine = when {
                        membership.requestedByName.isNotBlank() && membership.approvedByName.isNotBlank() ->
                            "- Requested by: ${membership.requestedByName}\n- Approved by: ${membership.approvedByName}"
                        membership.addedByName.isNotBlank() ->
                            "- Added by: ${membership.addedByName}"
                        else -> ""
                    }
                    val aiWelcome = withTimeoutOrNull(3_500L) {
                        geminiDrafter.draftWelcomeEmail(
                            workspaceName = WorkspaceId.AERM_MAIN.displayName,
                            memberName = membership.displayName,
                            memberIdDisplay = membership.memberIdDisplay,
                            email = membership.email,
                            teamName = membership.teamName,
                            designation = membership.designation,
                            appLink = appShareUrl
                        )
                    }
                    val subject = aiWelcome?.getOrNull()?.subject
                        ?: "Welcome to AERM — Account Activated (${membership.memberIdDisplay})"
                    val baseBody = aiWelcome?.getOrNull()?.body
                        ?: """
                        Dear ${membership.displayName},

                        Welcome to AERM (${membership.teamName} — ${membership.designation}).
                        Your profile is now active:
                        - Email: ${membership.email}
                        - AERM ID: ${membership.memberIdDisplay}
                        - Team: ${membership.teamName}
                        - Designation: ${membership.designation}
                        - App Link: $appShareUrl

                        You can sign in anytime using your Email & Password, or via Login with ID.
                        """.trimIndent()
                    val body = if (onboardingLine.isNotBlank()) "$baseBody\n\nOnboarding Details:\n$onboardingLine" else baseBody

                    val delivery = smtpMailer.sendEmail(listOf(membership.email), subject, body)
                    val statusStr = when (delivery) {
                        is SmtpDeliveryResult.Sent -> "sent"
                        is SmtpDeliveryResult.Unconfigured -> "preview_only"
                        is SmtpDeliveryResult.Failed -> "failed"
                    }
                    repository.recordEmailOutbox(
                        workspaceId = WorkspaceId.AERM_MAIN.id,
                        recipientEmails = listOf(membership.email),
                        subject = subject,
                        body = body,
                        category = "welcome",
                        deliveryStatus = statusStr,
                        errorDetail = (delivery as? SmtpDeliveryResult.Failed)?.error
                            ?: (delivery as? SmtpDeliveryResult.Unconfigured)?.reason
                    )
                }
            }
        }
    }
}
