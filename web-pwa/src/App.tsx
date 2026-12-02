import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Bell,
  CalendarClock,
  Home,
  ListChecks,
  Megaphone,
  Moon,
  RefreshCw,
  Shield,
  Sun,
  UserCircle2,
  Users,
  X,
} from 'lucide-react';
import { useAerm } from './context/AermContext';
import {
  AccountGateScreen,
  ClaimMemberIdScreen,
  EmptyLoadingScreen,
  FirebaseConfigMissingScreen,
  GoogleSignInScreen,
  SyncErrorScreen,
} from './components/AuthScreens';
import { MemberAvatar } from './components/MemberAvatar';
import { ParanormalLoader } from './components/ParanormalLoader';
import { IosInstallBanner, PriorityNoticeModal } from './components/PriorityNoticeModal';
import { HomeTab, type NavTabId } from './tabs/HomeTab';
import { TasksTab } from './tabs/TasksTab';
import { DirectoryTab } from './tabs/DirectoryTab';
import { PulseTab, type PulseSubTab } from './tabs/PulseTab';
import { MeetsTab } from './tabs/MeetsTab';
import { AdminTab, type AdminSubTab } from './tabs/AdminTab';
import { AlertsTab, ProfileTab } from './tabs/AlertsAndProfileTab';
import {
  getActiveLeaveForMember,
  memberUidOf,
  todayDateKey,
  type WorkspaceNotification,
} from './types/aerm';

