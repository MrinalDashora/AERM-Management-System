package com.example.ui.workspace

import android.Manifest
import android.os.Build
import com.example.BuildConfig
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.AermNotificationManager
import com.example.data.model.MemberRole
import com.example.data.model.WorkspaceAnnouncement
import com.example.data.model.WorkspaceNotification
import com.example.ui.admin.AdminConsoleScreen
import com.example.ui.admin.NotificationsAndOutboxScreen
import com.example.ui.components.AermAvatar
import com.example.ui.components.MandatoryUpdateOverlay
import com.example.ui.feed.FeedScreen
import com.example.ui.home.HomeDashboardScreen
import com.example.ui.meetings.MeetingsScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.tasks.TasksScreen
import com.example.ui.theme.LocalAermColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class WorkspaceTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    TASKS("tasks", "Tasks", Icons.Rounded.CheckCircle, Icons.Outlined.CheckCircle),
    FEED("feed", "Pulse", Icons.Rounded.DynamicFeed, Icons.Outlined.DynamicFeed),
    MEETINGS("meetings", "Meets", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
    ADMIN("admin", "Admin", Icons.Rounded.AdminPanelSettings, Icons.Outlined.AdminPanelSettings),
    ALERTS("alerts", "Alerts", Icons.Rounded.Notifications, Icons.Outlined.Notifications),
    PROFILE("profile", "Profile", Icons.Rounded.Person, Icons.Outlined.Person)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AermAppShell(
    viewModel: WorkspaceViewModel,
    pendingDeepLink: Pair<String, String>? = null,
    onConsumeDeepLink: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val myMembership by viewModel.myMembership.collectAsStateWithLifecycle()
    val userAccount by viewModel.userAccount.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsUiState.collectAsStateWithLifecycle()
    val banner by viewModel.banner.collectAsStateWithLifecycle()
    val mandatoryUpdateInfo by viewModel.mandatoryUpdateInfo.collectAsStateWithLifecycle()
    val unseenPriorityNotices by viewModel.unseenPriorityNotices.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* OS notification permission updated */ }
    var notifPermissionRequested by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AermNotificationManager.ensureChannels(context)
        if (!notifPermissionRequested &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !AermNotificationManager.hasNotificationPermission(context)
        ) {
            notifPermissionRequested = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Track user Last Seen immediately on launch and whenever returning to foreground,
    // and kick off a background notification sync check when moving to background.
    LaunchedEffect(myMembership?.uid, myMembership?.accountStatus) {
        val m = myMembership
        if (m != null && !m.isSuspendedAccount()) {
            viewModel.touchLastSeen(force = true)
        }
    }

    DisposableEffect(lifecycleOwner, myMembership?.uid, myMembership?.accountStatus) {
        val observer = LifecycleEventObserver { _, event ->
            val suspended = myMembership?.isSuspendedAccount() == true
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (!suspended) {
                        viewModel.touchLastSeen()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by rememberSaveable { mutableStateOf(WorkspaceTab.HOME) }

    LaunchedEffect(pendingDeepLink) {
        val deepLink = pendingDeepLink ?: return@LaunchedEffect
        val (notifType, refId) = deepLink
        viewModel.openNotificationTarget(
            WorkspaceNotification(
                id = "",
                type = notifType,
                referenceId = refId,
                isRead = true
            )
        ) { targetTab ->
            currentTab = targetTab
        }
        onConsumeDeepLink()
    }

    val isOwner by viewModel.isGlobalOwner.collectAsStateWithLifecycle()
    val canControlMaintenance by viewModel.canControlMaintenanceMode.collectAsStateWithLifecycle()
    val effectiveRole by viewModel.effectiveRole.collectAsStateWithLifecycle()
    val isSuspendedLocked = myMembership?.isSuspendedAccount() == true && !isOwner
    val isInactiveLocked = myMembership?.isInactiveAccount() == true && !isOwner
    val maintenanceLocked = systemConfig?.maintenanceMode == true && !isOwner && !canControlMaintenance

    val unreadCount = remember(notificationsState) {
        (notificationsState as? UiState.Success)?.data?.count { !it.isRead } ?: 0
    }

    val adminTabLabel = remember(effectiveRole) {
        when (effectiveRole) {
            MemberRole.OWNER, MemberRole.ADMIN -> "Admin"
            MemberRole.CORE -> "Members"
            MemberRole.TEAM_HEAD -> "Dept."
            MemberRole.LEADER -> "Team"
            MemberRole.MEMBER -> "Directory"
        }
    }

    val primaryTabs = remember {
        listOf(
            WorkspaceTab.HOME,
            WorkspaceTab.TASKS,
            WorkspaceTab.FEED,
            WorkspaceTab.MEETINGS,
            WorkspaceTab.ADMIN
        )
    }

    val haptic = LocalHapticFeedback.current
    val seenNotificationIds = remember { mutableSetOf<String>() }
    var notificationsSeeded by remember { mutableStateOf(false) }
    val livePopupQueue = remember { mutableStateListOf<WorkspaceNotification>() }
    val activeLivePopup = livePopupQueue.firstOrNull()

    LaunchedEffect(notificationsState) {
        val list = (notificationsState as? UiState.Success)?.data ?: return@LaunchedEffect
        val nowMs = System.currentTimeMillis()
        if (!notificationsSeeded) {
            notificationsSeeded = true
            list.forEach { n ->
                seenNotificationIds.add(n.id)
                val createdMs = n.createdAt?.toDate()?.time ?: 0L
                val isFresh = !n.isRead && createdMs > 0L && (nowMs - createdMs) in 0L..12_000L
                if (isFresh && livePopupQueue.none { it.id == n.id }) {
                    livePopupQueue.add(n)
                }
            }
        } else {
            val newlyArrived = list
                .filter { !it.isRead && it.id !in seenNotificationIds }
                .sortedBy { it.createdAt?.toDate()?.time ?: nowMs }
            newlyArrived.forEach { n ->
                seenNotificationIds.add(n.id)
                if (livePopupQueue.none { it.id == n.id }) {
                    livePopupQueue.add(n)
                }
            }
        }
    }

    LaunchedEffect(activeLivePopup?.id) {
        val currentPopup = activeLivePopup ?: return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        kotlinx.coroutines.delay(5500L)
        livePopupQueue.removeAll { it.id == currentPopup.id }
    }

    LaunchedEffect(banner?.id) {
        val current = banner ?: return@LaunchedEffect
        kotlinx.coroutines.delay(if (current.isError) 5500L else 3800L)
        if (viewModel.banner.value?.id == current.id) {
            viewModel.dismissBanner()
        }
    }

    BackHandler(enabled = currentTab != WorkspaceTab.HOME) {
        currentTab = WorkspaceTab.HOME
    }

    var otaBypassedForSession by rememberSaveable { mutableStateOf(false) }
    val canBypassOta = isOwner || (myMembership?.isAdminOrOwner() == true)

    if (mandatoryUpdateInfo != null && !otaBypassedForSession) {
        MandatoryUpdateOverlay(
            info = mandatoryUpdateInfo!!,
            onAdminBypass = if (canBypassOta) {
                {
                    otaBypassedForSession = true
                    currentTab = WorkspaceTab.ADMIN
                }
            } else null
        )
        return
    }

    if (isSuspendedLocked || isInactiveLocked) {
        AccountStatusLockScreen(
            isSuspended = isSuspendedLocked,
            onSignOut = onSignOut
        )
        return
    }

    if (maintenanceLocked) {
        MaintenanceLockScreen(
            message = systemConfig?.maintenanceMessage.orEmpty()
                .ifBlank { "AERM is undergoing scheduled maintenance by the Tech Team. Please check back shortly." },
            onSignOut = onSignOut
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_ams_logo),
                                    contentDescription = "AERM logo",
                                    modifier = Modifier.size(34.dp).clip(MaterialTheme.shapes.small)
                                )
                                Column {
                                    Text(
                                        text = if (currentTab == WorkspaceTab.ADMIN) adminTabLabel else currentTab.label,
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val teamSubtitle = myMembership?.primaryTeamDisplay().orEmpty()
                                        .ifBlank { if (isOwner) "Organization Owner" else "AERM Workspace" }
                                    Text(
                                        text = "AERM • $teamSubtitle",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { currentTab = WorkspaceTab.ALERTS },
                                modifier = Modifier.size(48.dp).testTag("topbar_alerts_button")
                            ) {
                                if (unreadCount > 0) {
                                    BadgedBox(badge = { Badge { Text(unreadCount.toString()) } }) {
                                        Icon(
                                            imageVector = if (currentTab == WorkspaceTab.ALERTS) Icons.Rounded.Notifications else Icons.Outlined.Notifications,
                                            contentDescription = "Alerts & Notifications",
                                            tint = if (currentTab == WorkspaceTab.ALERTS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = if (currentTab == WorkspaceTab.ALERTS) Icons.Rounded.Notifications else Icons.Outlined.Notifications,
                                        contentDescription = "Alerts & Notifications",
                                        tint = if (currentTab == WorkspaceTab.ALERTS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            val profileName = (myMembership?.displayName ?: userAccount?.displayName ?: "Member")
                                .trim().ifBlank { "Member" }
                            val profilePhoto = myMembership?.photoBase64?.takeIf { it.isNotBlank() }
                                ?: userAccount?.photoBase64?.takeIf { it.isNotBlank() }
                            val profileSelected = currentTab == WorkspaceTab.PROFILE
                            Box(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { currentTab = WorkspaceTab.PROFILE }
                                    .semantics { contentDescription = "Open Profile" }
                                    .testTag("topbar_profile_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                AermAvatar(
                                    name = profileName,
                                    photoBase64 = profilePhoto,
                                    size = 34.dp,
                                    contentDescription = "Open Profile",
                                    modifier = if (profileSelected) {
                                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    } else Modifier
                                )
                            }
                        }
                    )
                    androidx.compose.material3.HorizontalDivider(color = LocalAermColors.current.hairline)
                    if (systemConfig?.maintenanceMode == true) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "MAINTENANCE MODE ACTIVE • Owner & Tech Team Head Access",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                            )
                        }
                    }
                    banner?.let { msg ->
                        Surface(
                            color = if (msg.isError) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (msg.isError) MaterialTheme.colorScheme.onErrorContainer
                            else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.fillMaxWidth().testTag("workspace_inline_banner")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f).padding(vertical = 4.dp)
                                )
                                IconButton(
                                    onClick = {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        viewModel.dismissBanner()
                                    },
                                    modifier = Modifier.size(48.dp).testTag("dismiss_inline_banner_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Dismiss message"
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!useNavigationRail) {
                    Column {
                        androidx.compose.material3.HorizontalDivider(color = LocalAermColors.current.hairline)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            primaryTabs.forEach { tab ->
                                val selected = currentTab == tab
                                val tabLabel = if (tab == WorkspaceTab.ADMIN) adminTabLabel else tab.label
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tabLabel
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tabLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_tab_${tab.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(12.dp))
                        primaryTabs.forEach { tab ->
                            val selected = currentTab == tab
                            val tabLabel = if (tab == WorkspaceTab.ADMIN) adminTabLabel else tab.label
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tabLabel
                                    )
                                },
                                label = { Text(tabLabel) },
                                modifier = Modifier.testTag("rail_tab_${tab.route}")
                            )
                        }
                    }
                    VerticalDivider(color = LocalAermColors.current.hairline)
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Crossfade(
                        targetState = currentTab,
                        animationSpec = tween(220),
                        label = "aerm_tab_transition"
                    ) { tab ->
                        when (tab) {
                            WorkspaceTab.HOME -> HomeDashboardScreen(
                                viewModel = viewModel,
                                onNavigateTab = { currentTab = it }
                            )
                            WorkspaceTab.TASKS -> TasksScreen(viewModel = viewModel)
                            WorkspaceTab.FEED -> FeedScreen(viewModel = viewModel)
                            WorkspaceTab.MEETINGS -> MeetingsScreen(viewModel = viewModel)
                            WorkspaceTab.ALERTS -> NotificationsAndOutboxScreen(
                                viewModel = viewModel,
                                onNavigateTab = { currentTab = it }
                            )
                            WorkspaceTab.ADMIN -> AdminConsoleScreen(
                                viewModel = viewModel,
                                onSignOut = onSignOut,
                                onNavigateTab = { currentTab = it }
                            )
                            WorkspaceTab.PROFILE -> ProfileScreen(
                                viewModel = viewModel,
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }

        // Live On-Screen Heads-Up Notification Banner (visible across all tabs)
        AnimatedVisibility(
            visible = activeLivePopup != null,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(tween(220)),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            activeLivePopup?.let { notif ->
                LiveHeadsUpNotificationBanner(
                    notification = notif,
                    queueCount = livePopupQueue.size,
                    onClick = {
                        livePopupQueue.removeAll { it.id == notif.id }
                        viewModel.openNotificationTarget(notif) { targetTab ->
                            currentTab = targetTab
                        }
                    },
                    onDismiss = {
                        livePopupQueue.removeAll { it.id == notif.id }
                    }
                )
            }
        }

        // On-Screen Priority Notice Popup (mandatory acknowledgment so delivery & readership are tracked)
        val activePriorityNotice = unseenPriorityNotices.firstOrNull()
        if (activePriorityNotice != null) {
            PriorityNoticePopupDialog(
                notice = activePriorityNotice,
                totalPending = unseenPriorityNotices.size,
                onAcknowledge = { viewModel.acknowledgePriorityNotice(activePriorityNotice) },
                onViewInNotices = {
                    viewModel.acknowledgePriorityNotice(activePriorityNotice)
                    viewModel.openFeedSubTab(FeedSubTab.NOTICES) { targetTab ->
                        currentTab = targetTab
                    }
                }
            )
        }
    }
}

@Composable
private fun LiveHeadsUpNotificationBanner(
    notification: WorkspaceNotification,
    queueCount: Int,
    onClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val aermColors = LocalAermColors.current
    val isPriorityNotice = notification.type == "notice"
    val icon = when (notification.type) {
        "task" -> Icons.Outlined.TaskAlt
        "meeting", "meeting_request" -> Icons.Outlined.CalendarMonth
        "announcement" -> Icons.Outlined.Campaign
        "notice" -> Icons.Outlined.PriorityHigh
        "leave_request" -> Icons.Outlined.BeachAccess
        "member_request" -> Icons.Outlined.GroupAdd
        else -> Icons.Outlined.Notifications
    }
    val typeLabel = when (notification.type) {
        "task" -> "Task Update"
        "meeting" -> "Meeting"
        "meeting_request" -> "Meeting Request"
        "announcement" -> "Announcement"
        "notice" -> "Priority Notice"
        "leave_request" -> "Leave Request"
        "member_request" -> "Member Request"
        else -> "AERM Alert"
    }
    val timeLabel = remember(notification.createdAt) {
        val ms = notification.createdAt?.toDate()?.time
        if (ms != null) SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(ms)) else "Just now"
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.inverseSurface),
        border = BorderStroke(
            width = if (isPriorityNotice) 1.5.dp else 1.dp,
            color = if (isPriorityNotice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("live_heads_up_notification_${notification.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = if (isPriorityNotice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = typeLabel,
                        tint = if (isPriorityNotice) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = typeLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = aermColors.workspaceContainer
                    )
                    Text(
                        text = "• $timeLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.72f)
                    )
                    if (queueCount > 1) {
                        Text(
                            text = "• +${queueCount - 1} more",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = aermColors.workspaceContainer
                        )
                    }
                }
                Text(
                    text = notification.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (notification.body.isNotBlank()) {
                    Text(
                        text = notification.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.86f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp).testTag("dismiss_heads_up_notification")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss notification",
                    tint = MaterialTheme.colorScheme.inverseOnSurface
                )
            }
        }
    }
}

@Composable
private fun MaintenanceLockScreen(
    message: String,
    onSignOut: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize().statusBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.Construction,
                contentDescription = "Maintenance mode active",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp)
            )
            Spacer(Modifier.height(18.dp))
            Text("Scheduled Maintenance", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.height(48.dp).testTag("maintenance_sign_out_button")
            ) {
                Text("Sign Out")
            }
        }
    }
}

@Composable
private fun AccountStatusLockScreen(
    isSuspended: Boolean,
    onSignOut: () -> Unit
) {
    val aermColors = LocalAermColors.current
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag(if (isSuspended) "account_suspended_screen" else "account_inactive_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = if (isSuspended) MaterialTheme.colorScheme.errorContainer else aermColors.warningContainer,
                modifier = Modifier.size(76.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isSuspended) Icons.Outlined.Block else Icons.Outlined.PauseCircle,
                        contentDescription = if (isSuspended) "Account suspended" else "Account inactive",
                        tint = if (isSuspended) MaterialTheme.colorScheme.error else aermColors.warning,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = if (isSuspended) "Account Suspended" else "You're Inactive",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isSuspended) {
                    "Your AERM account has been suspended by the Owner. App access, notifications, and workspace emails are currently disabled. Please contact your Owner for assistance."
                } else {
                    "You're currently marked Inactive. Contact your Owner or Admin to reactivate your workspace access. You will still receive important AERM notifications and email updates."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("account_lock_sign_out_button")
            ) {
                Text("Sign Out")
            }
        }
    }
}

@Composable
private fun PriorityNoticePopupDialog(
    notice: WorkspaceAnnouncement,
    totalPending: Int,
    onAcknowledge: () -> Unit,
    onViewInNotices: () -> Unit
) {
    val postedAtLabel = remember(notice.createdAt) {
        val ms = notice.createdAt?.toDate()?.time
        if (ms != null) SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
        else "Just now"
    }

    AlertDialog(
        onDismissRequest = { /* Mandatory acknowledgment for priority notice */ },
        icon = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsActive,
                        contentDescription = "Priority notice",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (totalPending > 1) "PRIORITY NOTICE (1 OF $totalPending)" else "PRIORITY NOTICE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    text = notice.title,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "To: ${notice.audienceDisplayLabel()} • By ${notice.authorName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = notice.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (notice.hasInlineAttachment && notice.fileName.isNotBlank()) {
                    Text(
                        text = "Attachment included: ${notice.fileName} (open in Notices tab)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "Posted $postedAtLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAcknowledge,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("acknowledge_priority_notice_popup_button")
            ) {
                Text("Acknowledge & Got It")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onViewInNotices,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("view_priority_notice_in_tab_button")
            ) {
                Text("Open Notices")
            }
        }
    )
}

