import React, { useMemo, useState } from 'react';
import {
  BellRing,
  CalendarClock,
  CalendarOff,
  CheckCircle2,
  ChevronRight,
  Clock,
  Download,
  Eye,
  FileText,
  Flame,
  Layers,
  ListChecks,
  Megaphone,
  ShieldCheck,
  Users,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { downloadMeetingMomFile, triggerBrowserDownload } from '../lib/repository';
import {
  belongsToTeam,
  formatEpoch,
  formatTimestamp,
  getActiveLeaveForMember,
  memberUidOf,
  ROLE_LABELS,
  todayDateKey,
  type DownloadedDocument,
  type WorkspaceMembership,
} from '../types/aerm';
import { DocumentPreviewModal } from '../components/DocumentPreviewModal';
import { MemberAvatar } from '../components/MemberAvatar';
import { MemberProfileModal } from '../components/MemberProfileModal';
import { TeamDetailModal } from '../components/TeamDetailModal';

export type NavTabId =
  | 'home'
  | 'tasks'
  | 'directory'
  | 'pulse'
  | 'meets'
  | 'admin'
  | 'alerts'
  | 'profile';

interface HomeTabProps {
  onNavigate: (tab: NavTabId) => void;
  onOpenTask?: (taskId: string) => void;
  onOpenMeeting?: (meetingId: string) => void;
  onOpenTeam?: (teamId: string) => void;
  onOpenLeave?: () => void;
}

export const HomeTab: React.FC<HomeTabProps> = ({
  onNavigate,
  onOpenTask,
  onOpenMeeting,
  onOpenTeam,
  onOpenLeave,
}) => {
  const {
    myMembership,
    isOwner,
    teams,
    tasks,
    meetings,
    announcements,
    memberships,
    leaveRequests,
    unreadPriorityNotices,
    pushEnabled,
    enablePushNotifications,
    showToast,
  } = useAerm();

  const [selectedMember, setSelectedMember] = useState<WorkspaceMembership | null>(null);
  const [selectedTeamId, setSelectedTeamId] = useState<string | null>(null);
  const [previewDoc, setPreviewDoc] = useState<DownloadedDocument | null>(null);
  const [loadingMomId, setLoadingMomId] = useState<string | null>(null);

  const now = Date.now();
  const todayKey = todayDateKey();

  const activeTasks = useMemo(
    () => tasks.filter((t) => t.status !== 'completed'),
    [tasks]
  );

  const urgentTasks = useMemo(
    () =>
      [...activeTasks]
        .sort(
          (a, b) =>
            (a.deadlineEpochMs || Number.MAX_SAFE_INTEGER) -
            (b.deadlineEpochMs || Number.MAX_SAFE_INTEGER)
        )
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

  const recentMomMeetings = useMemo(
    () =>
      meetings
        .filter((m) => Boolean(m.hasMomAttachment || m.momFileName))
        .slice(0, 3),
    [meetings]
  );

  const activeMemberCount = useMemo(
    () => memberships.filter((m) => (m.accountStatus || 'active') === 'active').length,
    [memberships]
  );

  const membersOnLeaveToday = useMemo(() => {
    return memberships
      .map((m) => ({
        member: m,
        leave: getActiveLeaveForMember(memberUidOf(m), leaveRequests, todayKey),
      }))
      .filter((x): x is { member: WorkspaceMembership; leave: NonNullable<typeof x.leave> } =>
        Boolean(x.leave)
      );
  }, [memberships, leaveRequests, todayKey]);

  const myActiveLeave = useMemo(
    () =>
      myMembership ? getActiveLeaveForMember(memberUidOf(myMembership), leaveRequests, todayKey) : null,
    [myMembership, leaveRequests, todayKey]
  );

  const latestNotices = useMemo(() => announcements.slice(0, 3), [announcements]);

  const handleOpenMom = async (meetingId: string, downloadOnly: boolean) => {
    setLoadingMomId(meetingId);
    try {
      const docObj = await downloadMeetingMomFile(meetingId);
      if (downloadOnly) {
        triggerBrowserDownload(docObj);
        URL.revokeObjectURL(docObj.blobUrl);
        showToast(`Downloaded ${docObj.fileName}`);
      } else {
        setPreviewDoc(docObj);
      }
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not load MOM document.', true);
    } finally {
      setLoadingMomId(null);
    }
  };

  return (
    <div className="space-y-5">
      {/* Welcome Banner */}
      <div className="aerm-card p-5 bg-gradient-to-br from-[var(--primary-soft)]/70 via-[var(--bg-surface)] to-[var(--bg-surface)]">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="flex items-start gap-3.5 min-w-0">
            <MemberAvatar
              member={myMembership}
              name={myMembership?.displayName || 'AE'}
              size="lg"
              onLeave={Boolean(myActiveLeave)}
            />
            <div className="space-y-1 min-w-0">
              <div className="inline-flex flex-wrap items-center gap-1.5 text-xs font-semibold text-[var(--primary)]">
                <ShieldCheck className="w-4 h-4 shrink-0" />
                <span>
                  {myMembership ? ROLE_LABELS[myMembership.role] : 'Member'} •{' '}
                  {myMembership?.teamName || 'AERM Organization'}
                </span>
                {myActiveLeave && (
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--warning)] text-white">
                    ON LEAVE
                  </span>
                )}
              </div>
              <h2 className="text-xl font-bold tracking-tight truncate">
                Welcome back, {myMembership?.displayName || 'Team Member'}
              </h2>
              <p className="text-xs text-[var(--ink-secondary)]">
                {isOwner
                  ? 'Owner Mode active — full organization visibility across teams, tasks, meetings, leaves, and notices.'
                  : 'Synced live with AERM Android in real time.'}
              </p>
            </div>
          </div>
          {!pushEnabled && (
            <button
              type="button"
              onClick={() => void enablePushNotifications()}
              className="aerm-btn-primary text-xs"
            >
              <BellRing className="w-4 h-4" />
              Enable Lock-Screen Alerts
            </button>
          )}
        </div>
      </div>

      {/* Unread Priority Notice Alert Banner */}
      {unreadPriorityNotices.length > 0 && (
        <button
          type="button"
          onClick={() => onNavigate('pulse')}
          className="w-full text-left aerm-card p-4 border-[var(--priority)] bg-[var(--priority-soft)]/60 flex items-center gap-3 hover:opacity-95 transition"
        >
          <div className="w-10 h-10 rounded-xl bg-[var(--priority)] text-white flex items-center justify-center shrink-0">
            <BellRing className="w-5 h-5" />
          </div>
          <div className="flex-1 min-w-0">
            <div className="text-xs font-bold uppercase tracking-wider text-[var(--priority)]">
              {unreadPriorityNotices.length} Unread Priority Notice
              {unreadPriorityNotices.length > 1 ? 's' : ''}
            </div>
            <div className="text-sm font-semibold truncate">{unreadPriorityNotices[0].title}</div>
          </div>
          <ChevronRight className="w-5 h-5 text-[var(--priority)] shrink-0" />
        </button>
      )}

      {/* KPI Cards */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <button
          type="button"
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
          type="button"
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
          type="button"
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
          type="button"
          onClick={() => onNavigate('directory')}
          className="aerm-card p-4 text-left hover:border-[var(--primary)] transition space-y-2"
        >
          <div className="w-9 h-9 rounded-xl bg-[var(--success-soft)] text-[var(--success)] flex items-center justify-center">
            <Users className="w-4 h-4" />
          </div>
          <div>
            <div className="text-2xl font-bold font-mono-aerm">{activeMemberCount}</div>
            <div className="text-xs text-[var(--ink-secondary)] font-medium">
              Directory ({teams.length} Teams)
            </div>
          </div>
        </button>
      </div>

      {/* Teams & On Leave Today Snapshot */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <section className="aerm-card p-5 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold flex items-center gap-2">
              <Layers className="w-4 h-4 text-[var(--primary)]" />
              Teams &amp; Departments ({teams.length})
            </h3>
            <button
              type="button"
              onClick={() => onNavigate('directory')}
              className="text-xs font-semibold text-[var(--primary)] hover:underline"
            >
              Open Directory
            </button>
          </div>
          {teams.length === 0 ? (
            <p className="text-xs text-[var(--ink-secondary)]">No teams configured yet.</p>
          ) : (
            <div className="flex flex-wrap gap-2">
              {teams.map((t) => {
                const count = memberships.filter((m) => belongsToTeam(m, t.id)).length;
                return (
                  <button
                    key={t.id}
                    type="button"
                    onClick={() => {
                      if (onOpenTeam) onOpenTeam(t.id);
                      else setSelectedTeamId(t.id);
                    }}
                    className="inline-flex items-center gap-2 px-3 py-2 rounded-xl bg-[var(--bg-subtle)] border border-[var(--border)] hover:border-[var(--primary)] transition text-xs font-semibold"
                  >
                    <span>{t.name}</span>
                    <span className="px-1.5 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                      {count}
                    </span>
                  </button>
                );
              })}
            </div>
          )}
        </section>

        <section className="aerm-card p-5 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold flex items-center gap-2">
              <CalendarOff className="w-4 h-4 text-[var(--warning)]" />
              On Leave Today ({membersOnLeaveToday.length})
            </h3>
            <button
              type="button"
              onClick={() => (onOpenLeave ? onOpenLeave() : onNavigate('pulse'))}
              className="text-xs font-semibold text-[var(--primary)] hover:underline"
            >
              Manage Leave
            </button>
          </div>
          {membersOnLeaveToday.length === 0 ? (
            <p className="rounded-xl bg-[var(--bg-subtle)] p-3 text-xs text-[var(--ink-secondary)]">
              Full attendance today — no members on approved leave.
            </p>
          ) : (
            <div className="flex flex-wrap gap-2">
              {membersOnLeaveToday.map(({ member, leave }) => (
                <button
                  key={memberUidOf(member)}
                  type="button"
                  onClick={() => setSelectedMember(member)}
                  className="inline-flex items-center gap-2 px-2.5 py-1.5 rounded-xl bg-[var(--warning-soft)]/50 border border-[var(--warning)]/40 hover:border-[var(--warning)] transition text-left"
                >
                  <MemberAvatar member={member} size="xs" onLeave />
                  <div className="text-xs">
                    <div className="font-bold leading-tight">{member.displayName}</div>
                    <div className="text-[10px] text-[var(--ink-secondary)]">
                      Until {leave.endDateKey}
                    </div>
                  </div>
                </button>
              ))}
            </div>
          )}
        </section>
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
              type="button"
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
                    type="button"
                    onClick={() => (onOpenTask ? onOpenTask(t.id) : onNavigate('tasks'))}
                    className="w-full text-left rounded-xl bg-[var(--bg-subtle)] p-3.5 hover:border-[var(--primary)] border border-transparent transition space-y-2"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="flex items-center gap-1.5">
                          {t.isPriority && (
                            <Flame className="w-3.5 h-3.5 text-[var(--priority)] shrink-0" />
                          )}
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

        {/* Next Meetings, Recent MOM Docs & Latest Notices */}
        <section className="space-y-4">
          <div className="aerm-card p-5 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold flex items-center gap-2">
                <CalendarClock className="w-4 h-4 text-[var(--warning)]" />
                Next Meetings
              </h3>
              <button
                type="button"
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
                    type="button"
                    onClick={() => (onOpenMeeting ? onOpenMeeting(m.id) : onNavigate('meets'))}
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

          {/* Recent MOM Documents */}
          {recentMomMeetings.length > 0 && (
            <div className="aerm-card p-5 space-y-3">
              <div className="flex items-center justify-between">
                <h3 className="text-sm font-bold flex items-center gap-2">
                  <FileText className="w-4 h-4 text-[var(--primary)]" />
                  Recent MOM Documents
                </h3>
                <button
                  type="button"
                  onClick={() => onNavigate('meets')}
                  className="text-xs font-semibold text-[var(--primary)] hover:underline"
                >
                  All MOMs
                </button>
              </div>
              <div className="space-y-2">
                {recentMomMeetings.map((m) => (
                  <div
                    key={m.id}
                    className="rounded-xl bg-[var(--bg-subtle)] p-3 flex flex-wrap items-center justify-between gap-2"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="text-xs font-bold truncate">{m.subject}</div>
                      <div className="text-[11px] text-[var(--ink-secondary)] truncate">
                        {m.momFileName || 'MOM Document'}
                      </div>
                    </div>
                    <div className="flex items-center gap-1.5 shrink-0">
                      <button
                        type="button"
                        disabled={loadingMomId === m.id}
                        onClick={() => void handleOpenMom(m.id, false)}
                        className="aerm-btn-secondary !min-h-[30px] !px-2 text-[11px]"
                      >
                        <Eye className="w-3 h-3" />
                        View
                      </button>
                      <button
                        type="button"
                        disabled={loadingMomId === m.id}
                        onClick={() => void handleOpenMom(m.id, true)}
                        className="aerm-btn-primary !min-h-[30px] !px-2 text-[11px]"
                      >
                        <Download className="w-3 h-3" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          <div className="aerm-card p-5 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold flex items-center gap-2">
                <Megaphone className="w-4 h-4 text-[var(--priority)]" />
                Latest Notices &amp; Announcements
              </h3>
              <button
                type="button"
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
                    type="button"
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

      {/* Modals */}
      <TeamDetailModal
        teamId={selectedTeamId}
        onClose={() => setSelectedTeamId(null)}
        onSelectMember={(m) => {
          setSelectedTeamId(null);
          setSelectedMember(m);
        }}
      />
      <MemberProfileModal
        member={selectedMember}
        onClose={() => setSelectedMember(null)}
        onOpenTeam={(tid) => {
          setSelectedMember(null);
          setSelectedTeamId(tid);
        }}
      />
      <DocumentPreviewModal
        document={previewDoc}
        onClose={() => {
          if (previewDoc) URL.revokeObjectURL(previewDoc.blobUrl);
          setPreviewDoc(null);
        }}
      />
    </div>
  );
};