export const App: React.FC = () => {
  const {
    firebaseReady,
    authLoading,
    user,
    systemConfig,
    myMembership,
    membershipLoaded,
    isRefreshing,
    retrySync,
    syncError,
    isOwner,
    isAdminOrOwner,
    isTech,
    leaveRequests,
    unreadNotificationsCount,
    toast,
    clearToast,
  } = useAerm();

  const [activeTab, setActiveTab] = useState<NavTabId>('home');
  const [darkMode, setDarkMode] = useState<boolean>(() => {
    if (typeof window === 'undefined') return false;
    const saved = window.localStorage.getItem('aerm_theme');
    if (saved === 'dark') return true;
    if (saved === 'light') return false;
    return window.matchMedia?.('(prefers-color-scheme: dark)').matches ?? false;
  });

  // Deep-link states for notification redirects & Home quick-open
  const [initialTaskId, setInitialTaskId] = useState<string | null>(null);
  const [initialMeetingId, setInitialMeetingId] = useState<string | null>(null);
  const [initialMeetFilter, setInitialMeetFilter] = useState<
    'all' | 'upcoming' | 'completed' | 'requests' | null
  >(null);
  const [initialPulseSubTab, setInitialPulseSubTab] = useState<PulseSubTab | null>(null);
  const [highlightNoticeId, setHighlightNoticeId] = useState<string | null>(null);
  const [initialTeamId, setInitialTeamId] = useState<string | null>(null);
  const [initialAdminSubTab, setInitialAdminSubTab] = useState<AdminSubTab | null>(null);

  const showAdminTab = isAdminOrOwner || isTech;

  useEffect(() => {
    document.documentElement.classList.toggle('dark', darkMode);
    window.localStorage.setItem('aerm_theme', darkMode ? 'dark' : 'light');
  }, [darkMode]);

  const navigateByNotification = useCallback(
    (rawType: string, referenceId?: string) => {
      const type = (rawType || '').toLowerCase();
      const ref = (referenceId || '').trim();

      if (type === 'task' || type === 'task_deadline') {
        setInitialTaskId(ref || null);
        setActiveTab('tasks');
        return;
      }
      if (type === 'meeting') {
        setInitialMeetFilter(null);
        setInitialMeetingId(ref || null);
        setActiveTab('meets');
        return;
      }
      if (type === 'meeting_request') {
        setInitialMeetingId(null);
        setInitialMeetFilter('requests');
        setActiveTab('meets');
        return;
      }
      if (type === 'announcement' || type === 'notice') {
        setInitialPulseSubTab('notices');
        setHighlightNoticeId(ref || null);
        setActiveTab('pulse');
        return;
      }
      if (type === 'feed') {
        setInitialPulseSubTab('stream');
        setHighlightNoticeId(null);
        setActiveTab('pulse');
        return;
      }
      if (type === 'leave') {
        setInitialPulseSubTab('leave');
        setHighlightNoticeId(null);
        setActiveTab('pulse');
        return;
      }
      if (type === 'member_request') {
        if (showAdminTab) {
          setInitialAdminSubTab('invites');
          setActiveTab('admin');
        } else {
          setActiveTab('directory');
        }
        return;
      }
      setActiveTab('home');
    },
    [showAdminTab]
  );

  // Handle deep links from URL query (?notifType=...&ref=...) on cold open from push notification
  useEffect(() => {
    if (typeof window === 'undefined' || !user || !membershipLoaded) return;
    const params = new URLSearchParams(window.location.search);
    const notifType = params.get('notifType');
    const ref = params.get('ref') || '';
    if (notifType) {
      navigateByNotification(notifType, ref);
      // Clean URL without reloading
      const cleanUrl = window.location.pathname + window.location.hash;
      window.history.replaceState({}, '', cleanUrl);
    }
  }, [user, membershipLoaded, navigateByNotification]);

  // Handle Service Worker postMessage when user taps a push notification while app is open/backgrounded
  useEffect(() => {
    if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) return;
    const handler = (event: MessageEvent) => {
      const data = event.data as
        | { type?: string; notifType?: string; referenceId?: string }
        | undefined;
      if (data?.type === 'AERM_NAVIGATE' && data.notifType) {
        navigateByNotification(data.notifType, data.referenceId);
      }
    };
    navigator.serviceWorker.addEventListener('message', handler);
    return () => {
      navigator.serviceWorker.removeEventListener('message', handler);
    };
  }, [navigateByNotification]);

  const myActiveLeave = useMemo(() => {
    const uid = memberUidOf(myMembership) || user?.uid || '';
    if (!uid) return null;
    return getActiveLeaveForMember(uid, leaveRequests, todayDateKey());
  }, [myMembership, user, leaveRequests]);

  const handleOpenNotification = useCallback(
    (n: WorkspaceNotification) => {
      navigateByNotification(n.type, n.referenceId);
    },
    [navigateByNotification]
  );

  const toastNode = toast ? (
    <div className="fixed bottom-20 md:bottom-6 left-1/2 -translate-x-1/2 z-50 px-4 w-full max-w-md">
      <div
        className={`rounded-2xl px-4 py-3 shadow-xl border flex items-center justify-between gap-3 text-xs font-semibold ${
          toast.isError
            ? 'bg-[var(--danger)] text-white border-[var(--danger)]'
            : 'bg-[var(--ink)] text-[var(--bg-surface)] border-[var(--border)]'
        }`}
      >
        <span>{toast.message}</span>
        <button
          onClick={clearToast}
          aria-label="Dismiss notification"
          className="p-0.5 opacity-80 hover:opacity-100"
        >
          <X className="w-4 h-4" />
        </button>
      </div>
    </div>
  ) : null;

  if (!firebaseReady) return <FirebaseConfigMissingScreen />;
  if (authLoading) return <EmptyLoadingScreen />;
  if (!user) return <GoogleSignInScreen />;
  if (!membershipLoaded) return <EmptyLoadingScreen />;
  if (syncError && !myMembership) {
    return (
      <>
        <SyncErrorScreen error={syncError} />
        {toastNode}
      </>
    );
  }
  if (!myMembership && !isOwner) {
    return (
      <>
        <ClaimMemberIdScreen />
        {toastNode}
      </>
    );
  }

  const accountStatus = myMembership?.accountStatus || 'active';
  if (!isOwner && accountStatus === 'suspended') {
    return <AccountGateScreen mode="suspended" />;
  }
  if (!isOwner && accountStatus === 'inactive') {
    return <AccountGateScreen mode="inactive" />;
  }
  if (systemConfig?.maintenanceMode && !isOwner && !isTech) {
    return <AccountGateScreen mode="maintenance" message={systemConfig.maintenanceMessage} />;
  }

  const primaryNav: Array<{
    id: NavTabId;
    label: string;
    icon: React.ComponentType<{ className?: string }>;
  }> = [
    { id: 'home', label: 'Home', icon: Home },
    { id: 'tasks', label: 'Tasks', icon: ListChecks },
    { id: 'directory', label: 'Directory', icon: Users },
    { id: 'pulse', label: 'Pulse', icon: Megaphone },
    { id: 'meets', label: 'Meets', icon: CalendarClock },
    ...(showAdminTab ? [{ id: 'admin' as NavTabId, label: 'Admin', icon: Shield }] : []),
  ];

  const titles: Record<NavTabId, string> = {
    home: 'AERM Home',
    tasks: 'Tasks',
    directory: 'Directory & Teams',
    pulse: 'Pulse & Leave',
    meets: 'Meetings & MOMs',
    admin: 'Admin Console',
    alerts: 'Notifications',
    profile: 'Profile',
  };

  return (
    <div className="min-h-screen w-full max-w-full overflow-x-hidden flex bg-[var(--bg-canvas)] text-[var(--ink)]">
      {/* Desktop / iPad Left Navigation Rail */}
      <aside className="hidden md:flex md:flex-col md:w-64 md:fixed md:inset-y-0 border-r border-[var(--border)] bg-[var(--bg-surface)] p-4 z-30">
        <div className="flex items-center gap-3 px-2 py-2 mb-4">
          <img src="/logo.png" alt="AERM" className="w-10 h-10 rounded-xl shadow-sm" />
          <div className="min-w-0">
            <div className="font-display font-bold text-base leading-tight">AERM</div>
            <div className="text-[11px] text-[var(--ink-secondary)] truncate">
              {myMembership?.teamName || 'Workspace'}
            </div>
          </div>
        </div>

        <nav className="space-y-1 flex-1">
          {[
            ...primaryNav,
            { id: 'alerts' as NavTabId, label: 'Alerts', icon: Bell },
            { id: 'profile' as NavTabId, label: 'Profile', icon: UserCircle2 },
          ].map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                onClick={() => setActiveTab(item.id)}
                className={`w-full flex items-center justify-between px-3.5 py-2.5 rounded-xl text-sm font-semibold transition ${
                  active
                    ? 'bg-[var(--primary-soft)] text-[var(--primary)]'
                    : 'text-[var(--ink-secondary)] hover:bg-[var(--bg-subtle)] hover:text-[var(--ink)]'
                }`}
              >
                <span className="flex items-center gap-3">
                  <Icon className="w-4 h-4" />
                  {item.label}
                </span>
                {item.id === 'alerts' && unreadNotificationsCount > 0 && (
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--danger)] text-white">
                    {unreadNotificationsCount > 99 ? '99+' : unreadNotificationsCount}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        <button
          onClick={() => setDarkMode((d) => !d)}
          className="aerm-btn-secondary !min-h-[40px] text-xs w-full mt-3"
        >
          {darkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
          {darkMode ? 'Light Mode' : 'Dark Mode'}
        </button>
      </aside>

      {/* Main Content Area */}
      <div className="flex-1 min-w-0 max-w-full md:pl-64 flex flex-col min-h-screen overflow-x-hidden">
        {/* Sticky Translucent Top Header */}
        <header className="sticky top-0 z-20 safe-top bg-[var(--bg-surface)]/85 backdrop-blur-md border-b border-[var(--border)]">
          <div className="max-w-5xl mx-auto px-3 sm:px-4 h-16 flex items-center justify-between gap-2 sm:gap-3">
            <div className="flex items-center gap-2.5 sm:gap-3 min-w-0">
              <img src="/logo.png" alt="AERM" className="w-9 h-9 rounded-xl md:hidden shrink-0" />
              <div className="min-w-0">
                <h1 className="text-base sm:text-lg font-bold leading-tight truncate">
                  {titles[activeTab]}
                </h1>
                <p className="text-[11px] text-[var(--ink-secondary)] truncate">
                  AERM • {myMembership?.teamName || 'Organization'}
                  {systemConfig?.maintenanceMode ? ' • MAINTENANCE ACTIVE' : ''}
                </p>
              </div>
            </div>

            <div className="flex items-center gap-1.5 sm:gap-2 shrink-0">
              <button
                type="button"
                onClick={retrySync}
                aria-label="Sync workspace"
                title="Sync workspace"
                className="w-9 h-9 sm:w-10 sm:h-10 rounded-full bg-[var(--bg-subtle)] flex items-center justify-center text-[var(--ink)] hover:text-[var(--primary)] transition"
              >
                <RefreshCw className={`w-4 h-4 ${isRefreshing ? 'animate-spin text-[var(--primary)]' : ''}`} />
              </button>

              <button
                type="button"
                onClick={() => setDarkMode((d) => !d)}
                aria-label="Toggle theme"
                className="md:hidden w-9 h-9 rounded-full bg-[var(--bg-subtle)] flex items-center justify-center text-[var(--ink)]"
              >
                {darkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
              </button>

              <button
                type="button"
                onClick={() => setActiveTab('alerts')}
                aria-label="Notifications"
                className={`relative w-9 h-9 sm:w-10 sm:h-10 rounded-full flex items-center justify-center transition ${
                  activeTab === 'alerts'
                    ? 'bg-[var(--primary)] text-white'
                    : 'bg-[var(--bg-subtle)] text-[var(--ink)] hover:border-[var(--primary)]'
                }`}
              >
                <Bell className="w-4 h-4" />
                {unreadNotificationsCount > 0 && (
                  <span className="absolute -top-0.5 -right-0.5 min-w-[18px] h-[18px] px-1 rounded-full bg-[var(--danger)] text-white text-[10px] font-bold flex items-center justify-center">
                    {unreadNotificationsCount > 99 ? '99+' : unreadNotificationsCount}
                  </span>
                )}
              </button>

              <button
                type="button"
                onClick={() => setActiveTab('profile')}
                aria-label="Profile"
                className={`rounded-full p-0.5 transition ring-2 ${
                  activeTab === 'profile'
                    ? 'ring-[var(--primary)]'
                    : 'ring-transparent hover:ring-[var(--primary)]/50'
                }`}
              >
                <MemberAvatar
                  member={myMembership}
                  name={myMembership?.displayName || user.displayName || 'AE'}
                  size="sm"
                  onLeave={Boolean(myActiveLeave)}
                />
              </button>
            </div>
          </div>
        </header>

        {/* Page Body */}
        <main className="flex-1 w-full min-w-0 max-w-5xl mx-auto px-3.5 sm:px-4 pt-4 pb-24 md:pb-10 overflow-x-hidden">
          {isRefreshing && (
            <div className="mb-3">
              <ParanormalLoader compact message="Syncing live telemetry..." />
            </div>
          )}
          <IosInstallBanner />
          {activeTab === 'home' && (
            <HomeTab
              onNavigate={setActiveTab}
              onOpenTask={(tid) => {
                setInitialTaskId(tid);
                setActiveTab('tasks');
              }}
              onOpenMeeting={(mid) => {
                setInitialMeetingId(mid);
                setActiveTab('meets');
              }}
              onOpenTeam={(teamId) => {
                setInitialTeamId(teamId);
                setActiveTab('directory');
              }}
              onOpenLeave={() => {
                setInitialPulseSubTab('leave');
                setActiveTab('pulse');
              }}
            />
          )}
          {activeTab === 'tasks' && (
            <TasksTab
              initialTaskId={initialTaskId}
              onClearInitialTask={() => setInitialTaskId(null)}
            />
          )}
          {activeTab === 'directory' && (
            <DirectoryTab
              initialTeamId={initialTeamId}
              onClearInitialTeam={() => setInitialTeamId(null)}
            />
          )}
          {activeTab === 'pulse' && (
            <PulseTab
              initialSubTab={initialPulseSubTab}
              highlightNoticeId={highlightNoticeId}
              onClearInitial={() => setInitialPulseSubTab(null)}
            />
          )}
          {activeTab === 'meets' && (
            <MeetsTab
              initialMeetingId={initialMeetingId}
              initialFilter={initialMeetFilter}
              onClearInitial={() => {
                setInitialMeetingId(null);
                setInitialMeetFilter(null);
              }}
            />
          )}
          {activeTab === 'admin' && showAdminTab && (
            <AdminTab
              initialSubTab={initialAdminSubTab}
              onClearInitial={() => setInitialAdminSubTab(null)}
            />
          )}
          {activeTab === 'alerts' && <AlertsTab onOpenNotification={handleOpenNotification} />}
          {activeTab === 'profile' && (
            <ProfileTab darkMode={darkMode} onToggleDarkMode={() => setDarkMode((d) => !d)} />
          )}
        </main>

        {/* Mobile Bottom Navigation Bar */}
        <nav className="md:hidden fixed bottom-0 inset-x-0 z-30 bg-[var(--bg-surface)]/95 backdrop-blur-md border-t border-[var(--border)] safe-bottom">
          <div className={`grid ${showAdminTab ? 'grid-cols-6' : 'grid-cols-5'} h-16 px-0.5`}>
            {primaryNav.map((item) => {
              const Icon = item.icon;
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  onClick={() => setActiveTab(item.id)}
                  className="flex flex-col items-center justify-center gap-0.5 min-w-0"
                >
                  <span
                    className={`px-2.5 py-1 rounded-full transition ${
                      active
                        ? 'bg-[var(--primary-soft)] text-[var(--primary)]'
                        : 'text-[var(--ink-secondary)]'
                    }`}
                  >
                    <Icon className="w-4 h-4 sm:w-5 sm:h-5" />
                  </span>
                  <span
                    className={`text-[10px] font-semibold truncate max-w-full ${
                      active ? 'text-[var(--primary)]' : 'text-[var(--ink-secondary)]'
                    }`}
                  >
                    {item.label}
                  </span>
                </button>
              );
            })}
          </div>
        </nav>
      </div>

      {/* Blocking Priority Notice Popup Modal */}
      <PriorityNoticeModal />

      {/* Toast Banner */}
      {toastNode}
    </div>
  );
};

export default App;
