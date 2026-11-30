import React, { useMemo, useState } from 'react';
import {
  BellRing,
  CalendarCheck,
  Check,
  CheckCircle2,
  Eye,
  ExternalLink,
  Megaphone,
  MessageSquarePlus,
  Send,
  Trash2,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import {
  acknowledgePriorityNotice,
  createAnnouncementOrNotice,
  createFeedPost,
  deleteAnnouncement,
  markAttendance,
  resolveLeaveRequest,
  submitLeaveRequest,
} from '../lib/repository';
import {
  formatTimestamp,
  isSafeHttpUrl,
  todayDateKey,
  type AttendanceStatus,
} from '../types/aerm';

type PulseSubTab = 'notices' | 'stream' | 'attendance';

export const PulseTab: React.FC = () => {
  const {
    user,
    myMembership,
    isAdminOrOwner,
    isCore,
    teams,
    memberships,
    announcements,
    feedPosts,
    attendance,
    leaveRequests,
    systemConfig,
    showToast,
  } = useAerm();

  const [subTab, setSubTab] = useState<PulseSubTab>('notices');
  const [noticeFilter, setNoticeFilter] = useState<'all' | 'priority' | 'announcements'>('all');
  const [expandedSeenId, setExpandedSeenId] = useState<string | null>(null);

  // Composer for Announcements / Priority Notices
  const [showNoticeForm, setShowNoticeForm] = useState(false);
  const [noticeTitle, setNoticeTitle] = useState('');
  const [noticeBody, setNoticeBody] = useState('');
  const [isPriorityNotice, setIsPriorityNotice] = useState(false);
  const [scope, setScope] = useState<'all_teams' | 'specific_team' | 'individual'>('all_teams');
  const [targetTeamId, setTargetTeamId] = useState(teams[0]?.id || myMembership?.teamId || '');
  const [targetMemberUids, setTargetMemberUids] = useState<string[]>([]);
  const [postingNotice, setPostingNotice] = useState(false);

  // Feed post composer
  const [feedCaption, setFeedCaption] = useState('');
  const [feedFileName, setFeedFileName] = useState('');
  const [feedUrl, setFeedUrl] = useState('');
  const [postingFeed, setPostingFeed] = useState(false);

  // Attendance & Leave state
  const todayKey = todayDateKey();
  const [attStatus, setAttStatus] = useState<AttendanceStatus>('present');
  const [attNote, setAttNote] = useState('');
  const [savingAtt, setSavingAtt] = useState(false);
  const [leaveStart, setLeaveStart] = useState(todayKey);
  const [leaveEnd, setLeaveEnd] = useState(todayKey);
  const [leaveReason, setLeaveReason] = useState('');
  const [submittingLeave, setSubmittingLeave] = useState(false);

  const canPublishNotice =
    isAdminOrOwner || isCore || myMembership?.role === 'team_head';

  const memberNameByUid = useMemo(() => {
    const map = new Map<string, string>();
    memberships.forEach((m) => map.set(m.uid, m.displayName));
    return map;
  }, [memberships]);

  const filteredNotices = useMemo(() => {
    return announcements.filter((a) => {
      if (noticeFilter === 'priority') return a.isPriorityNotice === true;
      if (noticeFilter === 'announcements') return !a.isPriorityNotice;
      return true;
    });
  }, [announcements, noticeFilter]);

  const todayAttendance = useMemo(
    () => attendance.filter((a) => a.dateKey === todayKey),
    [attendance, todayKey]
  );

  const myTodayAttendance = useMemo(
    () => todayAttendance.find((a) => a.uid === user?.uid),
    [todayAttendance, user]
  );

  const toggleTargetMember = (uid: string) => {
    setTargetMemberUids((prev) =>
      prev.includes(uid) ? prev.filter((id) => id !== uid) : [...prev, uid]
    );
  };

  const handlePublishNotice = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!noticeTitle.trim() || !noticeBody.trim()) return;
    if (scope === 'individual' && targetMemberUids.length === 0) {
      showToast('Select at least one member for an individual notice.', true);
      return;
    }

    const pickedTeam = teams.find((t) => t.id === (targetTeamId || teams[0]?.id));
    const pickedNames = memberships
      .filter((m) => targetMemberUids.includes(m.uid))
      .map((m) => m.displayName);

    const targetLabel =
      scope === 'all_teams'
        ? 'All Teams'
        : scope === 'individual'
        ? pickedNames.slice(0, 3).join(', ') + (pickedNames.length > 3 ? ` +${pickedNames.length - 3}` : '')
        : pickedTeam?.name || 'Team';

    setPostingNotice(true);
    try {
      await createAnnouncementOrNotice({
        title: noticeTitle,
        body: noticeBody,
        scope,
        targetTeamId: pickedTeam?.id || myMembership?.teamId || 'all',
        targetTeamName: targetLabel,
        targetMemberUids: scope === 'individual' ? targetMemberUids : [],
        targetMemberNames: scope === 'individual' ? pickedNames : [],
        isPriorityNotice,
        authorName: myMembership?.displayName || user?.displayName || 'Admin',
        authorRole: myMembership?.role || 'admin',
        memberships,
        sysConfig: systemConfig,
      });
      showToast(isPriorityNotice ? 'Priority Notice broadcasted!' : 'Announcement published!');
      setNoticeTitle('');
      setNoticeBody('');
      setTargetMemberUids([]);
      setShowNoticeForm(false);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to publish.', true);
    } finally {
      setPostingNotice(false);
    }
  };

  const handlePostFeed = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!feedCaption.trim()) return;
    if (feedUrl.trim() && !isSafeHttpUrl(feedUrl)) {
      showToast('Attachment link must start with https:// or http://', true);
      return;
    }
    setPostingFeed(true);
    try {
      await createFeedPost({
        caption: feedCaption,
        teamId: myMembership?.teamId || 'executive',
        teamName: myMembership?.teamName || 'Organization',
        authorName: myMembership?.displayName || user?.displayName || 'Member',
        authorEmail: myMembership?.email || user?.email || '',
        fileName: feedFileName || 'Workspace Update',
        driveWebUrl: feedUrl,
        memberships,
      });
      showToast('Posted to Live Stream!');
      setFeedCaption('');
      setFeedFileName('');
      setFeedUrl('');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not publish update.', true);
    } finally {
      setPostingFeed(false);
    }
  };

  const handleMarkAttendance = async () => {
    if (!myMembership) return;
    setSavingAtt(true);
    try {
      await markAttendance({
        target: myMembership,
        dateKey: todayKey,
        status: attStatus,
        note: attNote,
        markedByName: myMembership.displayName,
      });
      showToast(`Attendance marked as ${attStatus.replace('_', ' ')} for ${todayKey}.`);
      setAttNote('');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to mark attendance.', true);
    } finally {
      setSavingAtt(false);
    }
  };

  const handleSubmitLeave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!myMembership || !leaveReason.trim()) return;
    setSubmittingLeave(true);
    try {
      await submitLeaveRequest({
        membership: myMembership,
        startDateKey: leaveStart,
        endDateKey: leaveEnd,
        reason: leaveReason,
        memberships,
        sysConfig: systemConfig,
      });
      showToast('Leave request submitted to Admin & Owner.');
      setLeaveReason('');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not submit leave request.', true);
    } finally {
      setSubmittingLeave(false);
    }
  };

  return (
    <div className="space-y-4">
      {/* Segmented Sub-Tab Switcher */}
      <div className="aerm-card p-1.5 grid grid-cols-3 gap-1">
        {(
          [
            { id: 'notices', label: 'Notices', icon: Megaphone },
            { id: 'stream', label: 'Live Stream', icon: MessageSquarePlus },
            { id: 'attendance', label: 'Attendance', icon: CalendarCheck },
          ] as const
        ).map((tab) => {
          const Icon = tab.icon;
          const active = subTab === tab.id;
          return (
            <button
              key={tab.id}
              onClick={() => setSubTab(tab.id)}
              className={`flex items-center justify-center gap-1.5 py-2.5 px-2 rounded-xl text-xs font-semibold transition ${
                active
                  ? 'bg-[var(--primary)] text-white shadow-sm'
                  : 'text-[var(--ink-secondary)] hover:text-[var(--ink)]'
              }`}
            >
              <Icon className="w-4 h-4 shrink-0" />
              <span className="truncate">{tab.label}</span>
            </button>
          );
        })}
      </div>

      {/* SUB-TAB 1: Notices & Announcements */}
      {subTab === 'notices' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              {(
                [
                  { id: 'all', label: 'All' },
                  { id: 'priority', label: 'Priority Notices' },
                  { id: 'announcements', label: 'Announcements' },
                ] as const
              ).map((f) => (
                <button
                  key={f.id}
                  onClick={() => setNoticeFilter(f.id)}
                  className={`px-3 py-1.5 rounded-xl text-xs font-semibold border transition ${
                    noticeFilter === f.id
                      ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                      : 'bg-[var(--bg-surface)] text-[var(--ink-secondary)] border-[var(--border)]'
                  }`}
                >
                  {f.label}
                </button>
              ))}
            </div>
            {canPublishNotice && (
              <button onClick={() => setShowNoticeForm(true)} className="aerm-btn-primary text-xs">
                <BellRing className="w-4 h-4" />
                Broadcast Notice
              </button>
            )}
          </div>

          {filteredNotices.length === 0 ? (
            <div className="aerm-card p-8 text-center text-sm text-[var(--ink-secondary)]">
              No announcements or priority notices here yet.
            </div>
          ) : (
            <div className="space-y-3">
              {filteredNotices.map((a) => {
                const seenUids = a.seenByUids || [];
                const alreadySeen = Boolean(user && seenUids.includes(user.uid));
                const canDelete = isAdminOrOwner || a.authorUid === user?.uid;
                const expanded = expandedSeenId === a.id;

                return (
                  <article
                    key={a.id}
                    className={`aerm-card p-4 sm:p-5 space-y-3 ${
                      a.isPriorityNotice ? 'border-l-4 border-l-[var(--priority)]' : ''
                    }`}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="space-y-1 min-w-0">
                        <div className="flex flex-wrap items-center gap-1.5">
                          {a.isPriorityNotice ? (
                            <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--priority-soft)] text-[var(--priority)]">
                              PRIORITY NOTICE
                            </span>
                          ) : (
                            <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                              ANNOUNCEMENT
                            </span>
                          )}
                          <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                            {a.targetTeamName}
                          </span>
                        </div>
                        <h3 className="text-base font-bold">{a.title}</h3>
                      </div>
                      {canDelete && (
                        <button
                          onClick={async () => {
                            if (!window.confirm('Delete this notice?')) return;
                            try {
                              await deleteAnnouncement(a.id);
                              showToast('Deleted.');
                            } catch (err: unknown) {
                              showToast(err instanceof Error ? err.message : 'Delete failed.', true);
                            }
                          }}
                          aria-label="Delete notice"
                          className="p-2 rounded-xl text-[var(--ink-secondary)] hover:text-[var(--danger)] hover:bg-[var(--danger-soft)] transition"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      )}
                    </div>

                    <p className="text-sm text-[var(--ink)] whitespace-pre-wrap leading-relaxed">
                      {a.body}
                    </p>

                    <div className="flex flex-wrap items-center justify-between gap-2 pt-1 text-xs text-[var(--ink-secondary)]">
                      <span>
                        By <strong className="text-[var(--ink)]">{a.authorName}</strong> •{' '}
                        {formatTimestamp(a.createdAt)}
                      </span>
                      <div className="flex items-center gap-2">
                        <button
                          onClick={() => setExpandedSeenId(expanded ? null : a.id)}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-[var(--bg-subtle)] text-[var(--ink)] font-semibold hover:border-[var(--primary)]"
                        >
                          <Eye className="w-3.5 h-3.5" />
                          Seen by {seenUids.length}
                        </button>
                        {a.isPriorityNotice && !alreadySeen && (
                          <button
                            onClick={async () => {
                              try {
                                await acknowledgePriorityNotice(a.id);
                                showToast('Marked as seen.');
                              } catch (err: unknown) {
                                showToast(err instanceof Error ? err.message : 'Failed.', true);
                              }
                            }}
                            className="inline-flex items-center gap-1 px-3 py-1 rounded-lg bg-[var(--priority)] text-white font-semibold"
                          >
                            <Check className="w-3.5 h-3.5" />
                            Mark Seen
                          </button>
                        )}
                      </div>
                    </div>

                    {expanded && (
                      <div className="rounded-xl bg-[var(--bg-subtle)] p-3 text-xs space-y-1">
                        <div className="font-semibold text-[var(--ink)]">Read Receipts ({seenUids.length})</div>
                        <div className="flex flex-wrap gap-1.5">
                          {seenUids.map((uid) => (
                            <span
                              key={uid}
                              className="px-2 py-0.5 rounded-full bg-[var(--bg-surface)] border border-[var(--border)]"
                            >
                              {memberNameByUid.get(uid) || 'Member'}
                            </span>
                          ))}
                        </div>
                      </div>
                    )}
                  </article>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* SUB-TAB 2: Live Stream */}
      {subTab === 'stream' && (
        <div className="space-y-4">
          <form onSubmit={handlePostFeed} className="aerm-card p-4 space-y-3">
            <h3 className="text-sm font-bold">Share a Team Update</h3>
            <textarea
              className="aerm-input min-h-[72px]"
              placeholder="Post progress, wins, or handoff notes..."
              value={feedCaption}
              onChange={(e) => setFeedCaption(e.target.value)}
              required
            />
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              <input
                className="aerm-input text-xs"
                placeholder="Attachment label (optional)"
                value={feedFileName}
                onChange={(e) => setFeedFileName(e.target.value)}
              />
              <input
                className="aerm-input text-xs"
                placeholder="Drive / Document URL https://... (optional)"
                value={feedUrl}
                onChange={(e) => setFeedUrl(e.target.value)}
              />
            </div>
            <button type="submit" disabled={postingFeed} className="aerm-btn-primary text-xs">
              <Send className="w-4 h-4" />
              {postingFeed ? 'Posting...' : 'Post to Live Stream'}
            </button>
          </form>

          {feedPosts.length === 0 ? (
            <div className="aerm-card p-8 text-center text-sm text-[var(--ink-secondary)]">
              No updates posted yet.
            </div>
          ) : (
            <div className="space-y-3">
              {feedPosts.map((post) => (
                <article key={post.id} className="aerm-card p-4 space-y-2.5">
                  <div className="flex items-center justify-between gap-2 text-xs">
                    <div>
                      <span className="font-bold text-[var(--ink)]">{post.authorName}</span>
                      <span className="text-[var(--ink-secondary)]"> • {post.teamName}</span>
                    </div>
                    <span className="text-[var(--ink-secondary)]">{formatTimestamp(post.createdAt)}</span>
                  </div>
                  <p className="text-sm whitespace-pre-wrap leading-relaxed">{post.caption}</p>
                  {post.driveWebUrl &&
                    isSafeHttpUrl(post.driveWebUrl) &&
                    !post.driveWebUrl.includes('aerm.workspace/update') && (
                      <a
                        href={post.driveWebUrl}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex items-center gap-1.5 text-xs font-semibold text-[var(--primary)] hover:underline"
                      >
                        <ExternalLink className="w-3.5 h-3.5" />
                        {post.fileName || 'Open Attachment'}
                      </a>
                    )}
                </article>
              ))}
            </div>
          )}
        </div>
      )}

      {/* SUB-TAB 3: Attendance & Leave */}
      {subTab === 'attendance' && (
        <div className="space-y-4">
          {/* Today's Check-in */}
          <div className="aerm-card p-5 space-y-3">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-sm font-bold">Today&apos;s Attendance ({todayKey})</h3>
                <p className="text-xs text-[var(--ink-secondary)]">
                  {myTodayAttendance
                    ? `Current status: ${myTodayAttendance.status.replace('_', ' ').toUpperCase()}`
                    : 'Not marked yet today'}
                </p>
              </div>
              {myTodayAttendance && <CheckCircle2 className="w-5 h-5 text-[var(--success)]" />}
            </div>
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
              {(['present', 'remote', 'half_day', 'leave'] as const).map((st) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => setAttStatus(st)}
                  className={`py-2.5 px-3 rounded-xl text-xs font-semibold border capitalize transition ${
                    attStatus === st
                      ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                      : 'bg-[var(--bg-subtle)] text-[var(--ink)] border-[var(--border)]'
                  }`}
                >
                  {st.replace('_', ' ')}
                </button>
              ))}
            </div>
            <input
              className="aerm-input text-xs"
              placeholder="Optional check-in note..."
              value={attNote}
              onChange={(e) => setAttNote(e.target.value)}
            />
            <button onClick={() => void handleMarkAttendance()} disabled={savingAtt} className="aerm-btn-primary text-xs">
              {savingAtt ? 'Saving...' : 'Save Today’s Attendance'}
            </button>
          </div>

          {/* Today's Roster */}
          {todayAttendance.length > 0 && (
            <div className="aerm-card p-5 space-y-2.5">
              <h3 className="text-sm font-bold">Marked Today ({todayAttendance.length})</h3>
              <div className="divide-y divide-[var(--border)]">
                {todayAttendance.map((rec) => (
                  <div key={rec.id} className="py-2 flex items-center justify-between gap-2 text-xs">
                    <div>
                      <div className="font-semibold">{rec.displayName}</div>
                      <div className="text-[var(--ink-secondary)]">
                        {rec.teamName}
                        {rec.note ? ` • ${rec.note}` : ''}
                      </div>
                    </div>
                    <span className="px-2.5 py-0.5 rounded-full bg-[var(--primary-soft)] text-[var(--primary)] font-bold uppercase text-[10px]">
                      {rec.status.replace('_', ' ')}
                    </span>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Leave Request Form */}
          <form onSubmit={handleSubmitLeave} className="aerm-card p-5 space-y-3">
            <h3 className="text-sm font-bold">Request Leave</h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-semibold mb-1">Start Date</label>
                <input
                  type="date"
                  className="aerm-input"
                  value={leaveStart}
                  onChange={(e) => setLeaveStart(e.target.value)}
                  required
                />
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">End Date</label>
                <input
                  type="date"
                  className="aerm-input"
                  value={leaveEnd}
                  onChange={(e) => setLeaveEnd(e.target.value)}
                  required
                />
              </div>
            </div>
            <textarea
              className="aerm-input min-h-[68px]"
              placeholder="Reason for leave..."
              value={leaveReason}
              onChange={(e) => setLeaveReason(e.target.value)}
              required
            />
            <button type="submit" disabled={submittingLeave} className="aerm-btn-primary text-xs">
              {submittingLeave ? 'Submitting...' : 'Submit Leave Request'}
            </button>
          </form>

          {/* Leave Requests List */}
          {leaveRequests.length > 0 && (
            <div className="aerm-card p-5 space-y-3">
              <h3 className="text-sm font-bold">Leave Requests ({leaveRequests.length})</h3>
              <div className="space-y-2.5">
                {leaveRequests.map((req) => (
                  <div key={req.id} className="rounded-xl bg-[var(--bg-subtle)] p-3.5 space-y-2">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <div className="text-sm font-bold">
                          {req.displayName}{' '}
                          <span className="text-xs font-normal text-[var(--ink-secondary)]">({req.teamName})</span>
                        </div>
                        <div className="text-xs text-[var(--ink-secondary)]">
                          {req.startDateKey} → {req.endDateKey}
                        </div>
                      </div>
                      <span
                        className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase ${
                          req.status === 'approved'
                            ? 'bg-[var(--success-soft)] text-[var(--success)]'
                            : req.status === 'declined'
                            ? 'bg-[var(--danger-soft)] text-[var(--danger)]'
                            : 'bg-[var(--warning-soft)] text-[var(--warning)]'
                        }`}
                      >
                        {req.status}
                      </span>
                    </div>
                    <p className="text-xs text-[var(--ink)]">{req.reason}</p>
                    {isAdminOrOwner && req.status === 'pending' && (
                      <div className="flex items-center gap-2 pt-1">
                        <button
                          onClick={async () => {
                            try {
                              await resolveLeaveRequest({
                                request: req,
                                approve: true,
                                reviewerName: myMembership?.displayName || 'Admin',
                                sysConfig: systemConfig,
                              });
                              showToast('Leave approved.');
                            } catch (err: unknown) {
                              showToast(err instanceof Error ? err.message : 'Failed.', true);
                            }
                          }}
                          className="aerm-btn-primary !min-h-[36px] text-xs"
                        >
                          Approve
                        </button>
                        <button
                          onClick={async () => {
                            try {
                              await resolveLeaveRequest({
                                request: req,
                                approve: false,
                                reviewerName: myMembership?.displayName || 'Admin',
                                sysConfig: systemConfig,
                              });
                              showToast('Leave declined.');
                            } catch (err: unknown) {
                              showToast(err instanceof Error ? err.message : 'Failed.', true);
                            }
                          }}
                          className="aerm-btn-secondary !min-h-[36px] text-xs"
                        >
                          Decline
                        </button>
                      </div>
                    )}
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}

      {/* Broadcast Announcement / Priority Notice Modal */}
      {showNoticeForm && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4">
          <form
            onSubmit={handlePublishNotice}
            className="aerm-card max-w-lg w-full max-h-[90vh] overflow-y-auto p-5 sm:p-6 space-y-4 shadow-2xl"
          >
            <div className="flex items-center justify-between">
              <h3 className="text-lg font-bold">Broadcast Announcement / Notice</h3>
              <button
                type="button"
                onClick={() => setShowNoticeForm(false)}
                aria-label="Close modal"
                className="p-1.5 rounded-lg text-[var(--ink-secondary)]"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <label className="flex items-center justify-between gap-3 rounded-xl bg-[var(--priority-soft)]/60 border border-[var(--priority)]/30 p-3 cursor-pointer">
              <div>
                <div className="text-xs font-bold text-[var(--priority)]">Priority Notice (On-Screen Popup + Push)</div>
                <div className="text-[11px] text-[var(--ink-secondary)]">
                  Displays an on-screen popup until recipients mark it Seen and tracks read receipts.
                </div>
              </div>
              <input
                type="checkbox"
                checked={isPriorityNotice}
                onChange={(e) => setIsPriorityNotice(e.target.checked)}
                className="w-5 h-5 accent-[var(--priority)]"
              />
            </label>

            <div>
              <label className="block text-xs font-semibold mb-1">Target Audience</label>
              <div className="grid grid-cols-3 gap-2">
                {(
                  [
                    { id: 'all_teams', label: 'All Teams' },
                    { id: 'specific_team', label: 'Specific Team' },
                    { id: 'individual', label: 'Individual' },
                  ] as const
                ).map((opt) => (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => setScope(opt.id)}
                    className={`py-2 px-2 rounded-xl text-xs font-semibold border transition ${
                      scope === opt.id
                        ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                        : 'bg-[var(--bg-subtle)] text-[var(--ink)] border-[var(--border)]'
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>

            {scope === 'specific_team' && (
              <div>
                <label className="block text-xs font-semibold mb-1">Select Team</label>
                <select
                  className="aerm-input"
                  value={targetTeamId || teams[0]?.id || ''}
                  onChange={(e) => setTargetTeamId(e.target.value)}
                >
                  {teams.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name}
                    </option>
                  ))}
                </select>
              </div>
            )}

            {scope === 'individual' && (
              <div>
                <label className="block text-xs font-semibold mb-1">
                  Select Members ({targetMemberUids.length} selected)
                </label>
                <div className="max-h-36 overflow-y-auto rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-2 space-y-1">
                  {memberships
                    .filter((m) => (m.accountStatus || 'active') !== 'suspended')
                    .map((m) => (
                      <label
                        key={m.uid}
                        className="flex items-center gap-2 p-1.5 rounded-lg hover:bg-[var(--bg-surface)] cursor-pointer text-xs"
                      >
                        <input
                          type="checkbox"
                          checked={targetMemberUids.includes(m.uid)}
                          onChange={() => toggleTargetMember(m.uid)}
                          className="accent-[var(--primary)]"
                        />
                        <span className="font-medium">{m.displayName}</span>
                        <span className="text-[var(--ink-secondary)] ml-auto">{m.teamName}</span>
                      </label>
                    ))}
                </div>
              </div>
            )}

            <div>
              <label className="block text-xs font-semibold mb-1">Title</label>
              <input
                className="aerm-input"
                value={noticeTitle}
                onChange={(e) => setNoticeTitle(e.target.value)}
                placeholder="Important update..."
                required
              />
            </div>

            <div>
              <label className="block text-xs font-semibold mb-1">Message</label>
              <textarea
                className="aerm-input min-h-[100px]"
                value={noticeBody}
                onChange={(e) => setNoticeBody(e.target.value)}
                placeholder="Write the full announcement or priority notice..."
                required
              />
            </div>

            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowNoticeForm(false)}
                className="aerm-btn-secondary text-xs"
              >
                Cancel
              </button>
              <button type="submit" disabled={postingNotice} className="aerm-btn-primary text-xs">
                {postingNotice ? 'Sending...' : isPriorityNotice ? 'Send Priority Notice' : 'Publish Announcement'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
