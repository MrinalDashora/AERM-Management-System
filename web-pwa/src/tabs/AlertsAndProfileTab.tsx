import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Bell,
  BellRing,
  CalendarOff,
  Camera,
  CheckCheck,
  ChevronRight,
  Database,
  LogOut,
  Moon,
  RefreshCw,
  Send,
  ShieldCheck,
  Sun,
  Trash2,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { signOutClean } from '../lib/firebase';
import {
  compressImageFileToBase64,
  loadPrivatePii,
  markAllNotificationsRead,
  markNotificationRead,
  savePrivatePii,
  sendSelfTestPush,
  updateMyDisplayName,
  updateMyProfilePhoto,
} from '../lib/repository';
import {
  formatTimestamp,
  getActiveLeaveForMember,
  hasMixedTeamRoles,
  memberTeamPairs,
  memberUidOf,
  ROLE_LABELS,
  todayDateKey,
  type WorkspaceNotification,
} from '../types/aerm';
import { MemberAvatar } from '../components/MemberAvatar';

interface AlertsTabProps {
  onOpenNotification: (notification: WorkspaceNotification) => void;
}

export const AlertsTab: React.FC<AlertsTabProps> = ({ onOpenNotification }) => {
  const {
    user,
    notifications,
    unreadNotificationsCount,
    pushEnabled,
    pushReason,
    enablePushNotifications,
    showToast,
  } = useAerm();

  const [markingAll, setMarkingAll] = useState(false);
  const [testingPush, setTestingPush] = useState(false);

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

  const handleSendTestPush = async () => {
    if (!user) return;
    setTestingPush(true);
    try {
      const res = await sendSelfTestPush(user.uid);
      if (res.sent > 0) {
        showToast(
          `Test push sent to ${res.sent} device${res.sent === 1 ? '' : 's'}! Lock screen or minimize browser to verify.`
        );
      } else if (res.errors.length > 0) {
        showToast(`Push rejected by FCM: ${res.errors[0]}`, true);
      } else {
        showToast(
          `0 devices registered (${res.targetedDevices} found). Tap Re-sync Device and try again.`,
          true
        );
      }
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Test push failed.', true);
    } finally {
      setTestingPush(false);
    }
  };

  return (
    <div className="space-y-4">
      {/* Instant Web Push Card */}
      <div className="aerm-card p-5 space-y-3 bg-gradient-to-r from-[var(--primary-soft)]/70 to-[var(--bg-surface)]">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-start gap-3">
            <div className="w-10 h-10 rounded-xl bg-[var(--primary)] text-white flex items-center justify-center shrink-0">
              <BellRing className="w-5 h-5" />
            </div>
            <div>
              <div className="flex items-center gap-2 flex-wrap">
                <h3 className="text-sm font-bold">Lock-Screen &amp; Background Alerts</h3>
                {pushEnabled ? (
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--success-soft)] text-[var(--success)]">
                    Active
                  </span>
                ) : (
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--warning-soft)] text-[var(--warning)]">
                    Not Active
                  </span>
                )}
              </div>
              <p className="text-xs text-[var(--ink-secondary)] mt-0.5">
                {pushEnabled
                  ? 'Active on this device — you will receive lock-screen & closed-app alerts when tasks, meetings, leaves, or notices arrive.'
                  : pushReason ||
                    'Enable instant lock-screen alerts on iPhone (installed via Add to Home Screen), Android, or desktop browser.'}
              </p>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={() => void enablePushNotifications()}
              className={pushEnabled ? 'aerm-btn-secondary !min-h-[38px] text-xs' : 'aerm-btn-primary text-xs'}
            >
              <BellRing className="w-3.5 h-3.5" />
              {pushEnabled ? 'Re-sync Device' : 'Enable Instant Alerts'}
            </button>
            {pushEnabled && (
              <button
                type="button"
                disabled={testingPush}
                onClick={() => void handleSendTestPush()}
                className="aerm-btn-primary !min-h-[38px] text-xs"
              >
                <Send className="w-3.5 h-3.5" />
                {testingPush ? 'Sending...' : 'Test Push'}
              </button>
            )}
          </div>
        </div>
      </div>

      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-lg font-bold">Notifications</h2>
          <p className="text-xs text-[var(--ink-secondary)]">
            {unreadNotificationsCount} unread of {notifications.length} • Tap any alert to jump straight to it
          </p>
        </div>
        {unreadNotificationsCount > 0 && (
          <button
            type="button"
            onClick={() => void handleMarkAll()}
            disabled={markingAll}
            className="aerm-btn-secondary !min-h-[38px] text-xs"
          >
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
              type="button"
              onClick={() => {
                if (!n.isRead) void markNotificationRead(n.id);
                onOpenNotification(n);
              }}
              className={`w-full text-left aerm-card p-4 flex items-center justify-between gap-3 hover:border-[var(--primary)] transition ${
                n.isRead
                  ? 'opacity-80'
                  : 'border-l-4 border-l-[var(--primary)] bg-[var(--primary-soft)]/25'
              }`}
            >
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex items-start justify-between gap-2">
                  <div className="text-sm font-bold leading-snug">{n.title}</div>
                  <span className="text-[11px] text-[var(--ink-secondary)] shrink-0">
                    {formatTimestamp(n.createdAt)}
                  </span>
                </div>
                <p className="text-xs text-[var(--ink-secondary)] leading-relaxed">{n.body}</p>
              </div>
              <ChevronRight className="w-4 h-4 text-[var(--ink-secondary)] shrink-0" />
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
    teams,
    memberships,
    tasks,
    meetings,
    announcements,
    feedPosts,
    leaveRequests,
    retrySync,
    showToast,
  } = useAerm();

  const [displayName, setDisplayName] = useState(myMembership?.displayName || '');
  const [savingName, setSavingName] = useState(false);

  const [updatingPhoto, setUpdatingPhoto] = useState(false);
  const photoInputRef = useRef<HTMLInputElement | null>(null);

  const [fullName, setFullName] = useState(myMembership?.displayName || '');
  const [phoneNumber, setPhoneNumber] = useState('');
  const [aadhaarNumber, setAadhaarNumber] = useState('');
  const [dob, setDob] = useState('');
  const [loadingPii, setLoadingPii] = useState(true);
  const [savingPii, setSavingPii] = useState(false);

  const myUid = memberUidOf(myMembership) || user?.uid || '';
  const todayKey = todayDateKey();

  const myActiveLeave = useMemo(
    () => (myUid ? getActiveLeaveForMember(myUid, leaveRequests, todayKey) : null),
    [myUid, leaveRequests, todayKey]
  );

  const myTeamPairs = useMemo(
    () => (myMembership ? memberTeamPairs(myMembership, teams) : []),
    [myMembership, teams]
  );

  const myDesignations = useMemo(() => {
    const raw = myMembership?.designation || '';
    return raw
      .split(/[,/|•]+/)
      .map((s) => s.trim())
      .filter(Boolean);
  }, [myMembership?.designation]);

  useEffect(() => {
    if (!myMembership) return;
    setDisplayName(myMembership.displayName);
    let active = true;
    loadPrivatePii(memberUidOf(myMembership))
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

  const handlePhotoSelected = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      showToast('Please select an image file (JPG, PNG, WebP).', true);
      return;
    }
    setUpdatingPhoto(true);
    try {
      const base64 = await compressImageFileToBase64(file);
      await updateMyProfilePhoto(base64);
      showToast('Profile photo updated! Synced across Web & Android.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to upload profile photo.', true);
    } finally {
      setUpdatingPhoto(false);
    }
  };

  const handleRemovePhoto = async () => {
    if (!window.confirm('Remove your profile photo?')) return;
    setUpdatingPhoto(true);
    try {
      await updateMyProfilePhoto(null);
      showToast('Profile photo removed.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not remove photo.', true);
    } finally {
      setUpdatingPhoto(false);
    }
  };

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

  const mixedRoles = hasMixedTeamRoles(myMembership);

  return (
    <div className="space-y-4">
      {/* Identity & Profile Photo Card */}
      <div className="aerm-card p-5 space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="flex items-start gap-4 min-w-0">
            <div className="relative shrink-0">
              <MemberAvatar
                member={myMembership}
                name={myMembership?.displayName || user?.displayName || 'AE'}
                size="xl"
                onLeave={Boolean(myActiveLeave)}
              />
              <input
                ref={photoInputRef}
                type="file"
                accept="image/*"
                className="hidden"
                onChange={handlePhotoSelected}
              />
              <button
                type="button"
                disabled={updatingPhoto}
                onClick={() => photoInputRef.current?.click()}
                aria-label="Change profile photo"
                className="absolute -bottom-1 -right-1 w-8 h-8 rounded-full bg-[var(--primary)] text-white shadow-md flex items-center justify-center hover:opacity-90 transition"
              >
                <Camera className="w-4 h-4" />
              </button>
            </div>

            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                <div className="text-base font-bold truncate">
                  {myMembership?.displayName || user?.displayName}
                </div>
                {myActiveLeave && (
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--warning)] text-white">
                    <CalendarOff className="w-3 h-3" />
                    ON LEAVE until {myActiveLeave.endDateKey}
                  </span>
                )}
              </div>
              <div className="text-xs text-[var(--ink-secondary)] truncate">{user?.email}</div>
              <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
                {myMembership && (
                  <>
                    <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                      {ROLE_LABELS[myMembership.role]}
                    </span>
                    <span className="font-mono-aerm px-2 py-0.5 rounded-full text-[10px] bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                      {myMembership.memberIdDisplay}
                    </span>
                    {myDesignations.map((d) => (
                      <span
                        key={d}
                        className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-[var(--bg-subtle)] text-[var(--ink)] border border-[var(--border)]"
                      >
                        {d}
                      </span>
                    ))}
                  </>
                )}
              </div>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              disabled={updatingPhoto}
              onClick={() => photoInputRef.current?.click()}
              className="aerm-btn-secondary !min-h-[38px] text-xs"
            >
              <Camera className="w-3.5 h-3.5" />
              {updatingPhoto
                ? 'Uploading...'
                : myMembership?.photoBase64
                ? 'Change Photo'
                : 'Upload Photo'}
            </button>
            {myMembership?.photoBase64 && (
              <button
                type="button"
                disabled={updatingPhoto}
                onClick={() => void handleRemovePhoto()}
                aria-label="Remove profile photo"
                className="aerm-btn-secondary !min-h-[38px] !px-2.5 text-xs text-[var(--danger)]"
              >
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            )}
            <button
              type="button"
              onClick={onToggleDarkMode}
              className="aerm-btn-secondary !min-h-[38px] text-xs"
            >
              {darkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
              {darkMode ? 'Light' : 'Dark'}
            </button>
          </div>
        </div>

        {/* Team-Scoped Role Badges */}
        {myTeamPairs.length > 0 && (
          <div className="pt-2 border-t border-[var(--border)] space-y-1.5">
            <div className="text-[11px] font-semibold text-[var(--ink-secondary)]">
              {mixedRoles ? 'Teams & Scoped Roles' : 'Assigned Teams'}
            </div>
            <div className="flex flex-wrap gap-1.5">
              {myTeamPairs.map((pair) => (
                <span
                  key={pair.teamId}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-xl text-xs bg-[var(--bg-subtle)] border border-[var(--border)]"
                >
                  <span className="font-semibold text-[var(--ink)]">{pair.teamName}</span>
                  <span className="px-1.5 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                    {ROLE_LABELS[pair.role]}
                  </span>
                </span>
              ))}
            </div>
          </div>
        )}
      </div>

      {/* Live Sync Overview Card (Clean — zero technical project/DB IDs) */}
      <div className="aerm-card p-5 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Database className="w-4 h-4 text-[var(--primary)]" />
            <h3 className="text-sm font-bold">Live Workspace Sync</h3>
          </div>
          <button
            type="button"
            onClick={() => {
              retrySync();
              showToast('Refreshing live workspace data...');
            }}
            className="aerm-btn-secondary !min-h-[36px] text-xs"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            Refresh Sync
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
              <div className="text-[10px] font-semibold text-[var(--ink-secondary)]">
                {stat.label}
              </div>
            </div>
          ))}
        </div>

        {!isAdminOrOwner && (
          <p className="text-[11px] text-[var(--ink-secondary)]">
            Synced live with AERM Android for {user?.email} ({myMembership?.teamName || 'Workspace'}).
          </p>
        )}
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
          <button
            type="submit"
            disabled={savingName}
            className="aerm-btn-primary text-xs shrink-0"
          >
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
          Only visible to you and the Organization Owner/Admin.
        </p>
        {loadingPii ? (
          <p className="text-xs text-[var(--ink-secondary)]">Loading private record...</p>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold mb-1">Full Legal Name</label>
              <input
                className="aerm-input"
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
              />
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
              <label className="block text-xs font-semibold mb-1">
                Aadhaar Number (12 digits)
              </label>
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
        <button
          type="submit"
          disabled={savingPii || loadingPii}
          className="aerm-btn-primary text-xs"
        >
          {savingPii ? 'Saving...' : 'Save Private Details'}
        </button>
      </form>

      {/* Sign Out */}
      <button
        type="button"
        onClick={() => void signOutClean(user?.uid)}
        className="aerm-btn-secondary w-full text-[var(--danger)] border-[var(--danger)]/30 hover:border-[var(--danger)]"
      >
        <LogOut className="w-4 h-4" />
        Sign Out of AERM
      </button>
    </div>
  );
};
