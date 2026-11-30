import React, { useEffect, useState } from 'react';
import {
  Bell,
  BellRing,
  CheckCheck,
  Database,
  LogOut,
  Moon,
  RefreshCw,
  ShieldCheck,
  Sun,
  UserCircle2,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { FIRESTORE_DATABASE_ID, firebaseProjectId, signOutClean } from '../lib/firebase';
import {
  loadPrivatePii,
  markAllNotificationsRead,
  markNotificationRead,
  savePrivatePii,
  updateMyDisplayName,
} from '../lib/repository';
import { formatTimestamp, ROLE_LABELS } from '../types/aerm';

export const AlertsTab: React.FC = () => {
  const {
    notifications,
    unreadNotificationsCount,
    pushEnabled,
    enablePushNotifications,
    showToast,
  } = useAerm();

  const [markingAll, setMarkingAll] = useState(false);

  const handleMarkAll = async () => {
    const unreadIds = notifications.filter((n) => !n.isRead).map((n) => n.id);
    if (!unreadIds.length) return;
    setMarkingAll(true);
    try {
      await markAllNotificationsRead(unreadIds);
      showToast('All alerts marked as read.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to update alerts.', true);
    } finally {
      setMarkingAll(false);
    }
  };

  return (
    <div className="space-y-4">
      {/* Instant Web Push Card */}
      <div className="aerm-card p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-gradient-to-r from-[var(--primary-soft)]/70 to-[var(--bg-surface)]">
        <div className="flex items-start gap-3">
          <div className="w-10 h-10 rounded-xl bg-[var(--primary)] text-white flex items-center justify-center shrink-0">
            <BellRing className="w-5 h-5" />
          </div>
          <div>
            <h3 className="text-sm font-bold">Instant Push Notifications (FCM)</h3>
            <p className="text-xs text-[var(--ink-secondary)] mt-0.5">
              {pushEnabled
                ? 'Active on this device — you will receive lock-screen alerts even when the app is closed.'
                : 'Enable instant lock-screen alerts on iPhone (installed to Home Screen) or desktop browser.'}
            </p>
          </div>
        </div>
        {!pushEnabled ? (
          <button onClick={() => void enablePushNotifications()} className="aerm-btn-primary text-xs shrink-0">
            Enable Instant Alerts
          </button>
        ) : (
          <span className="px-3 py-1 rounded-full text-xs font-bold bg-[var(--success-soft)] text-[var(--success)] shrink-0">
            Active
          </span>
        )}
      </div>

      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-lg font-bold">Notifications</h2>
          <p className="text-xs text-[var(--ink-secondary)]">
            {unreadNotificationsCount} unread of {notifications.length}
          </p>
        </div>
        {unreadNotificationsCount > 0 && (
          <button onClick={() => void handleMarkAll()} disabled={markingAll} className="aerm-btn-secondary !min-h-[38px] text-xs">
            <CheckCheck className="w-4 h-4" />
            Mark All Read
          </button>
        )}
      </div>

      {notifications.length === 0 ? (
        <div className="aerm-card p-8 text-center text-sm text-[var(--ink-secondary)]">
          <Bell className="w-6 h-6 mx-auto mb-2 opacity-50" />
          No notifications yet.
        </div>
      ) : (
        <div className="space-y-2.5">
          {notifications.map((n) => (
            <button
              key={n.id}
              onClick={() => {
                if (!n.isRead) void markNotificationRead(n.id);
              }}
              className={`w-full text-left aerm-card p-4 space-y-1 transition ${
                n.isRead
                  ? 'opacity-80'
                  : 'border-l-4 border-l-[var(--primary)] bg-[var(--primary-soft)]/25'
              }`}
            >
              <div className="flex items-start justify-between gap-2">
                <div className="text-sm font-bold leading-snug">{n.title}</div>
                <span className="text-[11px] text-[var(--ink-secondary)] shrink-0">
                  {formatTimestamp(n.createdAt)}
                </span>
              </div>
              <p className="text-xs text-[var(--ink-secondary)] leading-relaxed">{n.body}</p>
            </button>
          ))}
        </div>
      )}
    </div>
  );
};

interface ProfileTabProps {
  darkMode: boolean;
  onToggleDarkMode: () => void;
}

export const ProfileTab: React.FC<ProfileTabProps> = ({ darkMode, onToggleDarkMode }) => {
  const {
    user,
    myMembership,
    isAdminOrOwner,
    memberships,
    tasks,
    meetings,
    announcements,
    feedPosts,
    retrySync,
    showToast,
  } = useAerm();

  const [displayName, setDisplayName] = useState(myMembership?.displayName || '');
  const [savingName, setSavingName] = useState(false);

  const [fullName, setFullName] = useState(myMembership?.displayName || '');
  const [phoneNumber, setPhoneNumber] = useState('');
  const [aadhaarNumber, setAadhaarNumber] = useState('');
  const [dob, setDob] = useState('');
  const [loadingPii, setLoadingPii] = useState(true);
  const [savingPii, setSavingPii] = useState(false);

  useEffect(() => {
    if (!myMembership) return;
    setDisplayName(myMembership.displayName);
    let active = true;
    loadPrivatePii(myMembership.uid)
      .then((pii) => {
        if (!active || !pii) return;
        setFullName(pii.fullName || myMembership.displayName);
        setPhoneNumber(pii.phoneNumber || '');
        setAadhaarNumber(pii.aadhaarNumber || '');
        setDob(pii.dateOfBirth || '');
      })
      .catch(() => {})
      .finally(() => {
        if (active) setLoadingPii(false);
      });
    return () => {
      active = false;
    };
  }, [myMembership]);

  const handleSaveName = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingName(true);
    try {
      await updateMyDisplayName(displayName);
      showToast('Display name updated!');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Update failed.', true);
    } finally {
      setSavingName(false);
    }
  };

  const handleSavePii = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!myMembership) return;
    setSavingPii(true);
    try {
      await savePrivatePii(myMembership, {
        fullName,
        phoneNumber,
        aadhaarNumber,
        dateOfBirth: dob,
      });
      showToast('Private profile details saved securely.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not save details.', true);
    } finally {
      setSavingPii(false);
    }
  };

  return (
    <div className="space-y-4">
      {/* Identity Card */}
      <div className="aerm-card p-5 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3.5">
          <div className="w-12 h-12 rounded-2xl bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center">
            <UserCircle2 className="w-7 h-7" />
          </div>
          <div>
            <div className="text-base font-bold">{myMembership?.displayName || user?.displayName}</div>
            <div className="text-xs text-[var(--ink-secondary)]">{user?.email}</div>
            <div className="flex flex-wrap items-center gap-1.5 mt-1">
              {myMembership && (
                <>
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                    {ROLE_LABELS[myMembership.role]}
                  </span>
                  <span className="font-mono-aerm px-2 py-0.5 rounded-full text-[10px] bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                    {myMembership.memberIdDisplay}
                  </span>
                  <span className="px-2 py-0.5 rounded-full text-[10px] bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                    {myMembership.teamName}
                  </span>
                </>
              )}
            </div>
          </div>
        </div>

        <button onClick={onToggleDarkMode} className="aerm-btn-secondary !min-h-[40px] text-xs">
          {darkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
          {darkMode ? 'Light Theme' : 'Dark Theme'}
        </button>
      </div>

      {/* Live Android <-> Web Sync Card */}
      <div className="aerm-card p-5 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Database className="w-4 h-4 text-[var(--primary)]" />
            <h3 className="text-sm font-bold">Live Sync Status (Android ↔ Web)</h3>
          </div>
          <button
            type="button"
            onClick={() => {
              retrySync();
              showToast('Refreshing live workspace data from Firestore...');
            }}
            className="aerm-btn-secondary !min-h-[36px] text-xs"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            Refresh Live Sync
          </button>
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-5 gap-2 text-center">
          {[
            { label: 'Members', count: memberships.length },
            { label: 'Tasks', count: tasks.length },
            { label: 'Meetings', count: meetings.length },
            { label: 'Notices', count: announcements.length },
            { label: 'Feed', count: feedPosts.length },
          ].map((stat) => (
            <div key={stat.label} className="rounded-xl bg-[var(--bg-subtle)] px-2.5 py-2">
              <div className="text-base font-bold text-[var(--ink)]">{stat.count}</div>
              <div className="text-[10px] font-semibold text-[var(--ink-secondary)]">{stat.label}</div>
            </div>
          ))}
        </div>

        <div className="text-[11px] text-[var(--ink-secondary)] space-y-1">
          <div className="font-mono-aerm break-all">
            Project: {firebaseProjectId} • DB: {FIRESTORE_DATABASE_ID}
          </div>
          {!isAdminOrOwner && (
            <p>
              Showing data for your signed-in account ({user?.email}) and assigned team (
              {myMembership?.teamName || 'Workspace'}). To view all organization data, sign in with
              the same Admin/Owner Google account used on the Android app.
            </p>
          )}
        </div>
      </div>

      {/* Display Name */}
      <form onSubmit={handleSaveName} className="aerm-card p-5 space-y-3">
        <h3 className="text-sm font-bold">Public Display Name</h3>
        <div className="flex flex-col sm:flex-row gap-2.5">
          <input
            className="aerm-input flex-1"
            value={displayName}
            onChange={(e) => setDisplayName(e.target.value)}
            required
          />
          <button type="submit" disabled={savingName} className="aerm-btn-primary text-xs shrink-0">
            {savingName ? 'Saving...' : 'Save Name'}
          </button>
        </div>
      </form>

      {/* Private PII Vault */}
      <form onSubmit={handleSavePii} className="aerm-card p-5 space-y-3">
        <div className="flex items-center gap-2">
          <ShieldCheck className="w-4 h-4 text-[var(--primary)]" />
          <h3 className="text-sm font-bold">Private Member Details (Zero-Trust Vault)</h3>
        </div>
        <p className="text-xs text-[var(--ink-secondary)]">
          Protected by Firestore rules — only visible to you and the Organization Owner/Admin.
        </p>
        {loadingPii ? (
          <p className="text-xs text-[var(--ink-secondary)]">Loading encrypted record...</p>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold mb-1">Full Legal Name</label>
              <input className="aerm-input" value={fullName} onChange={(e) => setFullName(e.target.value)} />
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Phone Number (10 digits)</label>
              <input
                className="aerm-input font-mono-aerm"
                value={phoneNumber}
                onChange={(e) => setPhoneNumber(e.target.value)}
                placeholder="9876543210"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Aadhaar Number (12 digits)</label>
              <input
                className="aerm-input font-mono-aerm"
                value={aadhaarNumber}
                onChange={(e) => setAadhaarNumber(e.target.value)}
                placeholder="123456789012"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Date of Birth</label>
              <input
                type="date"
                className="aerm-input"
                value={dob}
                onChange={(e) => setDob(e.target.value)}
              />
            </div>
          </div>
        )}
        <button type="submit" disabled={savingPii || loadingPii} className="aerm-btn-primary text-xs">
          {savingPii ? 'Saving...' : 'Save Private Details'}
        </button>
      </form>

      {/* Sign Out */}
      <button
        onClick={() => void signOutClean(user?.uid)}
        className="aerm-btn-secondary w-full text-[var(--danger)] border-[var(--danger)]/30 hover:border-[var(--danger)]"
      >
        <LogOut className="w-4 h-4" />
        Sign Out of AERM
      </button>
    </div>
  );
};
