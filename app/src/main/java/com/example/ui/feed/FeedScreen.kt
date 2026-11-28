package com.example.ui.feed

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.FeedPost
import com.example.data.model.MemberRole
import com.example.data.model.TeamDescriptor
import com.example.data.model.WorkspaceAnnouncement
import com.example.data.model.WorkspaceTask
import com.example.ui.components.AermAvatar
import com.example.ui.components.OnLeaveBadge
import com.example.ui.theme.LocalAermColors
import com.example.ui.workspace.DriveUploadState
import com.example.ui.workspace.FeedSubTab
import com.example.ui.workspace.UiState
import com.example.ui.workspace.WorkspaceViewModel
import com.google.android.gms.auth.api.identity.Identity
import kotlin.math.roundToInt

private enum class UploadMode(val label: String) {
    IN_APP("In-App Upload"),
    DRIVE_LINK("Attach Drive Link"),
    GOOGLE_DRIVE("Google Drive API")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    viewModel: WorkspaceViewModel,
    modifier: Modifier = Modifier
) {
    val feedState by viewModel.feedUiState.collectAsStateWithLifecycle()
    val announcementsState by viewModel.announcementsUiState.collectAsStateWithLifecycle()
    val leaveRequestsState by viewModel.leaveRequestsUiState.collectAsStateWithLifecycle()
    val onLeaveTodayUids by viewModel.onLeaveTodayUids.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksUiState.collectAsStateWithLifecycle()
    val uploadState by viewModel.uploadState.collectAsStateWithLifecycle()
    val activeWorkspace by viewModel.activeWorkspaceId.collectAsStateWithLifecycle()
    val isAiPolishing by viewModel.isAiPolishing.collectAsStateWithLifecycle()
    val effectiveRole by viewModel.effectiveRole.collectAsStateWithLifecycle()
    val isAdminOrOwner by viewModel.isAdminOrOwner.collectAsStateWithLifecycle()
    val myMembership by viewModel.myMembership.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()
    val workspaceMeta by viewModel.workspaceMeta.collectAsStateWithLifecycle()
    val pendingFeedSubTab by viewModel.pendingFeedSubTab.collectAsStateWithLifecycle()
    val pendingOpenAnnouncementId by viewModel.pendingOpenAnnouncementId.collectAsStateWithLifecycle()
    val pendingOpenLeaveId by viewModel.pendingOpenLeaveId.collectAsStateWithLifecycle()
    val leaveNavigationNotice by viewModel.leaveNavigationNotice.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val aermColors = LocalAermColors.current

    val canSeeAnnouncementsTab = isAdminOrOwner ||
        effectiveRole in listOf(MemberRole.OWNER, MemberRole.ADMIN, MemberRole.CORE) ||
        myMembership?.announcementReadableTeamIds()?.isNotEmpty() == true
    val canPostAnnouncements = effectiveRole in listOf(MemberRole.OWNER, MemberRole.ADMIN, MemberRole.CORE) ||
        myMembership?.headTeamIds()?.isNotEmpty() == true
    val availableSubTabs = remember(canSeeAnnouncementsTab) {
        if (!canSeeAnnouncementsTab) {
            listOf(FeedSubTab.WORK_FEED, FeedSubTab.NOTICES, FeedSubTab.ATTENDANCE)
        } else {
            listOf(FeedSubTab.WORK_FEED, FeedSubTab.ANNOUNCEMENTS, FeedSubTab.NOTICES, FeedSubTab.ATTENDANCE)
        }
    }

    val regularAnnouncementsState = remember(announcementsState) {
        when (val s = announcementsState) {
            is UiState.Success -> UiState.Success(s.data.filter { !it.isPriorityNotice })
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> s
        }
    }
    val priorityNoticesState = remember(announcementsState) {
        when (val s = announcementsState) {
            is UiState.Success -> UiState.Success(s.data.filter { it.isPriorityNotice })
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> s
        }
    }
    val unseenNoticesCount = remember(priorityNoticesState, viewModel.userId) {
        (priorityNoticesState as? UiState.Success)?.data?.count { notice ->
            notice.authorUid != viewModel.userId && !notice.isSeenBy(viewModel.userId)
        } ?: 0
    }

    var selectedSubTab by rememberSaveable { mutableStateOf(FeedSubTab.WORK_FEED) }
    var highlightedAnnouncementId by rememberSaveable { mutableStateOf<String?>(null) }
    var highlightedLeaveId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAnnouncementSheet by rememberSaveable { mutableStateOf(false) }
    var sheetDefaultPriorityNotice by rememberSaveable { mutableStateOf(false) }
    var editingAnnouncement by remember { mutableStateOf<WorkspaceAnnouncement?>(null) }
    var editingFeedPost by remember { mutableStateOf<FeedPost?>(null) }
    var pendingDeleteFeedPost by remember { mutableStateOf<FeedPost?>(null) }

    LaunchedEffect(availableSubTabs) {
        if (selectedSubTab !in availableSubTabs) {
            selectedSubTab = availableSubTabs.first()
        }
    }

    LaunchedEffect(pendingFeedSubTab, pendingOpenAnnouncementId, pendingOpenLeaveId, availableSubTabs, announcementsState) {
        val reqTab = pendingFeedSubTab
        val reqAnn = pendingOpenAnnouncementId
        val reqLeave = pendingOpenLeaveId
        if (reqTab != null || reqAnn != null || reqLeave != null) {
            if (reqTab != null && reqTab in availableSubTabs) {
                selectedSubTab = reqTab
            }
            if (reqAnn != null) {
                val matchingNotice = (announcementsState as? UiState.Success)?.data?.firstOrNull { it.id == reqAnn }
                val targetTab = when {
                    reqTab == FeedSubTab.NOTICES || matchingNotice?.isPriorityNotice == true -> FeedSubTab.NOTICES
                    FeedSubTab.ANNOUNCEMENTS in availableSubTabs -> FeedSubTab.ANNOUNCEMENTS
                    else -> FeedSubTab.NOTICES
                }
                if (targetTab in availableSubTabs) {
                    selectedSubTab = targetTab
                }
                highlightedAnnouncementId = reqAnn
            }
            if (reqLeave != null && FeedSubTab.ATTENDANCE in availableSubTabs) {
                selectedSubTab = FeedSubTab.ATTENDANCE
                highlightedLeaveId = reqLeave
            }
            viewModel.consumePendingFeedNavigation()
        }
    }

    val teams = remember(workspaceMeta) { workspaceMeta?.teams() ?: emptyList() }

    var showSubmitSheet by rememberSaveable { mutableStateOf(false) }
    var sheetInitialModeName by rememberSaveable { mutableStateOf(UploadMode.IN_APP.name) }
    var sheetInitialCaption by rememberSaveable { mutableStateOf("") }
    var sheetInitialTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var sheetPendingFileUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    // Consent launcher when Google Drive scope requires user prompt
    val driveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val pending = uploadState as? DriveUploadState.NeedsConsent ?: return@rememberLauncherForActivityResult
        val token = if (activityResult.resultCode == Activity.RESULT_OK && activityResult.data != null) {
            runCatching {
                Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(activityResult.data).accessToken
            }.getOrNull()
        } else {
            null
        }
        viewModel.onDriveConsentResult(
            accessToken = token,
            uri = pending.pendingUri,
            caption = pending.caption,
            linkedTaskId = pending.linkedTaskId
        )
    }

    LaunchedEffect(uploadState) {
        val current = uploadState
        if (current is DriveUploadState.NeedsConsent) {
            val pendingIntent = current.resolution.pendingIntent
            if (pendingIntent != null) {
                driveConsentLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .widthIn(max = 600.dp)
        ) {
            Surface(color = MaterialTheme.colorScheme.surface) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    availableSubTabs.forEachIndexed { index, subTab ->
                        val isSelected = selectedSubTab == subTab
                        val tabLabel = if (subTab == FeedSubTab.NOTICES && unseenNoticesCount > 0) {
                            "${subTab.label} ($unseenNoticesCount)"
                        } else {
                            subTab.label
                        }
                        SegmentedButton(
                            selected = isSelected,
                            onClick = { selectedSubTab = subTab },
                            icon = {},
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = availableSubTabs.size
                            ),
                            modifier = Modifier.testTag("feed_subtab_${subTab.name.lowercase()}")
                        ) {
                            Text(
                                text = tabLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = aermColors.hairline)

            when (selectedSubTab) {
                FeedSubTab.WORK_FEED -> {
                    // Upload progress/error header banner if active
                    when (val u = uploadState) {
                        is DriveUploadState.Uploading -> {
                            Surface(
                                color = aermColors.workspaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                    Text(
                                        text = "Uploading '${u.fileName}' (${(u.progress * 100).roundToInt()}%)…",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { u.progress.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            HorizontalDivider(color = aermColors.hairline)
                        }
                        is DriveUploadState.Error -> {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = u.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (u.pendingUri != null) {
                                            TextButton(
                                                onClick = {
                                                    viewModel.submitWorkWithInAppUpload(u.pendingUri, u.caption, u.linkedTaskId)
                                                },
                                                modifier = Modifier.testTag("fallback_in_app_upload_button")
                                            ) {
                                                Icon(Icons.Outlined.UploadFile, contentDescription = null)
                                                Spacer(Modifier.width(4.dp))
                                                Text("In-App Upload")
                                            }
                                        }
                                        TextButton(
                                            onClick = {
                                                sheetInitialModeName = UploadMode.DRIVE_LINK.name
                                                sheetInitialCaption = u.caption
                                                sheetInitialTaskId = u.linkedTaskId
                                                sheetPendingFileUri = u.pendingUri
                                                viewModel.clearDriveUploadState()
                                                showSubmitSheet = true
                                            },
                                            modifier = Modifier.testTag("fallback_drive_link_button")
                                        ) {
                                            Icon(Icons.Outlined.Link, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Drive Link")
                                        }
                                        if (u.pendingUri != null) {
                                            TextButton(onClick = {
                                                viewModel.submitWorkWithDriveUpload(u.pendingUri, u.caption, u.linkedTaskId)
                                            }) {
                                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                                Spacer(Modifier.width(4.dp))
                                                Text("Retry")
                                            }
                                        }
                                        TextButton(onClick = { viewModel.clearDriveUploadState() }) {
                                            Text("Dismiss")
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = aermColors.hairline)
                        }
                        else -> Unit
                    }

                    when (val state = feedState) {
                        UiState.Loading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        is UiState.Error -> {
                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(state.message, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        is UiState.Success -> {
                            if (state.data.isEmpty()) {
                                EmptyFeedState(
                                    workspaceName = activeWorkspace.displayName,
                                    onSubmitClick = {
                                        sheetInitialModeName = UploadMode.IN_APP.name
                                        sheetInitialCaption = ""
                                        sheetInitialTaskId = null
                                        sheetPendingFileUri = null
                                        showSubmitSheet = true
                                    }
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize().testTag("feed_list"),
                                    contentPadding = PaddingValues(bottom = 96.dp)
                                ) {
                                    items(state.data, key = { it.id }) { post ->
                                        val canModifyPost = isAdminOrOwner || post.authorUid == viewModel.userId
                                        val authorPhoto = memberships.firstOrNull { it.uid == post.authorUid }?.photoBase64
                                        FeedPostItem(
                                            post = post,
                                            authorPhotoBase64 = authorPhoto,
                                            isAuthorOnLeave = post.authorUid in onLeaveTodayUids,
                                            canModify = canModifyPost,
                                            onEditPost = { editingFeedPost = post },
                                            onDeletePost = { pendingDeleteFeedPost = post },
                                            onOpenDriveLink = { url ->
                                                runCatching {
                                                    val normalized = if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                                                        url
                                                    } else {
                                                        "https://$url"
                                                    }
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
                                                }
                                            },
                                            onOpenInlineAttachment = {
                                                viewModel.openInlineAttachment(post) { file, mimeType ->
                                                    val fileUri = FileProvider.getUriForFile(
                                                        context,
                                                        "${context.packageName}.fileprovider",
                                                        file
                                                    )
                                                    val resolvedMime = mimeType.ifBlank { "*/*" }
                                                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                                        setDataAndType(fileUri, resolvedMime)
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    }
                                                    val opened = runCatching { context.startActivity(viewIntent) }.isSuccess
                                                    if (!opened) {
                                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                            type = resolvedMime
                                                            putExtra(Intent.EXTRA_STREAM, fileUri)
                                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        }
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent.createChooser(shareIntent, "Open or Save ${file.name}")
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                        HorizontalDivider(thickness = 1.dp, color = aermColors.hairline)
                                    }
                                }
                            }
                        }
                    }
                }
                FeedSubTab.ANNOUNCEMENTS -> {
                    AnnouncementsTabContent(
                        announcementsState = regularAnnouncementsState,
                        effectiveRole = effectiveRole,
                        currentUserId = viewModel.userId,
                        highlightedAnnouncementId = highlightedAnnouncementId,
                        isNoticesMode = false,
                        memberships = memberships,
                        onAcknowledgeNotice = { viewModel.acknowledgePriorityNotice(it) },
                        onEditAnnouncement = { editingAnnouncement = it },
                        onDeleteAnnouncement = { viewModel.deleteAnnouncement(it) },
                        onOpenAttachment = { ann ->
                            viewModel.openAnnouncementAttachment(ann) { file, mimeType ->
                                val fileUri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                                val resolvedMime = mimeType.ifBlank { "*/*" }
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(fileUri, resolvedMime)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                val opened = runCatching { context.startActivity(viewIntent) }.isSuccess
                                if (!opened) {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = resolvedMime
                                        putExtra(Intent.EXTRA_STREAM, fileUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(shareIntent, "Open or Save ${file.name}")
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
                FeedSubTab.NOTICES -> {
                    AnnouncementsTabContent(
                        announcementsState = priorityNoticesState,
                        effectiveRole = effectiveRole,
                        currentUserId = viewModel.userId,
                        highlightedAnnouncementId = highlightedAnnouncementId,
                        isNoticesMode = true,
                        memberships = memberships,
                        onAcknowledgeNotice = { viewModel.acknowledgePriorityNotice(it) },
                        onEditAnnouncement = { editingAnnouncement = it },
                        onDeleteAnnouncement = { viewModel.deleteAnnouncement(it) },
                        onOpenAttachment = { ann ->
                            viewModel.openAnnouncementAttachment(ann) { file, mimeType ->
                                val fileUri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                                val resolvedMime = mimeType.ifBlank { "*/*" }
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(fileUri, resolvedMime)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                val opened = runCatching { context.startActivity(viewIntent) }.isSuccess
                                if (!opened) {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = resolvedMime
                                        putExtra(Intent.EXTRA_STREAM, fileUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(shareIntent, "Open or Save ${file.name}")
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
                FeedSubTab.ATTENDANCE -> {
                    AttendanceTabContent(
                        leaveRequestsState = leaveRequestsState,
                        onLeaveTodayUids = onLeaveTodayUids,
                        isAdminOrOwner = isAdminOrOwner,
                        currentUserId = viewModel.userId,
                        memberships = memberships,
                        highlightedLeaveId = highlightedLeaveId,
                        leaveNavigationNotice = leaveNavigationNotice,
                        onDismissNotice = { viewModel.dismissLeaveNavigationNotice() },
                        onRefreshLeaves = { viewModel.refreshLeaveRequests() },
                        onSubmitLeave = { startKey, endKey, reason, onComplete ->
                            viewModel.submitLeaveRequest(startKey, endKey, reason, onComplete)
                        },
                        onResolveLeave = { req, approve ->
                            viewModel.resolveLeaveRequest(req, approve)
                        },
                        onCancelLeave = { req ->
                            viewModel.cancelLeaveRequest(req.id)
                        },
                        onCancelApprovedLeave = { req ->
                            viewModel.cancelApprovedLeave(req)
                        }
                    )
                }
            }
        }

        if (selectedSubTab == FeedSubTab.WORK_FEED) {
            FloatingActionButton(
                onClick = {
                    sheetInitialModeName = UploadMode.IN_APP.name
                    sheetInitialCaption = ""
                    sheetInitialTaskId = null
                    sheetPendingFileUri = null
                    showSubmitSheet = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("submit_work_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text("Submit Work", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else if (
            selectedSubTab == FeedSubTab.ANNOUNCEMENTS &&
            canPostAnnouncements
        ) {
            FloatingActionButton(
                onClick = {
                    sheetDefaultPriorityNotice = false
                    showAnnouncementSheet = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("post_announcement_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Campaign, contentDescription = null)
                    Text("Post Announcement", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else if (
            selectedSubTab == FeedSubTab.NOTICES &&
            canPostAnnouncements
        ) {
            FloatingActionButton(
                onClick = {
                    sheetDefaultPriorityNotice = true
                    showAnnouncementSheet = true
                },
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("post_priority_notice_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.NotificationsActive, contentDescription = null)
                    Text("Post Priority Notice", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    if (showSubmitSheet) {
        val availableTasks = (tasksState as? UiState.Success)?.data ?: emptyList()
        val initialMode = runCatching { UploadMode.valueOf(sheetInitialModeName) }.getOrDefault(UploadMode.IN_APP)
        SubmitWorkModalSheet(
            availableTasks = availableTasks,
            isAiPolishing = isAiPolishing,
            onPolishCaption = { draft, onResult ->
                viewModel.polishTextWithGemini(
                    kind = "work submission caption",
                    titleHint = "AERM Activity Feed Update",
                    draftText = draft,
                    onPolished = onResult
                )
            },
            initialMode = initialMode,
            initialCaption = sheetInitialCaption,
            initialLinkedTaskId = sheetInitialTaskId,
            initialPickedUri = sheetPendingFileUri,
            onDismiss = { showSubmitSheet = false },
            onSubmitInApp = { uri, caption, taskId ->
                showSubmitSheet = false
                viewModel.submitWorkWithInAppUpload(uri, caption, taskId)
            },
            onSubmitDriveApi = { uri, caption, taskId ->
                showSubmitSheet = false
                viewModel.submitWorkWithDriveUpload(uri, caption, taskId)
            },
            onSubmitLink = { driveUrl, fileTitle, caption, taskId ->
                showSubmitSheet = false
                viewModel.submitWorkWithDriveLink(driveUrl, fileTitle, caption, taskId)
            }
        )
    }

    if (showAnnouncementSheet) {
        PostAnnouncementModalSheet(
            effectiveRole = effectiveRole,
            myMembership = myMembership,
            teams = teams,
            memberships = memberships,
            isAiPolishing = isAiPolishing,
            defaultPriorityNotice = sheetDefaultPriorityNotice,
            initialAnnouncement = null,
            onPolishBody = { titleHint, draft, onResult ->
                viewModel.polishTextWithGemini(
                    kind = if (sheetDefaultPriorityNotice) "priority notice" else "team announcement",
                    titleHint = titleHint.ifBlank { if (sheetDefaultPriorityNotice) "AERM Priority Notice" else "AERM Announcement" },
                    draftText = draft,
                    onPolished = onResult
                )
            },
            onDismiss = { showAnnouncementSheet = false },
            onPublish = { title, body, scope, teamId, teamName, attachmentUri, isPriorityNotice, targetMemberUids, targetMemberNames ->
                showAnnouncementSheet = false
                viewModel.postAnnouncement(
                    title = title,
                    body = body,
                    scope = scope,
                    targetTeamId = teamId,
                    targetTeamName = teamName,
                    attachmentUri = attachmentUri,
                    isPriorityNotice = isPriorityNotice,
                    targetMemberUids = targetMemberUids,
                    targetMemberNames = targetMemberNames
                )
            }
        )
    }

    editingAnnouncement?.let { targetAnn ->
        PostAnnouncementModalSheet(
            effectiveRole = effectiveRole,
            myMembership = myMembership,
            teams = teams,
            memberships = memberships,
            isAiPolishing = isAiPolishing,
            defaultPriorityNotice = targetAnn.isPriorityNotice,
            initialAnnouncement = targetAnn,
            onPolishBody = { titleHint, draft, onResult ->
                viewModel.polishTextWithGemini(
                    kind = if (targetAnn.isPriorityNotice) "priority notice" else "team announcement",
                    titleHint = titleHint.ifBlank { "AERM Announcement" },
                    draftText = draft,
                    onPolished = onResult
                )
            },
            onDismiss = { editingAnnouncement = null },
            onPublish = { title, body, scope, teamId, teamName, _, _, _, _ ->
                viewModel.updateAnnouncement(
                    announcement = targetAnn,
                    title = title,
                    body = body,
                    scope = scope,
                    targetTeamId = teamId,
                    targetTeamName = teamName,
                    onSuccess = { editingAnnouncement = null }
                )
            }
        )
    }

    editingFeedPost?.let { post ->
        val availableTasks = (tasksState as? UiState.Success)?.data ?: emptyList()
        EditFeedPostDialog(
            post = post,
            availableTasks = availableTasks,
            onDismiss = { editingFeedPost = null },
            onSave = { newCaption, newTaskId ->
                viewModel.updateFeedPost(
                    post = post,
                    newCaption = newCaption,
                    newLinkedTaskId = newTaskId,
                    onSuccess = { editingFeedPost = null }
                )
            }
        )
    }

    pendingDeleteFeedPost?.let { post ->
        AlertDialog(
            onDismissRequest = { pendingDeleteFeedPost = null },
            title = { Text("Delete Post?") },
            text = { Text("Remove '${post.fileName}' and its post from AERM Live Stream?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteFeedPost(post)
                        pendingDeleteFeedPost = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_post_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFeedPost = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EmptyFeedState(
    workspaceName: String,
    onSubmitClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_feed),
            contentDescription = "Empty activity feed illustration",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(MaterialTheme.shapes.large)
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = "No submissions in AERM Live Stream yet",
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Upload reports, photos, briefs, or Drive links directly in AERM to share immediately with your team.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onSubmitClick,
            modifier = Modifier.height(48.dp).testTag("empty_feed_submit_button")
        ) {
            Icon(Icons.Outlined.CloudUpload, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Submit First Work Update")
        }
    }
}

@Composable
private fun FeedPostItem(
    post: FeedPost,
    authorPhotoBase64: String?,
    isAuthorOnLeave: Boolean,
    canModify: Boolean,
    onEditPost: () -> Unit,
    onDeletePost: () -> Unit,
    onOpenDriveLink: (String) -> Unit,
    onOpenInlineAttachment: () -> Unit
) {
    val context = LocalContext.current
    val aermColors = LocalAermColors.current
    val isInline = remember(post) { post.isInlineAttachment() }
    val timestampText = remember(post.createdAt) {
        val millis = post.createdAt?.toDate()?.time
        if (millis != null) {
            DateUtils.getRelativeTimeSpanString(
                millis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            ).toString()
        } else {
            "Just now"
        }
    }
    val formattedSize = remember(post.sizeBytes, isInline) {
        if (post.sizeBytes > 0L) Formatter.formatShortFileSize(context, post.sizeBytes)
        else if (isInline) "In-App File" else "Drive Link"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AermAvatar(
            name = post.authorName,
            photoBase64 = authorPhotoBase64,
            size = 40.dp
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${post.authorName} (${post.teamName})",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isAuthorOnLeave) {
                            OnLeaveBadge()
                        }
                    }
                    Text(
                        text = timestampText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (canModify) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onEditPost,
                            modifier = Modifier.size(48.dp).testTag("edit_post_${post.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit post",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = onDeletePost,
                            modifier = Modifier.size(48.dp).testTag("delete_post_${post.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete post",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Text(
                text = post.caption,
                style = MaterialTheme.typography.bodyLarge
            )

            // Attached document / Drive card
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, aermColors.hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = isInline || post.driveWebUrl.isNotBlank()) {
                        if (isInline) {
                            onOpenInlineAttachment()
                        } else {
                            onOpenDriveLink(post.driveWebUrl)
                        }
                    }
                    .testTag("feed_attachment_${post.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = aermColors.workspaceContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = "Document attachment",
                            tint = aermColors.workspaceAccent,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = post.fileName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val storageLabel = if (isInline) {
                            "Stored in AERM Workspace"
                        } else {
                            "Stored in ${post.storageOwnerEmail.ifBlank { "Uploader Drive" }}"
                        }
                        Text(
                            text = "$formattedSize • $storageLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = if (isInline) "Open attachment" else "Open Drive file",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun EditFeedPostDialog(
    post: FeedPost,
    availableTasks: List<WorkspaceTask>,
    onDismiss: () -> Unit,
    onSave: (caption: String, linkedTaskId: String?) -> Unit
) {
    var caption by rememberSaveable(post.id) { mutableStateOf(post.caption) }
    var linkedTaskId by rememberSaveable(post.id) { mutableStateOf(post.linkedTaskId) }
    var taskMenuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Work Post") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text("Caption") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("edit_post_caption_input")
                )
                if (availableTasks.isNotEmpty()) {
                    val selectedTaskTitle =
                        availableTasks.firstOrNull { it.id == linkedTaskId }?.title ?: "None (Unlinked)"
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = selectedTaskTitle,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Linked Task (Optional)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable { taskMenuExpanded = true }
                                .testTag("edit_post_task_dropdown")
                        )
                        DropdownMenu(
                            expanded = taskMenuExpanded,
                            onDismissRequest = { taskMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("None (Unlinked)") },
                                onClick = {
                                    linkedTaskId = null
                                    taskMenuExpanded = false
                                }
                            )
                            availableTasks.forEach { task ->
                                DropdownMenuItem(
                                    text = { Text("${task.title} (${task.teamName})") },
                                    onClick = {
                                        linkedTaskId = task.id
                                        taskMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(caption.trim(), linkedTaskId) },
                enabled = caption.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_edit_post_button")
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SubmitWorkModalSheet(
    availableTasks: List<WorkspaceTask>,
    isAiPolishing: Boolean,
    onPolishCaption: (String, (String) -> Unit) -> Unit,
    initialMode: UploadMode = UploadMode.IN_APP,
    initialCaption: String = "",
    initialLinkedTaskId: String? = null,
    initialPickedUri: Uri? = null,
    onDismiss: () -> Unit,
    onSubmitInApp: (Uri, String, String?) -> Unit,
    onSubmitDriveApi: (Uri, String, String?) -> Unit,
    onSubmitLink: (String, String, String, String?) -> Unit
) {
    val context = LocalContext.current
    var uploadModeName by rememberSaveable(initialMode) { mutableStateOf(initialMode.name) }
    val selectedMode = runCatching { UploadMode.valueOf(uploadModeName) }.getOrDefault(UploadMode.IN_APP)
    var caption by rememberSaveable(initialCaption) { mutableStateOf(initialCaption) }
    var driveLinkUrl by rememberSaveable { mutableStateOf("") }
    var driveLinkTitle by rememberSaveable { mutableStateOf("") }
    var selectedUri by rememberSaveable(initialPickedUri) { mutableStateOf<Uri?>(initialPickedUri) }
    var selectedFileLabel by rememberSaveable(initialPickedUri) {
        mutableStateOf(initialPickedUri?.lastPathSegment)
    }
    var linkedTaskId by rememberSaveable(initialLinkedTaskId) { mutableStateOf<String?>(initialLinkedTaskId) }
    var taskMenuExpanded by remember { mutableStateOf(false) }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            selectedFileLabel = uri.lastPathSegment ?: "Selected document"
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            selectedFileLabel = uri.lastPathSegment ?: "Selected media"
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Submit Work to Workspace Feed", style = MaterialTheme.typography.headlineMedium)

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = selectedMode == UploadMode.IN_APP,
                    onClick = { uploadModeName = UploadMode.IN_APP.name },
                    label = { Text(UploadMode.IN_APP.label) },
                    leadingIcon = { Icon(Icons.Outlined.UploadFile, contentDescription = null) },
                    modifier = Modifier.testTag("mode_in_app_upload_chip")
                )
                FilterChip(
                    selected = selectedMode == UploadMode.DRIVE_LINK,
                    onClick = { uploadModeName = UploadMode.DRIVE_LINK.name },
                    label = { Text(UploadMode.DRIVE_LINK.label) },
                    leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                    modifier = Modifier.testTag("mode_attach_link_chip")
                )
                FilterChip(
                    selected = selectedMode == UploadMode.GOOGLE_DRIVE,
                    onClick = { uploadModeName = UploadMode.GOOGLE_DRIVE.name },
                    label = { Text(UploadMode.GOOGLE_DRIVE.label) },
                    leadingIcon = { Icon(Icons.Outlined.CloudUpload, contentDescription = null) },
                    modifier = Modifier.testTag("mode_upload_drive_chip")
                )
            }

            val helperText = when (selectedMode) {
                UploadMode.IN_APP ->
                    "Direct in-app upload (recommended): no storage permission needed and zero Google OAuth block. Photos are compressed automatically; PDF/Docs up to 650 KB."
                UploadMode.DRIVE_LINK ->
                    "For large files or videos (> 650 KB): upload in your Google Drive app, copy the share link, and paste it below — no OAuth verification needed."
                UploadMode.GOOGLE_DRIVE ->
                    "Uploads directly to your personal Google Drive via OAuth. Note: requires your email to be listed under Test Users in Google Cloud OAuth Consent Screen while unverified."
            }
            Text(
                text = helperText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it },
                label = { Text("Work Update Caption") },
                placeholder = { Text("Summarize deliverables, findings, or links…") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth().testTag("submit_work_caption_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        onPolishCaption(caption) { polished ->
                            caption = polished
                        }
                    },
                    enabled = !isAiPolishing && caption.isNotBlank(),
                    modifier = Modifier.testTag("polish_feed_caption_ai_button")
                ) {
                    if (isAiPolishing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAiPolishing) "Polishing…" else "Polish with Gemini AI")
                }
            }

            if (availableTasks.isNotEmpty()) {
                val selectedTaskTitle = availableTasks.firstOrNull { it.id == linkedTaskId }?.title ?: "Optional: Link a Task"
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = selectedTaskTitle,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Linked Task (Optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable { taskMenuExpanded = true }
                    )
                    DropdownMenu(
                        expanded = taskMenuExpanded,
                        onDismissRequest = { taskMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("No linked task") },
                            onClick = {
                                linkedTaskId = null
                                taskMenuExpanded = false
                            }
                        )
                        availableTasks.forEach { task ->
                            DropdownMenuItem(
                                text = { Text("${task.title} (${task.teamName})") },
                                onClick = {
                                    linkedTaskId = task.id
                                    taskMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            if (selectedMode != UploadMode.DRIVE_LINK) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { documentPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("pick_document_button")
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Pick File")
                    }
                    OutlinedButton(
                        onClick = {
                            val visualType = if (selectedMode == UploadMode.IN_APP) {
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            } else {
                                ActivityResultContracts.PickVisualMedia.ImageAndVideo
                            }
                            mediaPicker.launch(PickVisualMediaRequest(visualType))
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("pick_media_button")
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (selectedMode == UploadMode.IN_APP) "Photo" else "Photo/Video")
                    }
                }

                if (selectedFileLabel != null) {
                    Surface(
                        color = LocalAermColors.current.workspaceContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Attached: $selectedFileLabel",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        val uri = selectedUri ?: return@Button
                        if (selectedMode == UploadMode.IN_APP) {
                            onSubmitInApp(uri, caption, linkedTaskId)
                        } else {
                            runCatching {
                                context.contentResolver.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            }
                            onSubmitDriveApi(uri, caption, linkedTaskId)
                        }
                    },
                    enabled = selectedUri != null && caption.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("confirm_submit_work_button")
                ) {
                    Icon(
                        imageVector = if (selectedMode == UploadMode.IN_APP) {
                            Icons.Outlined.UploadFile
                        } else {
                            Icons.Outlined.CloudUpload
                        },
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (selectedMode == UploadMode.IN_APP) {
                            "Upload & Post to Feed"
                        } else {
                            "Upload to Drive & Post"
                        }
                    )
                }
            } else {
                OutlinedButton(
                    onClick = {
                        val picked = selectedUri
                        if (picked != null) {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = context.contentResolver.getType(picked) ?: "*/*"
                                putExtra(Intent.EXTRA_STREAM, picked)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Save to Google Drive"))
                            }
                        } else {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com")))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_drive_app_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (selectedUri != null) "Share Selected File to Drive App" else "Open Google Drive")
                }

                OutlinedTextField(
                    value = driveLinkUrl,
                    onValueChange = { driveLinkUrl = it },
                    label = { Text("Google Drive / Docs Link") },
                    placeholder = { Text("https://drive.google.com/file/d/...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("drive_link_input")
                )

                OutlinedTextField(
                    value = driveLinkTitle,
                    onValueChange = { driveLinkTitle = it },
                    label = { Text("Document / File Title (Optional)") },
                    placeholder = { Text("e.g., Weekly Research Report.pdf") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("drive_link_title_input")
                )

                val trimmedUrl = driveLinkUrl.trim()
                val isValidUrl = trimmedUrl.startsWith("https://", ignoreCase = true) ||
                    trimmedUrl.startsWith("http://", ignoreCase = true)
                Button(
                    onClick = { onSubmitLink(trimmedUrl, driveLinkTitle, caption, linkedTaskId) },
                    enabled = isValidUrl && caption.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("confirm_submit_link_button")
                ) {
                    Icon(Icons.Outlined.Link, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Post Drive Link to Feed")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
