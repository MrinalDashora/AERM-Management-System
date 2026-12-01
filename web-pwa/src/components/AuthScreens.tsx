import React, { useEffect, useState } from 'react';
import { ShieldAlert, PauseCircle, Ban, Wrench, LogOut, KeyRound, Sparkles, RefreshCw, AlertCircle } from 'lucide-react';
import { signInWithGoogle, signOutClean } from '../lib/firebase';
import { claimMemberSlot, findAssignedSlotsForUser } from '../lib/repository';
import { useAerm } from '../context/AermContext';
import type { MemberSlot } from '../types/aerm';

export const FirebaseConfigMissingScreen: React.FC = () => (
  <div className="min-h-screen flex items-center justify-center p-6">
    <div className="aerm-card max-w-md w-full p-6 space-y-4">
      <div className="flex items-center gap-3">
        <img src="/logo.png" alt="AERM" className="w-11 h-11 rounded-2xl" />
        <div>
          <h1 className="text-lg font-bold">AERM Web PWA Setup</h1>
          <p className="text-xs text-[var(--ink-secondary)]">Firebase Web App env vars required</p>
        </div>
      </div>
      <p className="text-sm text-[var(--ink-secondary)] leading-relaxed">
        Add <span className="font-mono-aerm text-xs">VITE_FIREBASE_API_KEY</span> and{' '}
        <span className="font-mono-aerm text-xs">VITE_FIREBASE_APP_ID</span> in your Vercel Project Environment
        Variables (see <span className="font-mono-aerm text-xs">web-pwa/.env.example</span>) and redeploy.
      </p>
    </div>
  </div>
);

