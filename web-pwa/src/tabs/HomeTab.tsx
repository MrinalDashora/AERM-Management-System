import React, { useMemo } from 'react';
import {
  BellRing,
  CalendarClock,
  CheckCircle2,
  ChevronRight,
  Clock,
  Flame,
  ListChecks,
  Megaphone,
  ShieldCheck,
  Users,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { formatEpoch, formatTimestamp, ROLE_LABELS } from '../types/aerm';

export type NavTabId = 'home' | 'tasks' | 'pulse' | 'meets' | 'admin' | 'alerts' | 'profile';

interface HomeTabProps {
  onNavigate: (tab: NavTabId) => void;
}

export const HomeTab: React.FC<HomeTabProps> = ({ onNavigate }) => {
  const {
    myMembership,
    isOwner,
    isAdminOrOwner,
    tasks,
    meetings,
    announcements,
    memberships,
    unreadPriorityNotices,
    pushEnabled,
    enablePushNotifications,
  } = useAerm();

  const now = Date.now();

  const activeTasks = useMemo(
    () => tasks.filter((t) => t.status !== 'completed'),
    [tasks]
  );

  const urgentTasks = useMemo(
    () =>
      [...activeTasks]
        .sort((a, b) => (a.deadlineEpochMs || Number.MAX_SAFE_INTEGER) - (b.deadlineEpochMs || Number.MAX_SAFE_INTEGER))
        .slice(0, 4),
    [activeTasks]
  );

  const upcomingMeetings = useMemo(
    () =>
      meetings
        .filter((m) => m.status !== 'completed' && (m.scheduledAtEpochMs || 0) >= now - 60 * 60 * 1000)
        .sort((a, b) => a.scheduledAtEpochMs - b.scheduledAtEpochMs)
        .slice(0, 3),
    [meetings, now]
  );

  const activeMemberCount = useMemo(
    () => memberships.filter((m) => (m.accountStatus || 'active') === 'active').length,
    [memberships]
  );

  const latestNotices = useMemo(() => announcements.slice(0, 3), [announcements]);

  return (
    <div className="space-y-5">
      {/* Welcome Banner */}
      <div className="aerm-card p-5 bg-gradient-to-br from-[var(--primary-soft)]/70 via-[var(--bg-surface)] to-[var(--bg-surface)]">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="inline-flex items-center gap-2 text-xs font-semibold text-[var(--primary)]">
              <ShieldCheck className="w-4 h-4" />
              <span>
                {myMembership ? ROLE_LABELS[myMembership.role] : 'Member'} •{' '}
                {myMembership?.teamName || 'AERM Organization'}
              </span>
            </div>
            <h2 className="text-xl font-bold tracking-tight">
              Welcome back, {myMembership?.displayName || 'Team Member'}
            </h2>
            <p className="text-xs text-[var(--ink-secondary)]">
              {isOwner
                ? 'Owner Mode active — you receive all organization tasks, meetings, notices, approvals, and deadline alerts.'
                : 'Synced live with AERM Android & Firestore in real time.'}
            </p>
          </div>
          {!pushEnabled && (
            <button onClick={() => void enablePushNotifications()} className="aerm-btn-primary text-xs">
              <BellRing className="w-4 h-4" />
              Enable Instant Push
            </button>
          )}
        </div>
      </div>

      {/* Unread Priority Notice Alert Banner */}
      {unreadPriorityNotices.length > 0 && (
        <button
          onClick={() => onNavigate('pulse')}
          className="w-full text-left aerm-card p-4 border-[var(--priority)] bg-[var(--priority-soft)]/60 flex items-center gap-3 hover:opacity-95 transition"
        >
          <div className="w-10 h-10 rounded-xl bg-[var(--priority)] text-white flex items-center justify-center shrink-0">
            <BellRing className="w-5 h-5" />
          </div>
          <div className="flex-1 min-w-0">
            <div className="text-xs font-bold uppercase tracking-wider text-[var(--priority)]">
              {unreadPriorityNotices.length} Unread Priority Notice{unreadPriorityNotices.length > 1 ? 's' : ''}
            </div>
            <div className="text-sm font-semibold truncate">{unreadPriorityNotices[0].title}</div>
          </div>
          <ChevronRight className="w-5 h-5 text-[var(--priority)] shrink-0" />
        </button>
      )}

      {/* KPI Cards */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <button
          onClick={() => onNavigate('tasks')}
          className="aerm-card p-4 text-left hover:border-[var(--primary)] transition space-y-2"
        >
          <div className="w-9 h-9 rounded-xl bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center">
            <ListChecks className="w-4 h-4" />
          </div>
          <div>
            <div className="text-2xl font-bold font-mono-aerm">{activeTasks.length}</div>
            <div className="text-xs text-[var(--ink-secondary)] font-medium">Active Tasks</div>
          </div>
        </button>

        <button
          onClick={() => onNavigate('meets')}
          className="aerm-card p-4 text-left hover:border-[var(--primary)] transition space-y-2"
        >
          <div className="w-9 h-9 rounded-xl bg-[var(--warning-soft)] text-[var(--warning)] flex items-center justify-center">
            <CalendarClock className="w-4 h-4" />
          </div>
          <div>
            <div className="text-2xl font-bold font-mono-aerm">{upcomingMeetings.length}</div>
            <div className="text-xs text-[var(--ink-secondary)] font-medium">Upcoming Meets</div>
          </div>
        </button>

        <button
          onClick={() => onNavigate('pulse')}
          className="aerm-card p-4 text-left hover:border-[var(--primary)] transition space-y-2"
        >
          <div className="w-9 h-9 rounded-xl bg-[var(--priority-soft)] text-[var(--priority)] flex items-center justify-center">
            <Megaphone className="w-4 h-4" />
          </div>
          <div>
            <div className="text-2xl font-bold font-mono-aerm">{announcements.length}</div>
            <div className="text-xs text-[var(--ink-secondary)] font-medium">Notices &amp; Comms</div>
          </div>
        </button>

        <button
          onClick={() => onNavigate(isAdminOrOwner ? 'admin' : 'profile')}
          className="aerm-card p-4 text-left hover:border-[var(--primary)] transition space-y-2"
        >
          <div className="w-9 h-9 rounded-xl bg-[var(--success-soft)] text-[var(--success)] flex items-center justify-center">
            <Users className="w-4 h-4" />
          </div>
          <div>
            <div className="text-2xl font-bold font-mono-aerm">{activeMemberCount}</div>
            <div className="text-xs text-[var(--ink-secondary)] font-medium">Active Members</div>
          </div>
        </button>
      </div>

      {/* Main Split Columns */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {/* Urgent Deadlines */}
        <section className="aerm-card p-5 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold flex items-center gap-2">
              <Clock className="w-4 h-4 text-[var(--primary)]" />
              Upcoming Task Deadlines
            </h3>
            <button
              onClick={() => onNavigate('tasks')}
              className="text-xs font-semibold text-[var(--primary)] hover:underline"
            >
              View All
            </button>
          </div>
          {urgentTasks.length === 0 ? (
            <div className="rounded-xl bg-[var(--bg-subtle)] p-4 text-center text-xs text-[var(--ink-secondary)]">
              <CheckCircle2 className="w-5 h-5 mx-auto mb-1 text-[var(--success)]" />
              All active tasks are caught up!
            </div>
          ) : (
            <div className="space-y-2.5">
              {urgentTasks.map((t) => {
                const done = (t.checkpointDoneFlags || []).filter(Boolean).length;
                const total = (t.checkpointTitles || []).length || 1;
                const pct = Math.round((done / total) * 100);
                const overdue = t.deadlineEpochMs > 0 && t.deadlineEpochMs < now;
                return (
                  <button
                    key={t.id}
                    onClick={() => onNavigate('tasks')}
                    className="w-full text-left rounded-xl bg-[var(--bg-subtle)] p-3.5 hover:border-[var(--primary)] border border-transparent transition space-y-2"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="flex items-center gap-1.5">
                          {t.isPriority && <Flame className="w-3.5 h-3.5 text-[var(--priority)] shrink-0" />}
                          <span className="text-sm font-semibold truncate">{t.title}</span>
                        </div>
                        <div className="text-xs text-[var(--ink-secondary)] mt-0.5">
                          {t.teamName} • {t.assigneeNames.join(', ') || 'Team-wide'}
                        </div>
                      </div>
                      <span
                        className={`text-[11px] font-semibold px-2 py-0.5 rounded-full shrink-0 ${
                          overdue
                            ? 'bg-[var(--danger-soft)] text-[var(--danger)]'
                            : 'bg-[var(--primary-soft)] text-[var(--primary)]'
                        }`}
                      >
                        {formatEpoch(t.deadlineEpochMs)}
                      </span>
                    </div>
                    <div className="h-1.5 rounded-full bg-[var(--border)] overflow-hidden">
                      <div
                        className="h-full rounded-full bg-[var(--primary)] transition-all"
                        style={{ width: `${pct}%` }}
                      />
                    </div>
                  </button>
                );
              })}
            </div>
          )}
        </section>

        {/* Next Meetings & Recent Comms */}
        <section className="space-y-4">
          <div className="aerm-card p-5 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold flex items-center gap-2">
                <CalendarClock className="w-4 h-4 text-[var(--warning)]" />
                Next Meetings
              </h3>
              <button
                onClick={() => onNavigate('meets')}
                className="text-xs font-semibold text-[var(--primary)] hover:underline"
              >
                Open Meets
              </button>
            </div>
            {upcomingMeetings.length === 0 ? (
              <p className="rounded-xl bg-[var(--bg-subtle)] p-4 text-xs text-[var(--ink-secondary)] text-center">
                No upcoming meetings scheduled.
              </p>
            ) : (
              <div className="space-y-2">
                {upcomingMeetings.map((m) => (
                  <button
                    key={m.id}
                    onClick={() => onNavigate('meets')}
                    className="w-full text-left rounded-xl bg-[var(--bg-subtle)] p-3 flex items-center justify-between gap-2 hover:border-[var(--primary)] border border-transparent transition"
                  >
                    <div className="min-w-0">
                      <div className="text-sm font-semibold truncate">{m.subject}</div>
                      <div className="text-xs text-[var(--ink-secondary)]">
                        {m.targetTeamName} • {formatEpoch(m.scheduledAtEpochMs)}
                      </div>
                    </div>
                    <ChevronRight className="w-4 h-4 text-[var(--ink-secondary)] shrink-0" />
                  </button>
                ))}
              </div>
            )}
          </div>

          <div className="aerm-card p-5 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold flex items-center gap-2">
                <Megaphone className="w-4 h-4 text-[var(--priority)]" />
                Latest Notices &amp; Announcements
              </h3>
              <button
                onClick={() => onNavigate('pulse')}
                className="text-xs font-semibold text-[var(--primary)] hover:underline"
              >
                Open Pulse
              </button>
            </div>
            {latestNotices.length === 0 ? (
              <p className="rounded-xl bg-[var(--bg-subtle)] p-4 text-xs text-[var(--ink-secondary)] text-center">
                No announcements posted yet.
              </p>
            ) : (
              <div className="space-y-2">
                {latestNotices.map((a) => (
                  <button
                    key={a.id}
                    onClick={() => onNavigate('pulse')}
                    className="w-full text-left rounded-xl bg-[var(--bg-subtle)] p-3 space-y-1 hover:border-[var(--primary)] border border-transparent transition"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-sm font-semibold truncate">{a.title}</span>
                      {a.isPriorityNotice && (
                        <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-[var(--priority-soft)] text-[var(--priority)] shrink-0">
                          PRIORITY
                        </span>
                      )}
                    </div>
                    <div className="text-xs text-[var(--ink-secondary)] truncate">
                      {a.authorName} • {formatTimestamp(a.createdAt)}
                    </div>
                  </button>
                ))}
              </div>
            )}
          </div>
        </section>
      </div>
    </div>
  );
};
