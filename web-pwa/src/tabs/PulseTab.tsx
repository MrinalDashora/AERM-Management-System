import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  BellRing,
  CalendarOff,
  Check,
  Download,
  ExternalLink,
  Eye,
  FileText,
  Megaphone,
  MessageSquarePlus,
  Paperclip,
  Search,
  Send,
  Trash2,
  Upload,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import {
  acknowledgePriorityNotice,
  cancelLeaveRequest,
  createAnnouncementOrNotice,
  createFeedPost,
  deleteAnnouncement,
  downloadAnnouncementAttachment,
  downloadFeedAttachment,
  resolveLeaveRequest,
  submitLeaveRequest,
  triggerBrowserDownload,
} from '../lib/repository';
import {
  formatFileSize,
  formatTimestamp,
  getActiveLeaveForMember,
  isLeaveActiveOnDate,
  isSafeHttpUrl,
  memberHeadTeamIds,
  memberUidOf,
  todayDateKey,
  type DownloadedDocument,
  type WorkspaceMembership,
} from '../types/aerm';
import { DocumentPreviewModal } from '../components/DocumentPreviewModal';
import { MemberAvatar } from '../components/MemberAvatar';
import { MemberProfileModal } from '../components/MemberProfileModal';

export type PulseSubTab = 'notices' | 'stream' | 'leave';

interface PulseTabProps {
  initialSubTab?: PulseSubTab | null;
  highlightNoticeId?: string | null;
  onClearInitial?: () => void;
}

