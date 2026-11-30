import React, { useState } from 'react';
import { BellRing, CheckCircle2, Share, X } from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { acknowledgePriorityNotice } from '../lib/repository';
import { isIosDevice, isStandalonePwa } from '../lib/firebase';
import { formatTimestamp } from '../types/aerm';

export const PriorityNoticeModal: React.FC = () => {
  const { unreadPriorityNotices, showToast } = useAerm();
  const [busy, setBusy] = useState(false);

  if (unreadPriorityNotices.length === 0) return null;
  const notice = unreadPriorityNotices[0];

  const handleAck = async () => {
    setBusy(true);
    try {
      await acknowledgePriorityNotice(notice.id);
      showToast('Priority notice marked as seen.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not acknowledge notice.', true);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="aerm-card max-w-md w-full p-6 space-y-4 border-2 border-[var(--priority)] shadow-2xl">
        <div className="flex items-center gap-3">
          <div className="w-11 h-11 rounded-2xl bg-[var(--priority-soft)] text-[var(--priority)] flex items-center justify-center shrink-0">
            <BellRing className="w-5 h-5" />
          </div>
          <div className="min-w-0">
            <span className="text-[11px] font-bold uppercase tracking-wider text-[var(--priority)]">
              Priority Notice • {notice.targetTeamName}
            </span>
            <h3 className="text-lg font-bold leading-snug">{notice.title}</h3>
          </div>
        </div>
        <p className="text-sm leading-relaxed whitespace-pre-wrap">{notice.body}</p>
        <div className="text-xs text-[var(--ink-secondary)]">
          From <span className="font-semibold text-[var(--ink)]">{notice.authorName}</span> •{' '}
          {formatTimestamp(notice.createdAt)}
        </div>
        <button onClick={handleAck} disabled={busy} className="aerm-btn-primary w-full">
          <CheckCircle2 className="w-4 h-4" />
          {busy ? 'Confirming...' : `Mark as Seen (${unreadPriorityNotices.length} remaining)`}
        </button>
      </div>
    </div>
  );
};

export const IosInstallBanner: React.FC = () => {
  const [dismissed, setDismissed] = useState(false);
  if (dismissed || !isIosDevice() || isStandalonePwa()) return null;

  return (
    <div className="mb-4 rounded-2xl border border-[var(--primary)]/30 bg-[var(--primary-soft)]/60 p-3.5 flex items-start gap-3">
      <div className="w-9 h-9 rounded-xl bg-[var(--primary)] text-white flex items-center justify-center shrink-0">
        <Share className="w-4 h-4" />
      </div>
      <div className="flex-1 min-w-0 text-xs leading-relaxed">
        <div className="font-bold text-[var(--ink)]">Install AERM on iPhone for Instant Lock Screen Alerts</div>
        <p className="text-[var(--ink-secondary)] mt-0.5">
          Tap Safari&apos;s <span className="font-semibold text-[var(--ink)]">Share</span> button below, then choose{' '}
          <span className="font-semibold text-[var(--ink)]">Add to Home Screen</span> to run AERM full-screen with push notifications.
        </p>
      </div>
      <button
        onClick={() => setDismissed(true)}
        aria-label="Dismiss install banner"
        className="p-1.5 rounded-lg text-[var(--ink-secondary)] hover:text-[var(--ink)]"
      >
        <X className="w-4 h-4" />
      </button>
    </div>
  );
};