export const GoogleSignInScreen: React.FC = () => {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const handleSignIn = async () => {
    setBusy(true);
    setError('');
    try {
      await signInWithGoogle();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Google Sign-In failed.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="min-h-screen flex items-center justify-center p-6 safe-top safe-bottom">
      <div className="aerm-card max-w-md w-full p-7 space-y-6 shadow-xl">
        <div className="flex flex-col items-center text-center space-y-3">
          <img src="/logo.png" alt="AERM" className="w-16 h-16 rounded-2xl shadow-md" />
          <div>
            <h1 className="text-2xl font-bold tracking-tight">AERM Workspace</h1>
            <p className="text-sm text-[var(--ink-secondary)] mt-1">
              Synchronized iOS &amp; Web companion calibrated live with AERM Android
            </p>
          </div>
        </div>

        <div className="rounded-xl bg-[var(--bg-subtle)] p-4 space-y-2 text-xs text-[var(--ink-secondary)]">
          <div className="flex items-center gap-2 text-[var(--ink)] font-semibold">
            <Sparkles className="w-4 h-4 text-[var(--primary)]" />
            <span>Real-Time Team Operations</span>
          </div>
          <p>Sign in with the same Google account you use in AERM to access tasks, meetings, priority notices, and approvals.</p>
        </div>

        {error && (
          <div className="rounded-xl border border-red-500/30 bg-[var(--danger-soft)] p-3 text-xs text-[var(--danger)]">
            {error}
          </div>
        )}

        <button onClick={handleSignIn} disabled={busy} className="aerm-btn-primary w-full">
          {busy ? 'Signing in...' : 'Sign in with Google'}
        </button>
      </div>
    </div>
  );
};

export const ClaimMemberIdScreen: React.FC = () => {
  const { user, showToast, applyClaimedMembership, retrySync } = useAerm();
  const [memberId, setMemberId] = useState('');
  const [displayName, setDisplayName] = useState(user?.displayName || '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [suggestedSlots, setSuggestedSlots] = useState<MemberSlot[]>([]);

  useEffect(() => {
    if (!user) return;
    let active = true;
    findAssignedSlotsForUser(user.email || '', user.uid)
      .then((slots) => {
        if (!active) return;
        setSuggestedSlots(slots);
        if (slots.length === 1 && !memberId) {
          setMemberId(slots[0].memberIdDisplay || slots[0].memberIdNormalized);
        }
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [user]);

  const handleClaim = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!user) return;
    setBusy(true);
    setError('');
    try {
      const claimed = await claimMemberSlot({
        rawMemberId: memberId,
        displayName: displayName || user.displayName || 'Member',
        email: user.email || '',
      });
      applyClaimedMembership(claimed);
      showToast('Member ID verified! Welcome to AERM.');
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Could not verify Member ID.';
      setError(msg);
      showToast(msg, true);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="min-h-screen flex items-center justify-center p-6 safe-top safe-bottom">
      <form onSubmit={handleClaim} className="aerm-card max-w-md w-full p-6 space-y-4">
        <div className="flex items-center gap-3">
          <div className="w-11 h-11 rounded-2xl bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center shrink-0">
            <KeyRound className="w-5 h-5" />
          </div>
          <div className="min-w-0">
            <h2 className="text-lg font-bold">Activate Your Member ID</h2>
            <p className="text-xs text-[var(--ink-secondary)] truncate">{user?.email}</p>
          </div>
        </div>
        <p className="text-sm text-[var(--ink-secondary)]">
          Enter the Member ID issued by your AERM Admin to link this account to your team.
        </p>

        {suggestedSlots.length > 0 && (
          <div className="rounded-xl border border-[var(--primary)]/30 bg-[var(--primary-soft)]/50 p-3 space-y-2">
            <div className="text-xs font-bold text-[var(--primary)]">
              Assigned Invite Found for Your Email
            </div>
            <div className="flex flex-wrap gap-2">
              {suggestedSlots.map((slot) => (
                <button
                  key={slot.id}
                  type="button"
                  onClick={() => {
                    setMemberId(slot.memberIdDisplay || slot.memberIdNormalized);
                    setError('');
                  }}
                  className="px-3 py-1.5 rounded-lg bg-[var(--bg-surface)] border border-[var(--primary)]/40 text-xs font-semibold hover:bg-[var(--primary)] hover:text-white transition"
                >
                  {slot.memberIdDisplay || slot.memberIdNormalized} • {slot.teamName}
                </button>
              ))}
            </div>
          </div>
        )}

        <div className="space-y-3">
          <div>
            <label className="block text-xs font-semibold mb-1">Member ID</label>
            <input
              className="aerm-input font-mono-aerm"
              placeholder="Enter your Member ID"
              value={memberId}
              onChange={(e) => {
                setMemberId(e.target.value);
                if (error) setError('');
              }}
              autoCapitalize="off"
              autoCorrect="off"
              autoComplete="off"
              spellCheck={false}
              required
            />
          </div>
          <div>
            <label className="block text-xs font-semibold mb-1">Display Name</label>
            <input
              className="aerm-input"
              placeholder="Your full name"
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              required
            />
          </div>
        </div>

        {error && (
          <div className="rounded-xl border border-[var(--danger)]/40 bg-[var(--danger-soft)] p-3 flex items-start gap-2 text-xs text-[var(--danger)] leading-relaxed">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        <button type="submit" disabled={busy} className="aerm-btn-primary w-full">
          {busy ? 'Verifying...' : 'Join AERM Workspace'}
        </button>

        <div className="grid grid-cols-2 gap-2">
          <button
            type="button"
            onClick={retrySync}
            className="aerm-btn-secondary w-full text-xs"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            Retry Sync
          </button>
          <button
            type="button"
            onClick={() => signOutClean(user?.uid)}
            className="aerm-btn-secondary w-full text-xs"
          >
            <LogOut className="w-3.5 h-3.5" />
            Sign Out
          </button>
        </div>
      </form>
    </div>
  );
};

export const SyncErrorScreen: React.FC<{ error: string }> = ({ error }) => {
  const { user, retrySync } = useAerm();
  const isQuotaError =
    error.toLowerCase().includes('resource-exhausted') || error.toLowerCase().includes('quota exceeded');

  return (
    <div className="min-h-screen flex items-center justify-center p-6 safe-top safe-bottom">
      <div className="aerm-card max-w-md w-full p-6 space-y-4">
        <div className="flex items-center gap-3">
          <div className="w-11 h-11 rounded-2xl bg-[var(--danger-soft)] text-[var(--danger)] flex items-center justify-center shrink-0">
            <AlertCircle className="w-5 h-5" />
          </div>
          <div className="min-w-0">
            <h2 className="text-lg font-bold">
              {isQuotaError ? 'Daily Database Quota Reached' : 'Could Not Sync Workspace'}
            </h2>
            <p className="text-xs text-[var(--ink-secondary)] truncate">{user?.email}</p>
          </div>
        </div>
        <div className="rounded-xl border border-[var(--danger)]/30 bg-[var(--danger-soft)] p-3 text-xs text-[var(--danger)] break-words leading-relaxed">
          {error}
        </div>
        <p className="text-xs text-[var(--ink-secondary)] leading-relaxed">
          {isQuotaError
            ? 'Your Firebase Spark (free) daily read/write quota is exhausted. It resets automatically at Midnight Pacific Time (1:30 PM IST in winter / 12:30 PM IST in summer), or you can switch to the Firebase Blaze plan in Firebase Console for immediate access.'
            : 'If you are using an Ad Blocker (like Adblock Plus), pause it for this site and tap Retry Sync. Also verify your Vercel Firebase environment variables match the AERM project.'}
        </p>
        <div className="grid grid-cols-2 gap-2">
          <button onClick={retrySync} className="aerm-btn-primary w-full text-xs">
            <RefreshCw className="w-4 h-4" />
            Retry Sync
          </button>
          <button onClick={() => signOutClean(user?.uid)} className="aerm-btn-secondary w-full text-xs">
            <LogOut className="w-4 h-4" />
            Sign Out
          </button>
        </div>
      </div>
    </div>
  );
};

export const AccountGateScreen: React.FC<{ mode: 'inactive' | 'suspended' | 'maintenance'; message?: string }> = ({
  mode,
  message,
}) => {
  const { user } = useAerm();
  const cfg = {
    inactive: {
      icon: PauseCircle,
      badge: 'ACCOUNT INACTIVE',
      title: 'Your Account Is Inactive',
      body: 'You cannot access AERM right now. You will still receive workspace notifications and emails. Please contact your Organization Owner or Admin to reactivate your account.',
      accent: 'text-[var(--warning)] bg-[var(--warning-soft)]',
    },
    suspended: {
      icon: Ban,
      badge: 'ACCOUNT SUSPENDED',
      title: 'Access Suspended',
      body: 'Your account has been suspended by the Organization Owner. Workspace access, push notifications, and emails are disabled.',
      accent: 'text-[var(--danger)] bg-[var(--danger-soft)]',
    },
    maintenance: {
      icon: Wrench,
      badge: 'MAINTENANCE MODE',
      title: 'AERM Is Under Maintenance',
      body: message || 'The Tech Team is performing scheduled maintenance. Please check back shortly.',
      accent: 'text-[var(--primary)] bg-[var(--primary-soft)]',
    },
  }[mode];
  const Icon = cfg.icon;

  return (
    <div className="min-h-screen flex items-center justify-center p-6 safe-top safe-bottom">
      <div className="aerm-card max-w-md w-full p-7 text-center space-y-5">
        <div className={`w-14 h-14 mx-auto rounded-2xl flex items-center justify-center ${cfg.accent}`}>
          <Icon className="w-7 h-7" />
        </div>
        <span className={`inline-block px-3 py-1 rounded-full text-[11px] font-bold tracking-wider ${cfg.accent}`}>
          {cfg.badge}
        </span>
        <div className="space-y-2">
          <h2 className="text-xl font-bold">{cfg.title}</h2>
          <p className="text-sm text-[var(--ink-secondary)] leading-relaxed">{cfg.body}</p>
        </div>
        <button onClick={() => signOutClean(user?.uid)} className="aerm-btn-secondary w-full">
          <LogOut className="w-4 h-4" />
          Sign Out
        </button>
      </div>
    </div>
  );
};

export const EmptyLoadingScreen: React.FC = () => (
  <div className="min-h-screen flex flex-col items-center justify-center gap-3 p-6">
    <img src="/logo.png" alt="AERM" className="w-12 h-12 rounded-2xl animate-pulse" />
    <div className="flex items-center gap-2 text-sm text-[var(--ink-secondary)]">
      <ShieldAlert className="w-4 h-4 text-[var(--primary)]" />
      <span>Syncing AERM Workspace...</span>
    </div>
  </div>
);
