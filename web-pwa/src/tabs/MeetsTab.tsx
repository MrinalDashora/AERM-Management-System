import React, { useMemo, useState } from 'react';
import {
  CalendarPlus,
  ChevronDown,
  ChevronUp,
  Clock,
  ExternalLink,
  FileText,
  Video,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import {
  resolveMeetingRequest,
  saveMeetingMom,
  scheduleMeeting,
  submitMeetingRequest,
} from '../lib/repository';
import { formatEpoch, isSafeHttpUrl, type MeetingPlatform, type WorkspaceMeeting } from '../types/aerm';

type MeetFilter = 'all' | 'upcoming' | 'completed' | 'requests';

export const MeetsTab: React.FC = () => {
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
    systemConfig,
    showToast,
  } = useAerm();

  const [filter, setFilter] = useState<MeetFilter>('all');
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
  const [scope, setScope] = useState<'all_teams' | 'specific_team' | 'individual'>('all_teams');
  const [targetTeamId, setTargetTeamId] = useState(teams[0]?.id || myMembership?.teamId || '');
  const [invitedUids, setInvitedUids] = useState<string[]>([]);
  const [submitting, setSubmitting] = useState(false);

  // MoM editor modal
  const [momMeeting, setMomMeeting] = useState<WorkspaceMeeting | null>(null);
  const [momText, setMomText] = useState('');
  const [savingMom, setSavingMom] = useState(false);

  const canScheduleDirectly =
    isAdminOrOwner || isCore || myMembership?.role === 'team_head';
  const canRequestMeeting = myMembership?.role === 'leader';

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
    () => meetings.filter((m) => Boolean(m.momSummary && m.momSummary.trim())).slice(0, 8),
    [meetings]
  );

  const pendingReqCount = useMemo(
    () => meetingRequests.filter((r) => r.status === 'pending').length,
    [meetingRequests]
  );

  const handleCreateOrRequest = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!subject.trim()) return;
    if (meetingLink.trim() && !isSafeHttpUrl(meetingLink)) {
      showToast('Meeting link must start with https:// or http://', true);
      return;
    }

    const scheduledMs = scheduledLocal ? new Date(scheduledLocal).getTime() : Date.now() + 3600000;
    const pickedTeam = teams.find((t) => t.id === (targetTeamId || teams[0]?.id));
    const pickedNames = memberships
      .filter((m) => invitedUids.includes(m.uid))
      .map((m) => m.displayName);

    setSubmitting(true);
    try {
      if (canScheduleDirectly) {
        const targetLabel =
          scope === 'all_teams'
            ? 'All Teams'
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
    setSavingMom(true);
    try {
      await saveMeetingMom(
        momMeeting,
        momText,
        myMembership?.displayName || user?.displayName || 'Member'
      );
      showToast('Minutes of Meeting saved!');
      setMomMeeting(null);
      setMomText('');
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
          <h2 className="text-lg font-bold">Meetings &amp; Decisions</h2>
          <p className="text-xs text-[var(--ink-secondary)]">
            {meetings.length} meeting{meetings.length === 1 ? '' : 's'} synced
          </p>
        </div>
        {(canScheduleDirectly || canRequestMeeting) && (
          <button onClick={() => setShowModal(true)} className="aerm-btn-primary text-xs">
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

      {/* Collapsible Recent Meeting Decisions Dropdown — STRICTLY under "All" filter (v1.4 parity) */}
      {filter === 'all' && recentDecisions.length > 0 && (
        <div className="aerm-card overflow-hidden">
          <button
            onClick={() => setDecisionsOpen((prev) => !prev)}
            className="w-full p-4 flex items-center justify-between gap-3 text-left hover:bg-[var(--bg-subtle)]/60 transition"
          >
            <div className="flex items-center gap-2.5">
              <div className="w-8 h-8 rounded-xl bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center">
                <FileText className="w-4 h-4" />
              </div>
              <div>
                <div className="text-sm font-bold">Recent Meeting Decisions ({recentDecisions.length})</div>
                <div className="text-[11px] text-[var(--ink-secondary)]">
                  Tap to expand recorded Minutes of Meeting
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
              {recentDecisions.map((m) => (
                <div key={`mom_${m.id}`} className="rounded-xl bg-[var(--bg-surface)] border border-[var(--border)] p-3 space-y-1">
                  <div className="flex items-center justify-between gap-2 text-xs">
                    <span className="font-bold">{m.subject}</span>
                    <span className="text-[var(--ink-secondary)] shrink-0">{m.targetTeamName}</span>
                  </div>
                  <p className="text-xs text-[var(--ink-secondary)] whitespace-pre-wrap leading-relaxed">
                    {m.momSummary}
                  </p>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Meeting Requests View */}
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
                      Requested by {req.requestedByName} ({req.teamName}) • {formatEpoch(req.scheduledAtEpochMs)}
                    </div>
                  </div>
                  <span
                    className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase ${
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
                {canScheduleDirectly && req.status === 'pending' && (
                  <div className="flex items-center gap-2 pt-1">
                    <button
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
          {filteredMeetings.map((m) => (
            <article key={m.id} className="aerm-card p-4 sm:p-5 space-y-3">
              <div className="flex items-start justify-between gap-2">
                <div className="space-y-1 min-w-0">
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
                  </div>
                  <h3 className="text-base font-bold">{m.subject}</h3>
                  {m.description && (
                    <p className="text-xs text-[var(--ink-secondary)] whitespace-pre-wrap">{m.description}</p>
                  )}
                </div>
              </div>

              <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-[var(--ink-secondary)]">
                <span className="inline-flex items-center gap-1">
                  <Clock className="w-3.5 h-3.5" />
                  {formatEpoch(m.scheduledAtEpochMs)}
                </span>
                <span>Organizer: {m.organizerName}</span>
              </div>

              {m.momSummary && (
                <div className="rounded-xl bg-[var(--bg-subtle)] p-3 space-y-1">
                  <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--primary)]">
                    Minutes of Meeting
                  </div>
                  <p className="text-xs whitespace-pre-wrap leading-relaxed">{m.momSummary}</p>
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
                {(canScheduleDirectly || m.organizerUid === user?.uid) && (
                  <button
                    onClick={() => {
                      setMomMeeting(m);
                      setMomText(m.momSummary || '');
                    }}
                    className="aerm-btn-secondary !min-h-[38px] text-xs"
                  >
                    <FileText className="w-4 h-4" />
                    {m.momSummary ? 'Edit MoM' : 'Record MoM'}
                  </button>
                )}
              </div>
            </article>
          ))}
        </div>
      )}

      {/* Schedule / Request Meeting Modal */}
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
                    <div className="grid grid-cols-3 gap-2">
                      {(
                        [
                          { id: 'all_teams', label: 'All Teams' },
                          { id: 'specific_team', label: 'Team' },
                          { id: 'individual', label: 'Members' },
                        ] as const
                      ).map((opt) => (
                        <button
                          key={opt.id}
                          type="button"
                          onClick={() => setScope(opt.id)}
                          className={`py-2 rounded-xl text-xs font-semibold border ${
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

                  {scope === 'individual' && (
                    <div className="max-h-32 overflow-y-auto rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-2 space-y-1">
                      {memberships
                        .filter((m) => (m.accountStatus || 'active') !== 'suspended')
                        .map((m) => (
                          <label key={m.uid} className="flex items-center gap-2 p-1 text-xs cursor-pointer">
                            <input
                              type="checkbox"
                              checked={invitedUids.includes(m.uid)}
                              onChange={() =>
                                setInvitedUids((prev) =>
                                  prev.includes(m.uid)
                                    ? prev.filter((id) => id !== m.uid)
                                    : [...prev, m.uid]
                                )
                              }
                              className="accent-[var(--primary)]"
                            />
                            <span className="font-medium">{m.displayName}</span>
                            <span className="text-[var(--ink-secondary)] ml-auto">{m.teamName}</span>
                          </label>
                        ))}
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

      {/* MoM Modal */}
      {momMeeting && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4">
          <form onSubmit={handleSaveMom} className="aerm-card max-w-lg w-full p-6 space-y-4 shadow-2xl">
            <div className="flex items-center justify-between">
              <h3 className="text-base font-bold">Minutes of Meeting — {momMeeting.subject}</h3>
              <button type="button" onClick={() => setMomMeeting(null)} className="p-1 text-[var(--ink-secondary)]">
                <X className="w-5 h-5" />
              </button>
            </div>
            <textarea
              className="aerm-input min-h-[140px]"
              placeholder="Summarize key decisions, action items, and next steps..."
              value={momText}
              onChange={(e) => setMomText(e.target.value)}
              required
            />
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setMomMeeting(null)} className="aerm-btn-secondary text-xs">
                Cancel
              </button>
              <button type="submit" disabled={savingMom} className="aerm-btn-primary text-xs">
                {savingMom ? 'Saving...' : 'Save Decisions'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
