import React, { useEffect, useState } from 'react';
import {
  Bell,
  CalendarClock,
  Home,
  ListChecks,
  Megaphone,
  Moon,
  Shield,
  Sun,
  UserCircle2,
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
import { IosInstallBanner, PriorityNoticeModal } from './components/PriorityNoticeModal';
import { HomeTab, type NavTabId } from './tabs/HomeTab';
import { TasksTab } from './tabs/TasksTab';
import { PulseTab } from './tabs/PulseTab';
import { MeetsTab } from './tabs/MeetsTab';
import { AdminTab } from './tabs/AdminTab';
import { AlertsTab, ProfileTab } from './tabs/AlertsAndProfileTab';

export const App: React.FC = () => {
  const {
    firebaseReady,
    authLoading,
    user,
    systemConfig,
    myMembership,
    membershipLoaded,
    syncError,
    isOwner,
    isAdminOrOwner,
    isTech,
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

  useEffect(() => {
    document.documentElement.classList.toggle('dark', darkMode);
    window.localStorage.setItem('aerm_theme', darkMode ? 'dark' : 'light');
  }, [darkMode]);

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
        <button onClick={clearToast} aria-label="Dismiss notification" className="p-0.5 opacity-80 hover:opacity-100">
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

  const showAdminTab = isAdminOrOwner || isTech;
  const initials = (myMembership?.displayName || user.displayName || 'AE')
    .split(' ')
    .map((p) => p[0])
    .join('')
    .slice(0, 2)
    .toUpperCase();

  const primaryNav: Array<{ id: NavTabId; label: string; icon: React.ComponentType<{ className?: string }> }> = [
    { id: 'home', label: 'Home', icon: Home },
    { id: 'tasks', label: 'Tasks', icon: ListChecks },
    { id: 'pulse', label: 'Pulse', icon: Megaphone },
    { id: 'meets', label: 'Meets', icon: CalendarClock },
    showAdminTab
      ? { id: 'admin', label: 'Admin', icon: Shield }
      : { id: 'profile', label: 'Profile', icon: UserCircle2 },
  ];

  const titles: Record<NavTabId, string> = {
    home: 'AERM Home',
    tasks: 'Tasks',
    pulse: 'Pulse',
    meets: 'Meets',
    admin: 'Admin',
    alerts: 'Alerts',
    profile: 'Profile',
  };

  return (
    <div className="min-h-screen flex bg-[var(--bg-canvas)] text-[var(--ink)]">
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
            ...(showAdminTab ? [{ id: 'profile' as NavTabId, label: 'Profile', icon: UserCircle2 }] : []),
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
      <div className="flex-1 md:pl-64 flex flex-col min-h-screen">
        {/* Sticky Translucent Top Header */}
        <header className="sticky top-0 z-20 safe-top bg-[var(--bg-surface)]/85 backdrop-blur-md border-b border-[var(--border)]">
          <div className="max-w-5xl mx-auto px-4 h-16 flex items-center justify-between gap-3">
            <div className="flex items-center gap-3 min-w-0">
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

            <div className="flex items-center gap-2 shrink-0">
              <button
                onClick={() => setDarkMode((d) => !d)}
                aria-label="Toggle theme"
                className="md:hidden w-10 h-10 rounded-full bg-[var(--bg-subtle)] flex items-center justify-center text-[var(--ink)]"
              >
                {darkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
              </button>

              <button
                onClick={() => setActiveTab('alerts')}
                aria-label="Notifications"
                className={`relative w-10 h-10 rounded-full flex items-center justify-center transition ${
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
                onClick={() => setActiveTab('profile')}
                aria-label="Profile"
                className={`w-10 h-10 rounded-full font-bold text-xs flex items-center justify-center border transition ${
                  activeTab === 'profile'
                    ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                    : 'bg-[var(--primary-soft)] text-[var(--primary)] border-[var(--primary)]/30'
                }`}
              >
                {initials}
              </button>
            </div>
          </div>
        </header>

        {/* Page Body */}
        <main className="flex-1 w-full max-w-5xl mx-auto px-4 pt-4 pb-24 md:pb-10">
          <IosInstallBanner />
          {activeTab === 'home' && <HomeTab onNavigate={setActiveTab} />}
          {activeTab === 'tasks' && <TasksTab />}
          {activeTab === 'pulse' && <PulseTab />}
          {activeTab === 'meets' && <MeetsTab />}
          {activeTab === 'admin' && showAdminTab && <AdminTab />}
          {activeTab === 'alerts' && <AlertsTab />}
          {activeTab === 'profile' && (
            <ProfileTab darkMode={darkMode} onToggleDarkMode={() => setDarkMode((d) => !d)} />
          )}
        </main>

        {/* Mobile Bottom Navigation Bar */}
        <nav className="md:hidden fixed bottom-0 inset-x-0 z-30 bg-[var(--bg-surface)]/95 backdrop-blur-md border-t border-[var(--border)] safe-bottom">
          <div className="grid grid-cols-5 h-16 px-1">
            {primaryNav.map((item) => {
              const Icon = item.icon;
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  onClick={() => setActiveTab(item.id)}
                  className="flex flex-col items-center justify-center gap-1"
                >
                  <span
                    className={`px-3.5 py-1 rounded-full transition ${
                      active ? 'bg-[var(--primary-soft)] text-[var(--primary)]' : 'text-[var(--ink-secondary)]'
                    }`}
                  >
                    <Icon className="w-5 h-5" />
                  </span>
                  <span
                    className={`text-[10px] font-semibold ${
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
