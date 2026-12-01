import React, { useEffect, useMemo, useState } from 'react';
import {
  CalendarPlus,
  Check,
  ChevronDown,
  ChevronUp,
  Clock,
  Download,
  ExternalLink,
  Eye,
  FileText,
  Paperclip,
  Upload,
  Users,
  Video,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import {
  downloadMeetingMomFile,
  resolveMeetingRequest,
  saveMeetingMom,
  scheduleMeeting,
  submitMeetingRequest,
  triggerBrowserDownload,
} from '../lib/repository';
import {
  belongsToTeam,
  formatEpoch,
  formatFileSize,
  formatTimestamp,
  getActiveLeaveForMember,
  isSafeHttpUrl,
  memberHeadTeamIds,
  memberLeaderTeamIds,
  memberUidOf,
  type DownloadedDocument,
  type MeetingPlatform,
  type WorkspaceMeeting,
  type WorkspaceMembership,
} from '../types/aerm';
import { DocumentPreviewModal } from '../components/DocumentPreviewModal';
import { MemberAvatar } from '../components/MemberAvatar';
import { MemberProfileModal } from '../components/MemberProfileModal';

type MeetFilter = 'all' | 'upcoming' | 'completed' | 'requests';

interface MeetsTabProps {
  initialMeetingId?: string | null;
  initialFilter?: MeetFilter | null;
  onClearInitial?: () => void;
}

export const MeetsTab: React.FC<MeetsTabProps> = ({
  initialMeetingId,
  initialFilter,
  onClearInitial,
}) => {
  const {
    user,
    myMembership,
    isAdminOrOwner,
    isCore,
    teams,
    memberships,
    workspaceMeta,
    meetings,
    meetingRequests,
    leaveRequests,
    systemConfig,
    showToast,
  } = useAerm();

  const [filter, setFilter] = useState<MeetFilter>(initialFilter || 'all');
  const [decisionsOpen, setDecisionsOpen] = useState(false);

  // Schedule / Request Modal
  const [showModal, setShowModal] = useState(false);
  const [subject, setSubject] = useState('');
  const [description, setDescription] = useState('');
  const [platform, setPlatform] = useState<MeetingPlatform>('google_meet');
  const [meetingLink, setMeetingLink] = useState('');
  const [scheduledLocal, setScheduledLocal] = useState(() => {
    const dt = new Date(Date.now() + 2 * 60 * 60 * 1000);
    return dt.toISOString().slice(0, 16);
  });
  const [scope, setScope] = useState<'all_teams' | 'specific_team' | 'multi_team' | 'individual'>('all_teams');
  const [targetTeamId, setTargetTeamId] = useState(teams[0]?.id || myMembership?.teamId || '');
  const [selectedTeamIds, setSelectedTeamIds] = useState<string[]>([]);
  const [invitedUids, setInvitedUids] = useState<string[]>([]);
  const [submitting, setSubmitting] = useState(false);

  // MoM editor modal (supports text + PDF/DOCX/image file up to 25 MB)
  const [momMeeting, setMomMeeting] = useState<WorkspaceMeeting | null>(null);
  const [momText, setMomText] = useState('');
  const [momFile, setMomFile] = useState<File | null>(null);
  const [savingMom, setSavingMom] = useState(false);

  // Meeting detail + document preview + member profile modals
  const [detailMeetingId, setDetailMeetingId] = useState<string | null>(initialMeetingId || null);
  const [previewDoc, setPreviewDoc] = useState<DownloadedDocument | null>(null);
  const [loadingDocId, setLoadingDocId] = useState<string | null>(null);
  const [profileMember, setProfileMember] = useState<WorkspaceMembership | null>(null);

  useEffect(() => {
    if (initialFilter) {
      setFilter(initialFilter);
      onClearInitial?.();
    }
  }, [initialFilter, onClearInitial]);

  useEffect(() => {
    if (initialMeetingId) {
      setDetailMeetingId(initialMeetingId);
      onClearInitial?.();
    }
  }, [initialMeetingId, onClearInitial]);

  const canScheduleDirectly =
    isAdminOrOwner ||
    isCore ||
    myMembership?.role === 'team_head' ||
    memberHeadTeamIds(myMembership).length > 0;
  const canRequestMeeting =
    !canScheduleDirectly &&
    (myMembership?.role === 'leader' || memberLeaderTeamIds(myMembership).length > 0);

  const now = Date.now();

  const filteredMeetings = useMemo(() => {
    if (filter === 'upcoming') {
      return meetings.filter((m) => m.status !== 'completed' && m.scheduledAtEpochMs >= now - 60 * 60 * 1000);
    }
    if (filter === 'completed') {
      return meetings.filter((m) => m.status === 'completed' || m.scheduledAtEpochMs < now - 60 * 60 * 1000);
    }
    return meetings;
  }, [meetings, filter, now]);

  const recentDecisions = useMemo(
    () =>
      meetings
        .filter((m) => Boolean((m.momSummary && m.momSummary.trim()) || m.hasMomAttachment || m.momFileName))
        .slice(0, 12),
    [meetings]
  );

  const pendingReqCount = useMemo(
    () => meetingRequests.filter((r) => r.status === 'pending').length,
    [meetingRequests]
  );

  const detailMeeting = useMemo(
    () => (detailMeetingId ? meetings.find((m) => m.id === detailMeetingId) || null : null),
    [meetings, detailMeetingId]
  );

  const resolveMeetingParticipants = (m: WorkspaceMeeting): WorkspaceMembership[] => {
    const activePool = memberships.filter((mem) => (mem.accountStatus || 'active') !== 'suspended');
    if (m.scope === 'all_teams' || m.targetTeamId === 'all') {
      return activePool;
    }
    if (m.scope === 'multi_team' && m.targetTeamIds && m.targetTeamIds.length > 0) {
      return activePool.filter(
        (mem) =>
          m.targetTeamIds!.some((tid) => belongsToTeam(mem, tid)) ||
          (m.invitedMemberUids || []).includes(memberUidOf(mem))
      );
    }
    if (m.scope === 'specific_team' && m.targetTeamId && m.targetTeamId !== 'individual') {
      return activePool.filter(
        (mem) =>
          belongsToTeam(mem, m.targetTeamId) ||
          (m.invitedMemberUids || []).includes(memberUidOf(mem))
      );
    }
    const uidSet = new Set([...(m.invitedMemberUids || []), m.organizerUid].filter(Boolean));
    return activePool.filter((mem) => uidSet.has(memberUidOf(mem)));
  };

  const handleDownloadOrPreviewMom = async (meeting: WorkspaceMeeting, mode: 'preview' | 'download') => {
    setLoadingDocId(`${meeting.id}_${mode}`);
    try {
      const docObj = await downloadMeetingMomFile(meeting.id);
      if (mode === 'download') {
        triggerBrowserDownload(docObj);
        setTimeout(() => URL.revokeObjectURL(docObj.blobUrl), 60_000);
        showToast(`Downloaded ${docObj.fileName}`);
      } else {
        setPreviewDoc(docObj);
      }
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not fetch MOM document.', true);
    } finally {
      setLoadingDocId(null);
    }
  };

  const toggleMultiTeam = (tid: string) => {
    setSelectedTeamIds((prev) =>
      prev.includes(tid) ? prev.filter((id) => id !== tid) : [...prev, tid]
    );
  };

  const toggleInvitedMember = (uid: string) => {
    const clean = uid.trim();
    if (!clean) return;
    setInvitedUids((prev) =>
      prev.includes(clean) ? prev.filter((id) => id !== clean) : [...prev, clean]
    );
  };

  const handleCreateOrRequest = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!subject.trim()) return;
    if (meetingLink.trim() && !isSafeHttpUrl(meetingLink)) {
      showToast('Meeting link must start with https:// or http://', true);
      return;
    }
    if (canScheduleDirectly && scope === 'multi_team' && selectedTeamIds.length === 0) {
      showToast('Select at least one team for a multi-team meeting.', true);
      return;
    }
    if (canScheduleDirectly && scope === 'individual' && invitedUids.length === 0) {
      showToast('Select at least one member for an individual meeting.', true);
      return;
    }

    const scheduledMs = scheduledLocal ? new Date(scheduledLocal).getTime() : Date.now() + 3600000;
    const pickedTeam = teams.find((t) => t.id === (targetTeamId || teams[0]?.id));
    const pickedMultiTeams = teams.filter((t) => selectedTeamIds.includes(t.id));
    const pickedNames = memberships
      .filter((m) => invitedUids.includes(memberUidOf(m)))
      .map((m) => m.displayName);

    setSubmitting(true);
    try {
      if (canScheduleDirectly) {
        const targetLabel =
          scope === 'all_teams'
            ? 'All Teams'
            : scope === 'multi_team'
            ? pickedMultiTeams.map((t) => t.name).join(', ') || 'Multiple Teams'
            : scope === 'individual'
            ? pickedNames.slice(0, 3).join(', ') || 'Invited Members'
            : pickedTeam?.name || 'Team';

        await scheduleMeeting({
          subject,
          description,
          platform,
          meetingLink,
          scheduledAtEpochMs: Number.isFinite(scheduledMs) ? scheduledMs : Date.now() + 3600000,
          scope,
          targetTeamId: pickedTeam?.id || myMembership?.teamId || 'all',
          targetTeamName: targetLabel,
          targetTeamIds: scope === 'multi_team' ? pickedMultiTeams.map((t) => t.id) : undefined,
          targetTeamNames: scope === 'multi_team' ? pickedMultiTeams.map((t) => t.name) : undefined,
          invitedMemberUids: scope === 'individual' ? invitedUids : [],
          invitedMemberNames: scope === 'individual' ? pickedNames : [],
          organizerName: myMembership?.displayName || user?.displayName || 'Organizer',
          memberships,
          workspaceAdminUids: workspaceMeta?.adminUids || [],
          sysConfig: systemConfig,
        });
        showToast('Meeting scheduled & alerts sent!');
      } else {
        await submitMeetingRequest({
          subject,
          description,
          platform,
          meetingLink,
          scheduledAtEpochMs: Number.isFinite(scheduledMs) ? scheduledMs : Date.now() + 3600000,
          teamId: myMembership?.teamId || 'executive',
          teamName: myMembership?.teamName || 'Organization',
          requestedByName: myMembership?.displayName || user?.displayName || 'Leader',
          memberships,
          sysConfig: systemConfig,
        });
        showToast('Meeting request sent for approval!');
      }
      setSubject('');
      setDescription('');
      setMeetingLink('');
      setSelectedTeamIds([]);
      setInvitedUids([]);
      setShowModal(false);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Action failed.', true);
    } finally {
      setSubmitting(false);
    }
  };

  const handleSaveMom = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!momMeeting) return;
    if (!momText.trim() && !momFile && !momMeeting.hasMomAttachment) {
      showToast('Enter MoM summary notes or attach a MOM file.', true);
      return;
    }
    setSavingMom(true);
    try {
      await saveMeetingMom(
        momMeeting,
        momText,
        myMembership?.displayName || user?.displayName || 'Member',
        momFile
      );
      showToast(momFile ? `MoM & "${momFile.name}" uploaded!` : 'Minutes of Meeting saved!');
      setMomMeeting(null);
      setMomText('');
      setMomFile(null);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not save MoM.', true);
    } finally {
      setSavingMom(false);
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold">Meetings &amp; Minutes of Meeting</h2>
          <p className="text-xs text-[var(--ink-secondary)]">
            {meetings.length} meeting{meetings.length === 1 ? '' : 's'} synced • Tap any meeting to view participants &amp; MOM docs
          </p>
        </div>
        {(canScheduleDirectly || canRequestMeeting) && (
          <button
            type="button"
            onClick={() => {
              setSelectedTeamIds([]);
              setInvitedUids([]);
              setShowModal(true);
            }}
            className="aerm-btn-primary text-xs"
          >
            <CalendarPlus className="w-4 h-4" />
            {canScheduleDirectly ? 'Schedule Meeting' : 'Request Meeting'}
          </button>
        )}
      </div>

      {/* Filter Pills */}
      <div className="flex flex-wrap items-center gap-2">
        {(
          [
            { id: 'all', label: 'All' },
            { id: 'upcoming', label: 'Upcoming' },
            { id: 'completed', label: 'Completed' },
            { id: 'requests', label: pendingReqCount > 0 ? `Requests (${pendingReqCount})` : 'Requests' },
          ] as const
        ).map((tab) => (
          <button
            key={tab.id}
            type="button"
            onClick={() => setFilter(tab.id)}
            className={`px-3.5 py-2 rounded-xl text-xs font-semibold border transition ${
              filter === tab.id
                ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                : 'bg-[var(--bg-surface)] text-[var(--ink-secondary)] border-[var(--border)] hover:border-[var(--primary)]'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {/* Collapsible Recent Meeting Decisions & MOM Docs Dropdown */}
      {filter === 'all' && recentDecisions.length > 0 && (
        <div className="aerm-card overflow-hidden">
          <button
            type="button"
            onClick={() => setDecisionsOpen((prev) => !prev)}
            className="w-full p-4 flex items-center justify-between gap-3 text-left hover:bg-[var(--bg-subtle)]/60 transition"
          >
            <div className="flex items-center gap-2.5">
              <div className="w-8 h-8 rounded-xl bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center">
                <FileText className="w-4 h-4" />
              </div>
              <div>
                <div className="text-sm font-bold">Recent Meeting Decisions &amp; MOM Docs ({recentDecisions.length})</div>
                <div className="text-[11px] text-[var(--ink-secondary)]">
                  Tap to view notes or download attached MOM files
                </div>
              </div>
            </div>
            {decisionsOpen ? (
              <ChevronUp className="w-4 h-4 text-[var(--ink-secondary)] shrink-0" />
            ) : (
              <ChevronDown className="w-4 h-4 text-[var(--ink-secondary)] shrink-0" />
            )}
          </button>

          {decisionsOpen && (
            <div className="border-t border-[var(--border)] p-4 space-y-2.5 bg-[var(--bg-subtle)]/40">
              {recentDecisions.map((m) => {
                const hasFile = Boolean(m.hasMomAttachment || m.momFileName);
                return (
                  <div key={`mom_${m.id}`} className="rounded-xl bg-[var(--bg-surface)] border border-[var(--border)] p-3 space-y-2">
                    <div className="flex items-center justify-between gap-2 text-xs">
                      <button
                        type="button"
                        onClick={() => setDetailMeetingId(m.id)}
                        className="font-bold text-left hover:text-[var(--primary)]"
                      >
                        {m.subject}
                      </button>
                      <span className="text-[var(--ink-secondary)] shrink-0">{m.targetTeamName}</span>
                    </div>
                    {m.momSummary && (
                      <p className="text-xs text-[var(--ink-secondary)] whitespace-pre-wrap leading-relaxed">
                        {m.momSummary}
                      </p>
                    )}
                    {hasFile && (
                      <div className="flex flex-wrap items-center gap-2 pt-1">
                        <button
                          type="button"
                          onClick={() => void handleDownloadOrPreviewMom(m, 'preview')}
                          disabled={loadingDocId === `${m.id}_preview`}
                          className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-[var(--primary-soft)] text-[var(--primary)] text-xs font-semibold hover:opacity-85"
                        >
                          <Eye className="w-3.5 h-3.5" />
                          {loadingDocId === `${m.id}_preview` ? 'Opening...' : `Preview ${m.momFileName || 'MOM'}`}
                        </button>
                        <button
                          type="button"
                          onClick={() => void handleDownloadOrPreviewMom(m, 'download')}
                          disabled={loadingDocId === `${m.id}_download`}
                          className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-[var(--bg-subtle)] border border-[var(--border)] text-xs font-semibold hover:border-[var(--primary)]"
                        >
                          <Download className="w-3.5 h-3.5" />
                          {loadingDocId === `${m.id}_download` ? 'Downloading...' : 'Download'}
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* Meeting Requests View (Shows Approved By + Timestamp clearly!) */}
      {filter === 'requests' ? (
        meetingRequests.length === 0 ? (
          <div className="aerm-card p-8 text-center text-sm text-[var(--ink-secondary)]">
            No meeting requests found.
          </div>
        ) : (
          <div className="space-y-3">
            {meetingRequests.map((req) => (
              <article key={req.id} className="aerm-card p-4 space-y-2.5">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <h3 className="text-sm font-bold">{req.subject}</h3>
                    <div className="text-xs text-[var(--ink-secondary)]">
                      Requested by <strong className="text-[var(--ink)]">{req.requestedByName}</strong> ({req.teamName}) •{' '}
                      {formatEpoch(req.scheduledAtEpochMs)}
                    </div>
                  </div>
                  <span
                    className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase shrink-0 ${
                      req.status === 'approved'
                        ? 'bg-[var(--success-soft)] text-[var(--success)]'
                        : req.status === 'rejected'
                        ? 'bg-[var(--danger-soft)] text-[var(--danger)]'
                        : 'bg-[var(--warning-soft)] text-[var(--warning)]'
                    }`}
                  >
                    {req.status}
                  </span>
                </div>
                {req.description && <p className="text-xs text-[var(--ink-secondary)]">{req.description}</p>}
                {req.status !== 'pending' && req.reviewedByName && (
                  <div className="rounded-xl bg-[var(--bg-subtle)] px-3 py-2 text-xs text-[var(--ink-secondary)]">
                    {req.status === 'approved' ? 'Approved by' : 'Declined by'}{' '}
                    <strong className="text-[var(--ink)]">{req.reviewedByName}</strong>
                    {req.reviewedAt ? ` • ${formatTimestamp(req.reviewedAt)}` : ''}
                  </div>
                )}
                {canScheduleDirectly && req.status === 'pending' && (
                  <div className="flex items-center gap-2 pt-1">
                    <button
                      type="button"
                      onClick={async () => {
                        try {
                          await resolveMeetingRequest({
                            request: req,
                            approve: true,
                            reviewerName: myMembership?.displayName || 'Admin',
                            memberships,
                            workspaceAdminUids: workspaceMeta?.adminUids || [],
                            sysConfig: systemConfig,
                          });
                          showToast('Meeting approved & scheduled!');
                        } catch (err: unknown) {
                          showToast(err instanceof Error ? err.message : 'Approval failed.', true);
                        }
                      }}
                      className="aerm-btn-primary !min-h-[36px] text-xs"
                    >
                      Approve &amp; Schedule
                    </button>
                    <button
                      type="button"
                      onClick={async () => {
                        try {
                          await resolveMeetingRequest({
                            request: req,
                            approve: false,
                            reviewerName: myMembership?.displayName || 'Admin',
                            memberships,
                            workspaceAdminUids: workspaceMeta?.adminUids || [],
                            sysConfig: systemConfig,
                          });
                          showToast('Meeting request declined.');
                        } catch (err: unknown) {
                          showToast(err instanceof Error ? err.message : 'Decline failed.', true);
                        }
                      }}
                      className="aerm-btn-secondary !min-h-[36px] text-xs"
                    >
                      Decline
                    </button>
                  </div>
                )}
              </article>
            ))}
          </div>
        )
      ) : filteredMeetings.length === 0 ? (
        <div className="aerm-card p-8 text-center text-sm text-[var(--ink-secondary)]">
          No meetings in this view.
        </div>
      ) : (
        <div className="space-y-3">
          {filteredMeetings.map((m) => {
            const hasMomFile = Boolean(m.hasMomAttachment || m.momFileName);
            const participants = resolveMeetingParticipants(m);
            const matchedReq = meetingRequests.find(
              (r) =>
                r.status === 'approved' &&
                r.subject === m.subject &&
                Math.abs((r.scheduledAtEpochMs || 0) - (m.scheduledAtEpochMs || 0)) < 60_000
            );
            return (
              <article key={m.id} className="aerm-card p-4 sm:p-5 space-y-3">
                <div className="flex items-start justify-between gap-2">
                  <div className="space-y-1 min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span className="px-2 py-0.5 rounded-full text-[10px] font-bold uppercase bg-[var(--primary-soft)] text-[var(--primary)]">
                        {m.platform.replace('_', ' ')}
                      </span>
                      <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                        {m.targetTeamName}
                      </span>
                      {m.status === 'completed' && (
                        <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--success-soft)] text-[var(--success)]">
                          COMPLETED
                        </span>
                      )}
                      {hasMomFile && (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                          <Paperclip className="w-3 h-3" />
                          MOM DOC
                        </span>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => setDetailMeetingId(m.id)}
                      className="text-left text-base font-bold hover:text-[var(--primary)] transition"
                    >
                      {m.subject}
                    </button>
                    {m.description && (
                      <p className="text-xs text-[var(--ink-secondary)] whitespace-pre-wrap line-clamp-2">
                        {m.description}
                      </p>
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => setDetailMeetingId(m.id)}
                    className="aerm-btn-secondary !min-h-[34px] !px-2.5 text-[11px] shrink-0"
                  >
                    <Users className="w-3.5 h-3.5" />
                    {participants.length}
                  </button>
                </div>

                <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-[var(--ink-secondary)]">
                  <span className="inline-flex items-center gap-1">
                    <Clock className="w-3.5 h-3.5" />
                    {formatEpoch(m.scheduledAtEpochMs)}
                  </span>
                  <span>Organizer: <strong className="text-[var(--ink)]">{m.organizerName}</strong></span>
                  {matchedReq?.reviewedByName && (
                    <span>
                      Approved by <strong className="text-[var(--ink)]">{matchedReq.reviewedByName}</strong>
                      {matchedReq.reviewedAt ? ` • ${formatTimestamp(matchedReq.reviewedAt)}` : ''}
                    </span>
                  )}
                </div>

                {/* MOM Summary + File Attachment Preview/Download */}
                {(m.momSummary || hasMomFile) && (
                  <div className="rounded-xl bg-[var(--bg-subtle)] p-3.5 space-y-2">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--primary)]">
                        Minutes of Meeting
                      </div>
                      {m.momSubmittedByName && (
                        <span className="text-[11px] text-[var(--ink-secondary)]">
                          By {m.momSubmittedByName}
                          {m.momSubmittedAt ? ` • ${formatTimestamp(m.momSubmittedAt)}` : ''}
                        </span>
                      )}
                    </div>
                    {m.momSummary && (
                      <p className="text-xs whitespace-pre-wrap leading-relaxed">{m.momSummary}</p>
                    )}
                    {hasMomFile && (
                      <div className="flex flex-wrap items-center gap-2 pt-1">
                        <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-[var(--ink)]">
                          <FileText className="w-3.5 h-3.5 text-[var(--primary)]" />
                          {m.momFileName || 'MOM Attachment'}
                          {m.momSizeBytes ? ` (${formatFileSize(m.momSizeBytes)})` : ''}
                        </span>
                        <div className="flex items-center gap-1.5 ml-auto">
                          <button
                            type="button"
                            onClick={() => void handleDownloadOrPreviewMom(m, 'preview')}
                            disabled={loadingDocId === `${m.id}_preview`}
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-[var(--bg-surface)] border border-[var(--border)] text-xs font-semibold hover:border-[var(--primary)]"
                          >
                            <Eye className="w-3.5 h-3.5" />
                            {loadingDocId === `${m.id}_preview` ? 'Loading...' : 'View'}
                          </button>
                          <button
                            type="button"
                            onClick={() => void handleDownloadOrPreviewMom(m, 'download')}
                            disabled={loadingDocId === `${m.id}_download`}
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-[var(--primary)] text-white text-xs font-semibold"
                          >
                            <Download className="w-3.5 h-3.5" />
                            {loadingDocId === `${m.id}_download` ? 'Saving...' : 'Download'}
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                )}

                <div className="flex flex-wrap items-center gap-2 pt-1">
                  {m.meetingLink && isSafeHttpUrl(m.meetingLink) && (
                    <a
                      href={m.meetingLink}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="aerm-btn-primary !min-h-[38px] text-xs"
                    >
                      <Video className="w-4 h-4" />
                      Join Meeting
                      <ExternalLink className="w-3.5 h-3.5" />
                    </a>
                  )}
                  <button
                    type="button"
                    onClick={() => setDetailMeetingId(m.id)}
                    className="aerm-btn-secondary !min-h-[38px] text-xs"
                  >
                    <Users className="w-4 h-4" />
                    Attendees &amp; Details
                  </button>
                  {(canScheduleDirectly || m.organizerUid === user?.uid) && (
                    <button
                      type="button"
                      onClick={() => {
                        setMomMeeting(m);
                        setMomText(m.momSummary || '');
                        setMomFile(null);
                      }}
                      className="aerm-btn-secondary !min-h-[38px] text-xs"
                    >
                      <FileText className="w-4 h-4" />
                      {m.momSummary || hasMomFile ? 'Update MoM' : 'Submit MoM'}
                    </button>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      )}

      {/* Meeting Detail Modal (Exact Attendees + Full Agenda + MOM Doc) */}
      {detailMeeting && (
        <div
          className="fixed inset-0 z-50 bg-black/65 backdrop-blur-sm flex items-center justify-center p-3 sm:p-5"
          onClick={() => setDetailMeetingId(null)}
        >
          <div
            className="aerm-card max-w-2xl w-full max-h-[90vh] overflow-y-auto p-5 sm:p-6 space-y-5 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div className="space-y-1 min-w-0">
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-bold uppercase bg-[var(--primary-soft)] text-[var(--primary)]">
                    {detailMeeting.platform.replace('_', ' ')}
                  </span>
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                    {detailMeeting.targetTeamName}
                  </span>
                  {detailMeeting.status === 'completed' && (
                    <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--success-soft)] text-[var(--success)]">
                      COMPLETED
                    </span>
                  )}
                </div>
                <h3 className="text-lg font-bold">{detailMeeting.subject}</h3>
                <div className="text-xs text-[var(--ink-secondary)]">
                  {formatEpoch(detailMeeting.scheduledAtEpochMs)} • Organized by{' '}
                  <strong className="text-[var(--ink)]">{detailMeeting.organizerName}</strong>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setDetailMeetingId(null)}
                aria-label="Close meeting details"
                className="p-2 rounded-xl text-[var(--ink-secondary)] hover:bg-[var(--bg-subtle)]"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {detailMeeting.description && (
              <div className="rounded-xl bg-[var(--bg-subtle)] p-3.5 text-sm whitespace-pre-wrap leading-relaxed">
                {detailMeeting.description}
              </div>
            )}

            {/* MOM Section */}
            {(detailMeeting.momSummary || detailMeeting.hasMomAttachment || detailMeeting.momFileName) && (
              <div className="rounded-2xl border border-[var(--primary)]/30 bg-[var(--primary-soft)]/30 p-4 space-y-2.5">
                <div className="flex items-center justify-between gap-2">
                  <div className="text-xs font-bold uppercase tracking-wider text-[var(--primary)]">
                    Minutes of Meeting (MOM)
                  </div>
                  {detailMeeting.momSubmittedByName && (
                    <span className="text-[11px] text-[var(--ink-secondary)]">
                      Submitted by <strong>{detailMeeting.momSubmittedByName}</strong>
                      {detailMeeting.momSubmittedAt ? ` • ${formatTimestamp(detailMeeting.momSubmittedAt)}` : ''}
                    </span>
                  )}
                </div>
                {detailMeeting.momSummary && (
                  <p className="text-xs whitespace-pre-wrap leading-relaxed">{detailMeeting.momSummary}</p>
                )}
                {(detailMeeting.hasMomAttachment || detailMeeting.momFileName) && (
                  <div className="flex flex-wrap items-center gap-2 pt-1">
                    <button
                      type="button"
                      onClick={() => void handleDownloadOrPreviewMom(detailMeeting, 'preview')}
                      className="aerm-btn-secondary !min-h-[36px] text-xs"
                    >
                      <Eye className="w-4 h-4" />
                      Preview {detailMeeting.momFileName || 'MOM File'}
                    </button>
                    <button
                      type="button"
                      onClick={() => void handleDownloadOrPreviewMom(detailMeeting, 'download')}
                      className="aerm-btn-primary !min-h-[36px] text-xs"
                    >
                      <Download className="w-4 h-4" />
                      Download MOM
                    </button>
                  </div>
                )}
              </div>
            )}

            {/* Exact Participants List */}
            {(() => {
              const participants = resolveMeetingParticipants(detailMeeting);
              return (
                <div className="space-y-2.5">
                  <h4 className="text-sm font-bold flex items-center gap-1.5">
                    <Users className="w-4 h-4 text-[var(--primary)]" />
                    Meeting Participants ({participants.length})
                  </h4>
                  {participants.length === 0 ? (
                    <p className="text-xs text-[var(--ink-secondary)]">No participants listed.</p>
                  ) : (
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 max-h-64 overflow-y-auto pr-1">
                      {participants.map((p) => {
                        const uid = memberUidOf(p);
                        const onLeave = Boolean(getActiveLeaveForMember(uid, leaveRequests));
                        return (
                          <button
                            key={uid}
                            type="button"
                            onClick={() => setProfileMember(p)}
                            className="text-left rounded-xl bg-[var(--bg-subtle)] p-2.5 flex items-center gap-2.5 hover:border-[var(--primary)] border border-transparent transition"
                          >
                            <MemberAvatar member={p} size="xs" onLeave={onLeave} />
                            <div className="min-w-0">
                              <div className="text-xs font-bold truncate">
                                {p.displayName}
                                {uid === detailMeeting.organizerUid ? ' (Host)' : ''}
                              </div>
                              <div className="text-[10px] text-[var(--ink-secondary)] truncate">
                                {p.teamName} • {p.designation || 'Member'}
                                {onLeave ? ' • ON LEAVE' : ''}
                              </div>
                            </div>
                          </button>
                        );
                      })}
                    </div>
                  )}
                </div>
              );
            })()}
          </div>
        </div>
      )}

      {/* Schedule / Request Meeting Modal (Now supports Multi-Team selection!) */}
      {showModal && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4">
          <form
            onSubmit={handleCreateOrRequest}
            className="aerm-card max-w-lg w-full max-h-[90vh] overflow-y-auto p-5 sm:p-6 space-y-4 shadow-2xl"
          >
            <div className="flex items-center justify-between">
              <h3 className="text-lg font-bold">
                {canScheduleDirectly ? 'Schedule Meeting' : 'Request Team Meeting'}
              </h3>
              <button
                type="button"
                onClick={() => setShowModal(false)}
                aria-label="Close modal"
                className="p-1.5 rounded-lg text-[var(--ink-secondary)]"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="space-y-3">
              <div>
                <label className="block text-xs font-semibold mb-1">Subject</label>
                <input
                  className="aerm-input"
                  value={subject}
                  onChange={(e) => setSubject(e.target.value)}
                  placeholder="Weekly Sync / Sprint Review"
                  required
                />
              </div>

              <div>
                <label className="block text-xs font-semibold mb-1">Agenda / Notes</label>
                <textarea
                  className="aerm-input min-h-[70px]"
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-semibold mb-1">Platform</label>
                  <select
                    className="aerm-input"
                    value={platform}
                    onChange={(e) => setPlatform(e.target.value as MeetingPlatform)}
                  >
                    <option value="google_meet">Google Meet</option>
                    <option value="zoom">Zoom</option>
                    <option value="other">Other</option>
                  </select>
                </div>
                <div>
                  <label className="block text-xs font-semibold mb-1">Date &amp; Time</label>
                  <input
                    type="datetime-local"
                    className="aerm-input"
                    value={scheduledLocal}
                    onChange={(e) => setScheduledLocal(e.target.value)}
                    required
                  />
                </div>
              </div>

              <div>
                <label className="block text-xs font-semibold mb-1">Meeting URL</label>
                <input
                  className="aerm-input"
                  placeholder="https://meet.google.com/..."
                  value={meetingLink}
                  onChange={(e) => setMeetingLink(e.target.value)}
                />
              </div>

              {canScheduleDirectly && (
                <>
                  <div>
                    <label className="block text-xs font-semibold mb-1">Participants</label>
                    <div className="grid grid-cols-2 sm:grid-cols-4 gap-1.5">
                      {(
                        [
                          { id: 'all_teams', label: 'All Teams' },
                          { id: 'specific_team', label: '1 Team' },
                          { id: 'multi_team', label: 'Multi-Team' },
                          { id: 'individual', label: 'Members' },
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
                  )}

                  {scope === 'multi_team' && (
                    <div className="space-y-1.5">
                      <div className="text-xs font-semibold text-[var(--ink-secondary)]">
                        Select Teams ({selectedTeamIds.length} selected)
                      </div>
                      <div className="max-h-40 overflow-y-auto rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-1.5 space-y-1">
                        {teams.map((t) => {
                          const picked = selectedTeamIds.includes(t.id);
                          return (
                            <button
                              key={t.id}
                              type="button"
                              onClick={() => toggleMultiTeam(t.id)}
                              className={`w-full text-left flex items-center gap-2.5 p-2 rounded-lg text-xs transition border ${
                                picked
                                  ? 'bg-[var(--primary-soft)] border-[var(--primary)]/40'
                                  : 'border-transparent hover:bg-[var(--bg-surface)]'
                              }`}
                            >
                              <span
                                className={`w-4 h-4 rounded flex items-center justify-center border shrink-0 ${
                                  picked
                                    ? 'bg-[var(--primary)] border-[var(--primary)] text-white'
                                    : 'border-[var(--border)] bg-[var(--bg-surface)]'
                                }`}
                              >
                                {picked && <Check className="w-3 h-3" />}
                              </span>
                              <span className="font-semibold">{t.name}</span>
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  )}

                  {scope === 'individual' && (
                    <div className="space-y-1.5">
                      <div className="text-xs font-semibold text-[var(--ink-secondary)]">
                        Select Members ({invitedUids.length} selected)
                      </div>
                      <div className="max-h-40 overflow-y-auto rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-1.5 space-y-1">
                        {memberships
                          .filter((m) => (m.accountStatus || 'active') !== 'suspended')
                          .map((m) => {
                            const mUid = memberUidOf(m);
                            const picked = invitedUids.includes(mUid);
                            return (
                              <button
                                key={mUid}
                                type="button"
                                onClick={() => toggleInvitedMember(mUid)}
                                className={`w-full text-left flex items-center gap-2.5 p-2 rounded-lg text-xs transition border ${
                                  picked
                                    ? 'bg-[var(--primary-soft)] border-[var(--primary)]/40'
                                    : 'border-transparent hover:bg-[var(--bg-surface)]'
                                }`}
                              >
                                <span
                                  className={`w-4 h-4 rounded flex items-center justify-center border shrink-0 ${
                                    picked
                                      ? 'bg-[var(--primary)] border-[var(--primary)] text-white'
                                      : 'border-[var(--border)] bg-[var(--bg-surface)]'
                                  }`}
                                >
                                  {picked && <Check className="w-3 h-3" />}
                                </span>
                                <MemberAvatar member={m} size="xs" />
                                <span className="font-medium truncate">{m.displayName}</span>
                                <span className="text-[var(--ink-secondary)] ml-auto shrink-0">{m.teamName}</span>
                              </button>
                            );
                          })}
                      </div>
                    </div>
                  )}
                </>
              )}
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setShowModal(false)}
                className="aerm-btn-secondary text-xs"
              >
                Cancel
              </button>
              <button type="submit" disabled={submitting} className="aerm-btn-primary text-xs">
                {submitting ? 'Saving...' : canScheduleDirectly ? 'Schedule Meeting' : 'Submit Request'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* MoM Submission Modal (Supports Text + Chunked Document Upload up to 25 MB!) */}
      {momMeeting && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4">
          <form onSubmit={handleSaveMom} className="aerm-card max-w-lg w-full p-6 space-y-4 shadow-2xl">
            <div className="flex items-center justify-between">
              <h3 className="text-base font-bold truncate pr-2">Minutes of Meeting — {momMeeting.subject}</h3>
              <button type="button" onClick={() => setMomMeeting(null)} className="p-1 text-[var(--ink-secondary)]">
                <X className="w-5 h-5" />
              </button>
            </div>

            <div>
              <label className="block text-xs font-semibold mb-1">Summary &amp; Key Decisions</label>
              <textarea
                className="aerm-input min-h-[120px]"
                placeholder="Summarize key decisions, action items, and next steps..."
                value={momText}
                onChange={(e) => setMomText(e.target.value)}
              />
            </div>

            <div className="space-y-1.5">
              <label className="block text-xs font-semibold">
                Attach MOM Document (PDF, DOCX, Image, TXT — up to 25 MB)
              </label>
              <label className="flex items-center justify-center gap-2 rounded-xl border border-dashed border-[var(--primary)]/50 bg-[var(--primary-soft)]/30 p-3.5 cursor-pointer hover:bg-[var(--primary-soft)]/50 transition text-xs font-semibold text-[var(--primary)]">
                <Upload className="w-4 h-4" />
                <span className="truncate">
                  {momFile
                    ? `${momFile.name} (${formatFileSize(momFile.size)})`
                    : momMeeting.momFileName
                    ? `Current: ${momMeeting.momFileName} — Tap to replace`
                    : 'Choose MOM File to Upload'}
                </span>
                <input
                  type="file"
                  className="hidden"
                  onChange={(e) => setMomFile(e.target.files?.[0] || null)}
                />
              </label>
              {momFile && (
                <button
                  type="button"
                  onClick={() => setMomFile(null)}
                  className="text-[11px] font-semibold text-[var(--danger)] hover:underline"
                >
                  Remove selected file
                </button>
              )}
            </div>

            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setMomMeeting(null)} className="aerm-btn-secondary text-xs">
                Cancel
              </button>
              <button type="submit" disabled={savingMom} className="aerm-btn-primary text-xs">
                {savingMom ? 'Uploading & Saving...' : 'Save & Mark Completed'}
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
      <MemberProfileModal member={profileMember} onClose={() => setProfileMember(null)} />
    </div>
  );
};