export const PulseTab: React.FC<PulseTabProps> = ({
  initialSubTab,
  highlightNoticeId,
  onClearInitial,
}) => {
  const {
    user,
    myMembership,
    isAdminOrOwner,
    isCore,
    teams,
    memberships,
    announcements,
    feedPosts,
    leaveRequests,
    systemConfig,
    showToast,
  } = useAerm();

  const [subTab, setSubTab] = useState<PulseSubTab>('notices');
  const [noticeFilter, setNoticeFilter] = useState<'all' | 'priority' | 'announcements'>('all');
  const [expandedSeenId, setExpandedSeenId] = useState<string | null>(null);
  const [leaveFilter, setLeaveFilter] = useState<'all' | 'pending' | 'approved' | 'mine'>('all');

  // Modals
  const [previewDoc, setPreviewDoc] = useState<DownloadedDocument | null>(null);
  const [loadingDocId, setLoadingDocId] = useState<string | null>(null);
  const [profileMember, setProfileMember] = useState<WorkspaceMembership | null>(null);

  // Composer for Announcements / Priority Notices
  const [showNoticeForm, setShowNoticeForm] = useState(false);
  const [noticeTitle, setNoticeTitle] = useState('');
  const [noticeBody, setNoticeBody] = useState('');
  const [isPriorityNotice, setIsPriorityNotice] = useState(false);
  const [scope, setScope] = useState<'all_teams' | 'multi_team' | 'individual'>('all_teams');
  const [selectedTeamIds, setSelectedTeamIds] = useState<string[]>(() => {
    const first = teams[0]?.id || myMembership?.teamId || '';
    return first ? [first] : [];
  });
  const [targetMemberUids, setTargetMemberUids] = useState<string[]>([]);
  const [memberPickerSearch, setMemberPickerSearch] = useState('');
  const [noticeFile, setNoticeFile] = useState<File | null>(null);
  const noticeFileInputRef = useRef<HTMLInputElement | null>(null);
  const [postingNotice, setPostingNotice] = useState(false);

  // Feed post composer
  const [feedCaption, setFeedCaption] = useState('');
  const [feedFileName, setFeedFileName] = useState('');
  const [feedUrl, setFeedUrl] = useState('');
  const [feedFile, setFeedFile] = useState<File | null>(null);
  const feedFileInputRef = useRef<HTMLInputElement | null>(null);
  const [postingFeed, setPostingFeed] = useState(false);

  // Leave form state
  const todayKey = todayDateKey();
  const [leaveStart, setLeaveStart] = useState(todayKey);
  const [leaveEnd, setLeaveEnd] = useState(todayKey);
  const [leaveReason, setLeaveReason] = useState('');
  const [submittingLeave, setSubmittingLeave] = useState(false);

  // Deep-link redirect handling from notifications
  useEffect(() => {
    if (initialSubTab) {
      setSubTab(initialSubTab);
      if (initialSubTab === 'notices') {
        setNoticeFilter('all');
      }
      onClearInitial?.();
    }
  }, [initialSubTab, onClearInitial]);

  useEffect(() => {
    if (highlightNoticeId) {
      setSubTab('notices');
      setNoticeFilter('all');
    }
  }, [highlightNoticeId]);

  const headTeamIds = useMemo(() => memberHeadTeamIds(myMembership), [myMembership]);
  const canPublishNotice = isAdminOrOwner || isCore || headTeamIds.length > 0;

  const memberByUid = useMemo(() => {
    const map = new Map<string, WorkspaceMembership>();
    memberships.forEach((m) => {
      const uid = memberUidOf(m);
      if (uid) map.set(uid, m);
    });
    return map;
  }, [memberships]);

  const activeMembers = useMemo(
    () => memberships.filter((m) => (m.accountStatus || 'active') !== 'suspended'),
    [memberships]
  );

  const filteredPickerMembers = useMemo(() => {
    const q = memberPickerSearch.trim().toLowerCase();
    if (!q) return activeMembers;
    return activeMembers.filter(
      (m) =>
        m.displayName.toLowerCase().includes(q) ||
        m.teamName.toLowerCase().includes(q) ||
        m.memberIdDisplay.toLowerCase().includes(q)
    );
  }, [activeMembers, memberPickerSearch]);

  const filteredNotices = useMemo(() => {
    return announcements.filter((a) => {
      if (noticeFilter === 'priority') return a.isPriorityNotice === true;
      if (noticeFilter === 'announcements') return !a.isPriorityNotice;
      return true;
    });
  }, [announcements, noticeFilter]);

  const membersOnLeaveToday = useMemo(() => {
    const result: Array<{ member: WorkspaceMembership; endDateKey: string; reason: string }> = [];
    memberships.forEach((m) => {
      const uid = memberUidOf(m);
      const active = getActiveLeaveForMember(uid, leaveRequests, todayKey);
      if (active) {
        result.push({ member: m, endDateKey: active.endDateKey, reason: active.reason });
      }
    });
    return result;
  }, [memberships, leaveRequests, todayKey]);

  const filteredLeaves = useMemo(() => {
    return leaveRequests.filter((req) => {
      if (leaveFilter === 'pending') return req.status === 'pending';
      if (leaveFilter === 'approved') return req.status === 'approved';
      if (leaveFilter === 'mine') return req.uid === user?.uid;
      return true;
    });
  }, [leaveRequests, leaveFilter, user]);

  const pendingLeavesCount = useMemo(
    () => leaveRequests.filter((r) => r.status === 'pending').length,
    [leaveRequests]
  );

  const toggleTargetMember = (uid: string) => {
    if (!uid) return;
    setTargetMemberUids((prev) =>
      prev.includes(uid) ? prev.filter((id) => id !== uid) : [...prev, uid]
    );
  };

  const handleOpenNoticeDoc = async (announcementId: string, downloadOnly: boolean) => {
    setLoadingDocId(announcementId);
    try {
      const docObj = await downloadAnnouncementAttachment(announcementId);
      if (downloadOnly) {
        triggerBrowserDownload(docObj);
        URL.revokeObjectURL(docObj.blobUrl);
        showToast(`Downloaded ${docObj.fileName}`);
      } else {
        setPreviewDoc(docObj);
      }
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not load document.', true);
    } finally {
      setLoadingDocId(null);
    }
  };

  const handleOpenFeedDoc = async (postId: string, downloadOnly: boolean) => {
    setLoadingDocId(postId);
    try {
      const docObj = await downloadFeedAttachment(postId);
      if (downloadOnly) {
        triggerBrowserDownload(docObj);
        URL.revokeObjectURL(docObj.blobUrl);
        showToast(`Downloaded ${docObj.fileName}`);
      } else {
        setPreviewDoc(docObj);
      }
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not load attachment.', true);
    } finally {
      setLoadingDocId(null);
    }
  };

  const toggleNoticeTeam = (tid: string) => {
    setSelectedTeamIds((prev) =>
      prev.includes(tid) ? prev.filter((id) => id !== tid) : [...prev, tid]
    );
  };

  const handlePublishNotice = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!noticeTitle.trim() || !noticeBody.trim()) return;
    if (scope === 'multi_team' && selectedTeamIds.length === 0) {
      showToast('Select at least one team.', true);
      return;
    }
    if (scope === 'individual' && targetMemberUids.length === 0) {
      showToast('Select at least one member for an individual notice.', true);
      return;
    }
    if (noticeFile && noticeFile.size > 680_000) {
      showToast('Notice attachment must be under 680 KB.', true);
      return;
    }

    const pickedTeamIds = scope === 'multi_team' ? selectedTeamIds : [];
    const pickedTeamNames = pickedTeamIds.map(
      (id) => teams.find((t) => t.id === id)?.name || id
    );
    const pickedNames = memberships
      .filter((m) => targetMemberUids.includes(memberUidOf(m)))
      .map((m) => m.displayName);

    const effectiveScope: 'all_teams' | 'specific_team' | 'multi_team' | 'individual' =
      scope === 'multi_team'
        ? pickedTeamIds.length > 1
          ? 'multi_team'
          : 'specific_team'
        : scope;

    const targetLabel =
      effectiveScope === 'all_teams'
        ? 'All Teams'
        : effectiveScope === 'individual'
        ? pickedNames.slice(0, 3).join(', ') +
          (pickedNames.length > 3 ? ` +${pickedNames.length - 3}` : '')
        : pickedTeamNames.join(', ').slice(0, 160) || 'Team';

    setPostingNotice(true);
    try {
      await createAnnouncementOrNotice({
        title: noticeTitle,
        body: noticeBody,
        scope: effectiveScope,
        targetTeamId: pickedTeamIds[0] || myMembership?.teamId || 'all',
        targetTeamName: targetLabel,
        targetTeamIds: pickedTeamIds,
        targetTeamNames: pickedTeamNames,
        targetMemberUids: effectiveScope === 'individual' ? targetMemberUids : [],
        targetMemberNames: effectiveScope === 'individual' ? pickedNames : [],
        isPriorityNotice,
        authorName: myMembership?.displayName || user?.displayName || 'Admin',
        authorRole: myMembership?.role || 'admin',
        memberships,
        sysConfig: systemConfig,
        attachmentFile: noticeFile,
      });
      showToast(isPriorityNotice ? 'Priority Notice broadcasted!' : 'Announcement published!');
      setNoticeTitle('');
      setNoticeBody('');
      setTargetMemberUids([]);
      setMemberPickerSearch('');
      setNoticeFile(null);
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
    if (!feedFile && feedUrl.trim() && !isSafeHttpUrl(feedUrl)) {
      showToast('Attachment link must start with https:// or http://', true);
      return;
    }
    if (feedFile && feedFile.size > 680_000) {
      showToast('Attached file must be under 680 KB.', true);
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
        fileName: feedFile?.name || feedFileName || 'Workspace Update',
        driveWebUrl: feedFile ? '' : feedUrl,
        memberships,
        attachmentFile: feedFile,
      });
      showToast('Posted to Live Stream!');
      setFeedCaption('');
      setFeedFileName('');
      setFeedUrl('');
      setFeedFile(null);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not publish update.', true);
    } finally {
      setPostingFeed(false);
    }
  };

  const handleSubmitLeave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!myMembership || !leaveReason.trim()) return;
    if (leaveEnd < leaveStart) {
      showToast('End date cannot be earlier than start date.', true);
      return;
    }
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
      showToast('Leave request submitted for approval.');
      setLeaveReason('');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not submit leave request.', true);
    } finally {
      setSubmittingLeave(false);
    }
  };

  const openMemberByUid = (uid?: string) => {
    if (!uid) return;
    const found = memberByUid.get(uid);
    if (found) setProfileMember(found);
  };

  return (
    <div className="space-y-4">
      {/* Segmented Sub-Tab Switcher (Notices | Live Stream | Leave) */}
      <div className="aerm-card p-1.5 grid grid-cols-3 gap-1">
        {(
          [
            { id: 'notices', label: 'Notices', icon: Megaphone },
            { id: 'stream', label: 'Live Stream', icon: MessageSquarePlus },
            {
              id: 'leave',
              label: pendingLeavesCount > 0 && isAdminOrOwner ? `Leave (${pendingLeavesCount})` : 'Leave',
              icon: CalendarOff,
            },
          ] as const
        ).map((tab) => {
          const Icon = tab.icon;
          const active = subTab === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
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
            <div className="flex items-center gap-1.5 flex-wrap">
              {(
                [
                  { id: 'all', label: 'All' },
                  { id: 'priority', label: 'Priority Notices' },
                  { id: 'announcements', label: 'Announcements' },
                ] as const
              ).map((f) => (
                <button
                  key={f.id}
                  type="button"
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
              <button
                type="button"
                onClick={() => setShowNoticeForm(true)}
                className="aerm-btn-primary text-xs"
              >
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
                const authorMember = memberByUid.get(a.authorUid);
                const hasAttachment = Boolean(a.hasInlineAttachment || a.fileName);
                const highlighted = highlightNoticeId === a.id;

                return (
                  <article
                    key={a.id}
                    className={`aerm-card p-4 sm:p-5 space-y-3 transition ${
                      a.isPriorityNotice ? 'border-l-4 border-l-[var(--priority)]' : ''
                    } ${highlighted ? 'ring-2 ring-[var(--primary)]' : ''}`}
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
                          type="button"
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

                    {/* Notice Document / Attachment Card */}
                    {hasAttachment && (
                      <div className="rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-3 flex flex-wrap items-center justify-between gap-2.5">
                        <div className="flex items-center gap-2.5 min-w-0">
                          <div className="w-8 h-8 rounded-lg bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center shrink-0">
                            <FileText className="w-4 h-4" />
                          </div>
                          <div className="min-w-0">
                            <div className="text-xs font-bold truncate">
                              {a.fileName || 'Attached Document'}
                            </div>
                            {a.sizeBytes ? (
                              <div className="text-[10px] text-[var(--ink-secondary)]">
                                {formatFileSize(a.sizeBytes)}
                              </div>
                            ) : null}
                          </div>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          <button
                            type="button"
                            disabled={loadingDocId === a.id}
                            onClick={() => void handleOpenNoticeDoc(a.id, false)}
                            className="aerm-btn-secondary !min-h-[34px] !px-2.5 text-xs"
                          >
                            <Eye className="w-3.5 h-3.5" />
                            {loadingDocId === a.id ? 'Loading...' : 'Preview'}
                          </button>
                          <button
                            type="button"
                            disabled={loadingDocId === a.id}
                            onClick={() => void handleOpenNoticeDoc(a.id, true)}
                            className="aerm-btn-primary !min-h-[34px] !px-2.5 text-xs"
                          >
                            <Download className="w-3.5 h-3.5" />
                            Download
                          </button>
                        </div>
                      </div>
                    )}

                    <div className="flex flex-wrap items-center justify-between gap-2 pt-1 text-xs text-[var(--ink-secondary)]">
                      <button
                        type="button"
                        onClick={() => openMemberByUid(a.authorUid)}
                        className="inline-flex items-center gap-2 hover:text-[var(--primary)] transition text-left"
                      >
                        <MemberAvatar
                          member={authorMember}
                          name={a.authorName}
                          size="xs"
                          onLeave={Boolean(getActiveLeaveForMember(a.authorUid, leaveRequests, todayKey))}
                        />
                        <span>
                          <strong className="text-[var(--ink)] hover:text-[var(--primary)]">
                            {a.authorName}
                          </strong>{' '}
                          • {formatTimestamp(a.createdAt)}
                        </span>
                      </button>

                      <div className="flex items-center gap-2">
                        <button
                          type="button"
                          onClick={() => setExpandedSeenId(expanded ? null : a.id)}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-[var(--bg-subtle)] text-[var(--ink)] font-semibold hover:border-[var(--primary)]"
                        >
                          <Eye className="w-3.5 h-3.5" />
                          Seen by {seenUids.length}
                        </button>
                        {a.isPriorityNotice && !alreadySeen && (
                          <button
                            type="button"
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
                      <div className="rounded-xl bg-[var(--bg-subtle)] p-3 text-xs space-y-1.5">
                        <div className="font-semibold text-[var(--ink)]">
                          Read Receipts ({seenUids.length})
                        </div>
                        <div className="flex flex-wrap gap-1.5">
                          {seenUids.map((uid) => {
                            const m = memberByUid.get(uid);
                            return (
                              <button
                                key={uid}
                                type="button"
                                onClick={() => openMemberByUid(uid)}
                                className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full bg-[var(--bg-surface)] border border-[var(--border)] hover:border-[var(--primary)] transition"
                              >
                                <MemberAvatar member={m} name={m?.displayName || 'M'} size="xs" />
                                <span>{m?.displayName || 'Member'}</span>
                              </button>
                            );
                          })}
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

            {/* Attach inline file OR external link */}
            <div className="space-y-2">
              <div className="flex flex-wrap items-center gap-2">
                <input
                  ref={feedFileInputRef}
                  type="file"
                  className="hidden"
                  onChange={(e) => {
                    const picked = e.target.files?.[0] || null;
                    if (picked && picked.size > 680_000) {
                      showToast('File must be under 680 KB for instant sync.', true);
                      e.target.value = '';
                      return;
                    }
                    setFeedFile(picked);
                    e.target.value = '';
                  }}
                />
                <button
                  type="button"
                  onClick={() => feedFileInputRef.current?.click()}
                  className="aerm-btn-secondary !min-h-[36px] text-xs"
                >
                  <Paperclip className="w-3.5 h-3.5" />
                  {feedFile ? 'Change File' : 'Attach File (max 680 KB)'}
                </button>
                {feedFile && (
                  <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-xl bg-[var(--primary-soft)] text-[var(--primary)] text-xs font-semibold">
                    <FileText className="w-3.5 h-3.5" />
                    <span className="max-w-[180px] truncate">{feedFile.name}</span>
                    <span className="opacity-75">({formatFileSize(feedFile.size)})</span>
                    <button
                      type="button"
                      onClick={() => setFeedFile(null)}
                      aria-label="Remove file"
                      className="ml-0.5 hover:text-[var(--danger)]"
                    >
                      <X className="w-3.5 h-3.5" />
                    </button>
                  </div>
                )}
              </div>

              {!feedFile && (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                  <input
                    className="aerm-input text-xs"
                    placeholder="External link label (optional)"
                    value={feedFileName}
                    onChange={(e) => setFeedFileName(e.target.value)}
                  />
                  <input
                    className="aerm-input text-xs"
                    placeholder="Or paste Drive / Document URL https://..."
                    value={feedUrl}
                    onChange={(e) => setFeedUrl(e.target.value)}
                  />
                </div>
              )}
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
              {feedPosts.map((post) => {
                const authorMember = memberByUid.get(post.authorUid);
                const isInlineAttachment =
                  Boolean(post.driveWebUrl?.startsWith('aerm://attachment/')) ||
                  Boolean(post.driveFileId?.startsWith('inline_'));
                const hasExternalLink =
                  !isInlineAttachment &&
                  Boolean(post.driveWebUrl) &&
                  isSafeHttpUrl(post.driveWebUrl) &&
                  !post.driveWebUrl.includes('aerm.workspace/update');

                return (
                  <article key={post.id} className="aerm-card p-4 space-y-2.5">
                    <div className="flex items-center justify-between gap-2 text-xs">
                      <button
                        type="button"
                        onClick={() => openMemberByUid(post.authorUid)}
                        className="flex items-center gap-2 text-left hover:text-[var(--primary)] transition min-w-0"
                      >
                        <MemberAvatar
                          member={authorMember}
                          name={post.authorName}
                          size="sm"
                          onLeave={Boolean(getActiveLeaveForMember(post.authorUid, leaveRequests, todayKey))}
                        />
                        <div className="min-w-0">
                          <div className="font-bold text-[var(--ink)] hover:text-[var(--primary)] truncate">
                            {post.authorName}
                          </div>
                          <div className="text-[11px] text-[var(--ink-secondary)] truncate">
                            {post.teamName}
                          </div>
                        </div>
                      </button>
                      <span className="text-[var(--ink-secondary)] shrink-0">
                        {formatTimestamp(post.createdAt)}
                      </span>
                    </div>

                    <p className="text-sm whitespace-pre-wrap leading-relaxed">{post.caption}</p>

                    {isInlineAttachment && (
                      <div className="rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-2.5 flex flex-wrap items-center justify-between gap-2">
                        <div className="flex items-center gap-2 min-w-0">
                          <FileText className="w-4 h-4 text-[var(--primary)] shrink-0" />
                          <span className="text-xs font-semibold truncate">
                            {post.fileName || 'Attached File'}
                          </span>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          <button
                            type="button"
                            disabled={loadingDocId === post.id}
                            onClick={() => void handleOpenFeedDoc(post.id, false)}
                            className="aerm-btn-secondary !min-h-[32px] !px-2.5 text-xs"
                          >
                            <Eye className="w-3.5 h-3.5" />
                            {loadingDocId === post.id ? 'Loading...' : 'View'}
                          </button>
                          <button
                            type="button"
                            disabled={loadingDocId === post.id}
                            onClick={() => void handleOpenFeedDoc(post.id, true)}
                            className="aerm-btn-primary !min-h-[32px] !px-2.5 text-xs"
                          >
                            <Download className="w-3.5 h-3.5" />
                            Download
                          </button>
                        </div>
                      </div>
                    )}

                    {hasExternalLink && (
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
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* SUB-TAB 3: Leave Management ONLY (Attendance removed per Android parity) */}
      {subTab === 'leave' && (
        <div className="space-y-4">
          {/* Who's On Leave Today */}
          <div className="aerm-card p-5 space-y-3">
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <CalendarOff className="w-4 h-4 text-[var(--warning)]" />
                <h3 className="text-sm font-bold">
                  On Leave Today ({membersOnLeaveToday.length})
                </h3>
              </div>
              <span className="font-mono-aerm text-[11px] text-[var(--ink-secondary)]">
                {todayKey}
              </span>
            </div>

            {membersOnLeaveToday.length === 0 ? (
              <p className="text-xs text-[var(--ink-secondary)] rounded-xl bg-[var(--bg-subtle)] p-3">
                Everyone is available today — no approved leaves active for {todayKey}.
              </p>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                {membersOnLeaveToday.map(({ member, endDateKey, reason }) => (
                  <button
                    key={memberUidOf(member)}
                    type="button"
                    onClick={() => setProfileMember(member)}
                    className="rounded-xl border border-[var(--warning)]/35 bg-[var(--warning-soft)]/35 p-3 flex items-center gap-3 text-left hover:border-[var(--warning)] transition"
                  >
                    <MemberAvatar member={member} size="md" onLeave />
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-1.5">
                        <span className="text-xs font-bold truncate">{member.displayName}</span>
                        <span className="px-1.5 py-0.5 rounded-full text-[9px] font-bold bg-[var(--warning)] text-white shrink-0">
                          ON LEAVE
                        </span>
                      </div>
                      <div className="text-[11px] text-[var(--ink-secondary)] truncate">
                        {member.teamName} • Until {endDateKey}
                      </div>
                      {reason && (
                        <div className="text-[11px] text-[var(--ink)] truncate mt-0.5">{reason}</div>
                      )}
                    </div>
                  </button>
                ))}
              </div>
            )}
          </div>

          {/* Apply for Leave Form */}
          <form onSubmit={handleSubmitLeave} className="aerm-card p-5 space-y-3">
            <div>
              <h3 className="text-sm font-bold">Apply for Leave</h3>
              <p className="text-xs text-[var(--ink-secondary)] mt-0.5">
                Select your leave dates and reason. Once approved, an On Leave badge appears on your profile automatically.
              </p>
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-semibold mb-1">From Date</label>
                <input
                  type="date"
                  className="aerm-input"
                  value={leaveStart}
                  onChange={(e) => {
                    setLeaveStart(e.target.value);
                    if (e.target.value > leaveEnd) setLeaveEnd(e.target.value);
                  }}
                  required
                />
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">To Date</label>
                <input
                  type="date"
                  className="aerm-input"
                  min={leaveStart}
                  value={leaveEnd}
                  onChange={(e) => setLeaveEnd(e.target.value)}
                  required
                />
              </div>
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Reason</label>
              <textarea
                className="aerm-input min-h-[72px]"
                placeholder="Reason for leave..."
                value={leaveReason}
                onChange={(e) => setLeaveReason(e.target.value)}
                required
              />
            </div>
            <button type="submit" disabled={submittingLeave} className="aerm-btn-primary text-xs">
              <CalendarOff className="w-4 h-4" />
              {submittingLeave ? 'Submitting...' : 'Submit Leave Request'}
            </button>
          </form>

          {/* Leave Requests List */}
          <div className="aerm-card p-5 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h3 className="text-sm font-bold">Leave Requests ({filteredLeaves.length})</h3>
              <div className="flex items-center gap-1.5 flex-wrap">
                {(
                  [
                    { id: 'all', label: 'All' },
                    { id: 'pending', label: `Pending (${pendingLeavesCount})` },
                    { id: 'approved', label: 'Approved' },
                    { id: 'mine', label: 'My Leaves' },
                  ] as const
                ).map((f) => (
                  <button
                    key={f.id}
                    type="button"
                    onClick={() => setLeaveFilter(f.id)}
                    className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold border transition ${
                      leaveFilter === f.id
                        ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                        : 'bg-[var(--bg-subtle)] text-[var(--ink-secondary)] border-[var(--border)]'
                    }`}
                  >
                    {f.label}
                  </button>
                ))}
              </div>
            </div>

            {filteredLeaves.length === 0 ? (
              <p className="text-xs text-[var(--ink-secondary)] py-4 text-center">
                No leave requests match this filter.
              </p>
            ) : (
              <div className="space-y-2.5">
                {filteredLeaves.map((req) => {
                  const reqMember = memberByUid.get(req.uid);
                  const activeToday = isLeaveActiveOnDate(req, todayKey);
                  const isMine = req.uid === user?.uid;

                  return (
                    <div key={req.id} className="rounded-xl bg-[var(--bg-subtle)] p-3.5 space-y-2">
                      <div className="flex items-start justify-between gap-2">
                        <button
                          type="button"
                          onClick={() => openMemberByUid(req.uid)}
                          className="flex items-center gap-2.5 text-left min-w-0 hover:text-[var(--primary)] transition"
                        >
                          <MemberAvatar
                            member={reqMember}
                            name={req.displayName}
                            size="sm"
                            onLeave={activeToday}
                          />
                          <div className="min-w-0">
                            <div className="flex flex-wrap items-center gap-1.5">
                              <span className="text-sm font-bold truncate">{req.displayName}</span>
                              {activeToday && (
                                <span className="px-1.5 py-0.5 rounded-full text-[9px] font-bold bg-[var(--warning)] text-white">
                                  ON LEAVE NOW
                                </span>
                              )}
                            </div>
                            <div className="text-xs text-[var(--ink-secondary)]">
                              {req.teamName} •{' '}
                              <span className="font-mono-aerm text-[var(--ink)]">
                                {req.startDateKey} → {req.endDateKey}
                              </span>
                            </div>
                          </div>
                        </button>

                        <span
                          className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase shrink-0 ${
                            req.status === 'approved'
                              ? 'bg-[var(--success-soft)] text-[var(--success)]'
                              : req.status === 'declined'
                              ? 'bg-[var(--danger-soft)] text-[var(--danger)]'
                              : req.status === 'cancelled'
                              ? 'bg-[var(--bg-surface)] text-[var(--ink-secondary)] border border-[var(--border)]'
                              : 'bg-[var(--warning-soft)] text-[var(--warning)]'
                          }`}
                        >
                          {req.status}
                        </span>
                      </div>

                      <p className="text-xs text-[var(--ink)] leading-relaxed">{req.reason}</p>

                      {/* Approved / Declined / Cancelled By Audit Line */}
                      {req.reviewedByName && req.status !== 'pending' && (
                        <div className="text-[11px] font-medium text-[var(--ink-secondary)] flex flex-wrap items-center gap-1">
                          <span>
                            {req.status === 'approved'
                              ? 'Approved by'
                              : req.status === 'declined'
                              ? 'Declined by'
                              : 'Cancelled by'}{' '}
                            <strong className="text-[var(--ink)]">{req.reviewedByName}</strong>
                          </span>
                          {req.reviewedAt ? (
                            <span>• {formatTimestamp(req.reviewedAt)}</span>
                          ) : null}
                        </div>
                      )}

                      {req.status === 'pending' && (
                        <div className="flex flex-wrap items-center gap-2 pt-1">
                          {isAdminOrOwner && (
                            <>
                              <button
                                type="button"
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
                                    showToast(
                                      err instanceof Error ? err.message : 'Failed.',
                                      true
                                    );
                                  }
                                }}
                                className="aerm-btn-primary !min-h-[36px] text-xs"
                              >
                                Approve
                              </button>
                              <button
                                type="button"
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
                                    showToast(
                                      err instanceof Error ? err.message : 'Failed.',
                                      true
                                    );
                                  }
                                }}
                                className="aerm-btn-secondary !min-h-[36px] text-xs"
                              >
                                Decline
                              </button>
                            </>
                          )}
                          {isMine && (
                            <button
                              type="button"
                              onClick={async () => {
                                if (!window.confirm('Cancel your leave request?')) return;
                                try {
                                  await cancelLeaveRequest(
                                    req.id,
                                    myMembership?.displayName || 'Member'
                                  );
                                  showToast('Leave request cancelled.');
                                } catch (err: unknown) {
                                  showToast(
                                    err instanceof Error ? err.message : 'Failed to cancel.',
                                    true
                                  );
                                }
                              }}
                              className="aerm-btn-secondary !min-h-[36px] text-xs text-[var(--danger)]"
                            >
                              Cancel Request
                            </button>
                          )}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
          </div>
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

            <button
              type="button"
              onClick={() => setIsPriorityNotice((prev) => !prev)}
              className={`w-full text-left flex items-center justify-between gap-3 rounded-xl border p-3 transition ${
                isPriorityNotice
                  ? 'bg-[var(--priority-soft)] border-[var(--priority)]'
                  : 'bg-[var(--bg-subtle)] border-[var(--border)]'
              }`}
            >
              <div>
                <div className="text-xs font-bold text-[var(--priority)]">
                  Priority Notice (On-Screen Popup + Lock-Screen Push)
                </div>
                <div className="text-[11px] text-[var(--ink-secondary)]">
                  Displays an on-screen popup until recipients mark it Seen and tracks read receipts.
                </div>
              </div>
              <span
                className={`w-5 h-5 rounded-md flex items-center justify-center border shrink-0 ${
                  isPriorityNotice
                    ? 'bg-[var(--priority)] border-[var(--priority)] text-white'
                    : 'border-[var(--border)] bg-[var(--bg-surface)]'
                }`}
              >
                {isPriorityNotice && <Check className="w-3.5 h-3.5" />}
              </span>
            </button>

            <div>
              <label className="block text-xs font-semibold mb-1">Target Audience</label>
              <div className="grid grid-cols-3 gap-2">
                {(
                  [
                    { id: 'all_teams', label: 'All Teams' },
                    { id: 'multi_team', label: 'Select Teams' },
                    { id: 'individual', label: 'Individual' },
                  ] as const
                ).map((opt) => (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => {
                      setScope(opt.id);
                      if (opt.id === 'multi_team' && selectedTeamIds.length === 0 && teams[0]) {
                        setSelectedTeamIds([teams[0].id]);
                      }
                    }}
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

            {scope === 'multi_team' && (
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="block text-xs font-semibold">
                    Select Team(s) ({selectedTeamIds.length} selected)
                  </label>
                  {teams.length > 1 && (
                    <button
                      type="button"
                      onClick={() =>
                        setSelectedTeamIds(
                          selectedTeamIds.length === teams.length ? [] : teams.map((t) => t.id)
                        )
                      }
                      className="text-[11px] font-semibold text-[var(--primary)] hover:underline"
                    >
                      {selectedTeamIds.length === teams.length ? 'Clear all' : 'Select all'}
                    </button>
                  )}
                </div>
                <div className="flex flex-wrap gap-1.5 rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-2">
                  {teams.map((t) => {
                    const active = selectedTeamIds.includes(t.id);
                    return (
                      <button
                        key={t.id}
                        type="button"
                        onClick={() => toggleNoticeTeam(t.id)}
                        className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg text-xs font-semibold border transition ${
                          active
                            ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                            : 'bg-[var(--bg-surface)] text-[var(--ink)] border-[var(--border)] hover:border-[var(--primary)]'
                        }`}
                      >
                        {active && <Check className="w-3 h-3" />}
                        <span>{t.name}</span>
                      </button>
                    );
                  })}
                </div>
              </div>
            )}

            {scope === 'individual' && (
              <div className="space-y-2">
                <div className="flex items-center justify-between">
                  <label className="block text-xs font-semibold">
                    Select Members ({targetMemberUids.length} selected)
                  </label>
                  {targetMemberUids.length > 0 && (
                    <button
                      type="button"
                      onClick={() => setTargetMemberUids([])}
                      className="text-[11px] font-semibold text-[var(--primary)] hover:underline"
                    >
                      Clear
                    </button>
                  )}
                </div>
                <div className="relative">
                  <Search className="w-3.5 h-3.5 text-[var(--ink-secondary)] absolute left-3 top-1/2 -translate-y-1/2" />
                  <input
                    className="aerm-input !pl-8 !py-2 text-xs"
                    placeholder="Filter members..."
                    value={memberPickerSearch}
                    onChange={(e) => setMemberPickerSearch(e.target.value)}
                  />
                </div>
                <div className="max-h-40 overflow-y-auto rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-1.5 space-y-1">
                  {filteredPickerMembers.map((m) => {
                    const uid = memberUidOf(m);
                    const checked = targetMemberUids.includes(uid);
                    return (
                      <button
                        key={uid}
                        type="button"
                        onClick={() => toggleTargetMember(uid)}
                        className={`w-full flex items-center gap-2 p-2 rounded-lg text-left text-xs transition ${
                          checked
                            ? 'bg-[var(--primary-soft)] text-[var(--ink)]'
                            : 'hover:bg-[var(--bg-surface)] text-[var(--ink)]'
                        }`}
                      >
                        <span
                          className={`w-4 h-4 rounded flex items-center justify-center border shrink-0 ${
                            checked
                              ? 'bg-[var(--primary)] border-[var(--primary)] text-white'
                              : 'border-[var(--border)] bg-[var(--bg-surface)]'
                          }`}
                        >
                          {checked && <Check className="w-3 h-3" />}
                        </span>
                        <MemberAvatar member={m} size="xs" />
                        <span className="font-medium truncate">{m.displayName}</span>
                        <span className="text-[11px] text-[var(--ink-secondary)] ml-auto truncate max-w-[110px]">
                          {m.teamName}
                        </span>
                      </button>
                    );
                  })}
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

            {/* Optional Document Attachment */}
            <div className="space-y-1.5">
              <label className="block text-xs font-semibold">
                Attach Document / Image (Optional, max 680 KB)
              </label>
              <input
                ref={noticeFileInputRef}
                type="file"
                className="hidden"
                onChange={(e) => {
                  const picked = e.target.files?.[0] || null;
                  if (picked && picked.size > 680_000) {
                    showToast('Notice document must be under 680 KB.', true);
                    e.target.value = '';
                    return;
                  }
                  setNoticeFile(picked);
                  e.target.value = '';
                }}
              />
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => noticeFileInputRef.current?.click()}
                  className="aerm-btn-secondary !min-h-[36px] text-xs"
                >
                  <Upload className="w-3.5 h-3.5" />
                  {noticeFile ? 'Replace File' : 'Choose Document'}
                </button>
                {noticeFile && (
                  <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-xl bg-[var(--primary-soft)] text-[var(--primary)] text-xs font-semibold">
                    <FileText className="w-3.5 h-3.5" />
                    <span className="max-w-[180px] truncate">{noticeFile.name}</span>
                    <span>({formatFileSize(noticeFile.size)})</span>
                    <button
                      type="button"
                      onClick={() => setNoticeFile(null)}
                      aria-label="Remove attachment"
                    >
                      <X className="w-3.5 h-3.5" />
                    </button>
                  </span>
                )}
              </div>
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
                {postingNotice
                  ? 'Sending...'
                  : isPriorityNotice
                  ? 'Send Priority Notice'
                  : 'Publish Announcement'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Document Preview Modal */}
      <DocumentPreviewModal
        document={previewDoc}
        onClose={() => {
          if (previewDoc) URL.revokeObjectURL(previewDoc.blobUrl);
          setPreviewDoc(null);
        }}
      />

      {/* Member Profile Modal */}
      <MemberProfileModal
        member={profileMember}
        onClose={() => setProfileMember(null)}
      />
    </div>
  );
};
