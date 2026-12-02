import React, { useEffect, useMemo, useState } from 'react';
import {
  Briefcase,
  CalendarClock,
  CalendarOff,
  Clock,
  Flame,
  ListChecks,
  Mail,
  Phone,
  ShieldCheck,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { loadPrivatePii } from '../lib/repository';
import {
  ROLE_LABELS,
  belongsToTeam,
  formatEpoch,
  formatTimestamp,
  getActiveLeaveForMember,
  hasMixedTeamRoles,
  memberTeamPairs,
  memberUidOf,
  type MemberPrivatePii,
  type WorkspaceMembership,
} from '../types/aerm';
import { MemberAvatar } from './MemberAvatar';

interface MemberProfileModalProps {
  member: WorkspaceMembership | null;
  onClose: () => void;
  onOpenTeam?: (teamId: string) => void;
}

export const MemberProfileModal: React.FC<MemberProfileModalProps> = ({
  member,
  onClose,
  onOpenTeam,
}) => {
  const { user, isAdminOrOwner, teams, tasks, meetings, leaveRequests } = useAerm();
  const [pii, setPii] = useState<MemberPrivatePii | null>(null);
  const [loadingPii, setLoadingPii] = useState(false);

  const memberUid = memberUidOf(member);
  const canViewPii = Boolean(member && (isAdminOrOwner || user?.uid === memberUid));

  useEffect(() => {
    if (!member || !canViewPii) {
      setPii(null);
      return;
    }
    let active = true;
    setLoadingPii(true);
    loadPrivatePii(memberUid)
      .then((res) => {
        if (active) setPii(res);
      })
      .catch(() => {
        if (active) setPii(null);
      })
      .finally(() => {
        if (active) setLoadingPii(false);
      });
    return () => {
      active = false;
    };
  }, [member, memberUid, canViewPii]);

  const teamRolePairs = useMemo(
    () => memberTeamPairs(member, teams),
    [member, teams]
  );

  const activeLeave = useMemo(
    () => (member ? getActiveLeaveForMember(memberUid, leaveRequests) : undefined),
    [member, memberUid, leaveRequests]
  );

  const memberLeaves = useMemo(
    () => leaveRequests.filter((l) => l.uid === memberUid).slice(0, 6),
    [leaveRequests, memberUid]
  );

  const memberTasks = useMemo(() => {
    if (!member) return [];
    return tasks.filter(
      (t) =>
        t.assigneeUids.includes(memberUid) ||
        (t.assigneeUids.length === 0 && belongsToTeam(member, t.teamId))
    );
  }, [tasks, member, memberUid]);

  const memberMeetings = useMemo(() => {
    if (!member) return [];
    return meetings
      .filter(
        (m) =>
          m.scope === 'all_teams' ||
          (m.invitedMemberUids || []).includes(memberUid) ||
          (m.targetTeamIds || []).some((tid) => belongsToTeam(member, tid)) ||
          (m.targetTeamId && m.targetTeamId !== 'multi' && m.targetTeamId !== 'individual' && belongsToTeam(member, m.targetTeamId))
      )
      .slice(0, 6);
  }, [meetings, member, memberUid]);

  if (!member) return null;

  const status = member.accountStatus || 'active';
  const mixedRoles = hasMixedTeamRoles(member);
  const designations = (member.designation || '')
    .split(/[,/|]+/)
    .map((s) => s.trim())
    .filter(Boolean);

  return (
    <div
      className="fixed inset-0 z-50 bg-black/65 backdrop-blur-sm flex items-center justify-center p-3 sm:p-5"
      onClick={onClose}
    >
      <div
        className="aerm-card max-w-2xl w-full max-h-[90vh] overflow-y-auto p-5 sm:p-6 space-y-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header Identity */}
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-3.5 min-w-0">
            <MemberAvatar member={member} size="lg" onLeave={Boolean(activeLeave)} />
            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-1.5">
                <h3 className="text-lg font-bold leading-tight">{member.displayName}</h3>
                <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                  {ROLE_LABELS[member.role]}
                </span>
                <span
                  className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase ${
                    status === 'active'
                      ? 'bg-[var(--success-soft)] text-[var(--success)]'
                      : status === 'inactive'
                      ? 'bg-[var(--warning-soft)] text-[var(--warning)]'
                      : 'bg-[var(--danger-soft)] text-[var(--danger)]'
                  }`}
                >
                  {status}
                </span>
                {activeLeave && (
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--warning-soft)] text-[var(--warning)]">
                    <CalendarOff className="w-3 h-3" />
                    ON LEAVE
                  </span>
                )}
              </div>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs text-[var(--ink-secondary)]">
                <span className="font-mono-aerm font-semibold text-[var(--ink)]">{member.memberIdDisplay}</span>
                <span className="inline-flex items-center gap-1 truncate">
                  <Mail className="w-3.5 h-3.5 shrink-0" />
                  {member.email}
                </span>
              </div>
              <div className="text-[11px] text-[var(--ink-secondary)]">
                Last active: <strong className="text-[var(--ink)]">{member.lastSeenAt ? formatTimestamp(member.lastSeenAt) : 'Not recorded yet'}</strong>
              </div>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="Close member details"
            className="p-2 rounded-xl text-[var(--ink-secondary)] hover:text-[var(--ink)] hover:bg-[var(--bg-subtle)] shrink-0"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Active Leave Banner */}
        {activeLeave && (
          <div className="rounded-xl border border-[var(--warning)]/40 bg-[var(--warning-soft)]/60 p-3.5 space-y-1 text-xs">
            <div className="font-bold text-[var(--warning)] flex items-center gap-1.5">
              <CalendarOff className="w-4 h-4" />
              Currently On Approved Leave ({activeLeave.startDateKey} → {activeLeave.endDateKey})
            </div>
            <p className="text-[var(--ink)]">{activeLeave.reason}</p>
            {activeLeave.reviewedByName && (
              <div className="text-[11px] text-[var(--ink-secondary)]">
                Approved by <strong className="text-[var(--ink)]">{activeLeave.reviewedByName}</strong>
                {activeLeave.reviewedAt ? ` • ${formatTimestamp(activeLeave.reviewedAt)}` : ''}
              </div>
            )}
          </div>
        )}

        {/* Multiple Designations & Team-Scoped Roles Breakdown */}
        <div className="rounded-2xl bg-[var(--bg-subtle)] p-4 space-y-3">
          {designations.length > 0 && (
            <div className="space-y-1.5">
              <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--ink-secondary)] flex items-center gap-1.5">
                <Briefcase className="w-3.5 h-3.5" />
                Designation{designations.length > 1 ? 's' : ''}
              </div>
              <div className="flex flex-wrap gap-1.5">
                {designations.map((des, idx) => (
                  <span
                    key={`${des}_${idx}`}
                    className="px-2.5 py-1 rounded-lg text-xs font-semibold bg-[var(--bg-surface)] border border-[var(--border)] text-[var(--ink)]"
                  >
                    {des}
                  </span>
                ))}
              </div>
            </div>
          )}

          <div className="space-y-1.5">
            <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--ink-secondary)]">
              Departments &amp; Team-Scoped Roles {mixedRoles ? '(Multi-Role)' : ''}
            </div>
            {teamRolePairs.length === 0 ? (
              <span className="text-xs text-[var(--ink-secondary)]">{member.teamName || 'Organization'}</span>
            ) : (
              <div className="flex flex-wrap gap-2">
                {teamRolePairs.map((pair) => {
                  const badgeColor =
                    pair.role === 'team_head'
                      ? 'bg-[var(--priority-soft)] text-[var(--priority)] border-[var(--priority)]/30'
                      : pair.role === 'leader'
                      ? 'bg-[var(--warning-soft)] text-[var(--warning)] border-[var(--warning)]/30'
                      : 'bg-[var(--primary-soft)] text-[var(--primary)] border-[var(--primary)]/25';
                  return (
                    <button
                      key={pair.teamId}
                      type="button"
                      onClick={() => {
                        if (onOpenTeam) {
                          onClose();
                          onOpenTeam(pair.teamId);
                        }
                      }}
                      className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border text-xs font-semibold transition ${
                        onOpenTeam ? 'hover:opacity-85 cursor-pointer' : 'cursor-default'
                      } ${badgeColor}`}
                    >
                      <span>{pair.teamName}</span>
                      <span className="opacity-60">•</span>
                      <span className="font-bold">{ROLE_LABELS[pair.role]}</span>
                    </button>
                  );
                })}
              </div>
            )}
          </div>
          {(member.requestedByName || member.approvedByName || member.addedByName) && (
            <div className="pt-2 border-t border-[var(--border)] text-xs text-[var(--ink-secondary)]">
              <span className="font-bold uppercase tracking-wider text-[10px] mr-1.5">Onboarding:</span>
              {member.requestedByName && member.approvedByName ? (
                <>
                  Requested by <strong className="text-[var(--ink)]">{member.requestedByName}</strong> • Approved by{' '}
                  <strong className="text-[var(--ink)]">{member.approvedByName}</strong>
                </>
              ) : member.approvedByName ? (
                <>
                  Approved by <strong className="text-[var(--ink)]">{member.approvedByName}</strong>
                </>
              ) : (
                <>
                  Added by <strong className="text-[var(--ink)]">{member.addedByName}</strong>
                </>
              )}
            </div>
          )}
        </div>

        {/* Assigned Tasks */}
        <section className="space-y-2.5">
          <div className="flex items-center justify-between">
            <h4 className="text-sm font-bold flex items-center gap-1.5">
              <ListChecks className="w-4 h-4 text-[var(--primary)]" />
              Assigned Tasks ({memberTasks.length})
            </h4>
            <span className="text-[11px] text-[var(--ink-secondary)]">
              {memberTasks.filter((t) => t.status === 'completed').length} completed
            </span>
          </div>
          {memberTasks.length === 0 ? (
            <p className="text-xs text-[var(--ink-secondary)] rounded-xl bg-[var(--bg-subtle)] p-3">
              No active or recent tasks assigned to this member.
            </p>
          ) : (
            <div className="space-y-2 max-h-56 overflow-y-auto pr-1">
              {memberTasks.map((t) => {
                const done = (t.checkpointDoneFlags || []).filter(Boolean).length;
                const total = (t.checkpointTitles || []).length || 1;
                const pct = Math.round((done / total) * 100);
                return (
                  <div key={t.id} className="rounded-xl bg-[var(--bg-subtle)] p-3 space-y-1.5">
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex items-center gap-1.5 min-w-0">
                        {t.isPriority && <Flame className="w-3.5 h-3.5 text-[var(--priority)] shrink-0" />}
                        <span className="text-xs font-bold truncate">{t.title}</span>
                      </div>
                      <span className="text-[10px] font-bold uppercase px-2 py-0.5 rounded-full bg-[var(--bg-surface)] text-[var(--ink-secondary)] shrink-0">
                        {t.status.replace('_', ' ')} • {pct}%
                      </span>
                    </div>
                    <div className="flex items-center justify-between text-[11px] text-[var(--ink-secondary)]">
                      <span>{t.teamName}</span>
                      <span className="inline-flex items-center gap-1">
                        <Clock className="w-3 h-3" />
                        Due {formatEpoch(t.deadlineEpochMs)}
                      </span>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        {/* Meetings */}
        <section className="space-y-2.5">
          <h4 className="text-sm font-bold flex items-center gap-1.5">
            <CalendarClock className="w-4 h-4 text-[var(--warning)]" />
            Recent &amp; Upcoming Meetings ({memberMeetings.length})
          </h4>
          {memberMeetings.length === 0 ? (
            <p className="text-xs text-[var(--ink-secondary)] rounded-xl bg-[var(--bg-subtle)] p-3">
              No meetings found for this member.
            </p>
          ) : (
            <div className="space-y-1.5">
              {memberMeetings.map((m) => (
                <div key={m.id} className="rounded-xl bg-[var(--bg-subtle)] px-3 py-2 flex items-center justify-between gap-2 text-xs">
                  <div className="min-w-0">
                    <div className="font-semibold truncate">{m.subject}</div>
                    <div className="text-[11px] text-[var(--ink-secondary)]">{m.targetTeamName}</div>
                  </div>
                  <span className="text-[11px] text-[var(--ink-secondary)] shrink-0">
                    {formatEpoch(m.scheduledAtEpochMs)}
                  </span>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* Leave History */}
        {memberLeaves.length > 0 && (
          <section className="space-y-2">
            <h4 className="text-sm font-bold flex items-center gap-1.5">
              <CalendarOff className="w-4 h-4 text-[var(--warning)]" />
              Leave History ({memberLeaves.length})
            </h4>
            <div className="space-y-1.5">
              {memberLeaves.map((l) => (
                <div key={l.id} className="rounded-xl bg-[var(--bg-subtle)] p-3 text-xs space-y-1">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-semibold">{l.startDateKey} → {l.endDateKey}</span>
                    <span
                      className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase ${
                        l.status === 'approved'
                          ? 'bg-[var(--success-soft)] text-[var(--success)]'
                          : l.status === 'declined'
                          ? 'bg-[var(--danger-soft)] text-[var(--danger)]'
                          : 'bg-[var(--warning-soft)] text-[var(--warning)]'
                      }`}
                    >
                      {l.status}
                    </span>
                  </div>
                  <p className="text-[var(--ink-secondary)]">{l.reason}</p>
                  {l.reviewedByName && (
                    <div className="text-[11px] text-[var(--ink-secondary)]">
                      {l.status === 'approved' ? 'Approved' : 'Reviewed'} by{' '}
                      <strong className="text-[var(--ink)]">{l.reviewedByName}</strong>
                      {l.reviewedAt ? ` • ${formatTimestamp(l.reviewedAt)}` : ''}
                    </div>
                  )}
                </div>
              ))}
            </div>
          </section>
        )}

        {/* Zero-Trust Private Vault (Owner/Admin or Self only) */}
        {canViewPii && (
          <section className="rounded-2xl border border-[var(--border)] p-4 space-y-2">
            <div className="flex items-center gap-2 text-xs font-bold text-[var(--primary)]">
              <ShieldCheck className="w-4 h-4" />
              Private Contact &amp; Identity Record
            </div>
            {loadingPii ? (
              <p className="text-xs text-[var(--ink-secondary)]">Loading private record...</p>
            ) : !pii ? (
              <p className="text-xs text-[var(--ink-secondary)]">
                No private details submitted by this member yet.
              </p>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 text-xs">
                <div>
                  <div className="text-[10px] uppercase text-[var(--ink-secondary)]">Full Legal Name</div>
                  <div className="font-semibold">{pii.fullName || '—'}</div>
                </div>
                <div>
                  <div className="text-[10px] uppercase text-[var(--ink-secondary)]">Phone</div>
                  <div className="font-mono-aerm font-semibold flex items-center gap-1">
                    <Phone className="w-3 h-3 text-[var(--ink-secondary)]" />
                    {pii.phoneNumber || '—'}
                  </div>
                </div>
                <div>
                  <div className="text-[10px] uppercase text-[var(--ink-secondary)]">Date of Birth</div>
                  <div className="font-semibold">{pii.dateOfBirth || '—'}</div>
                </div>
                <div>
                  <div className="text-[10px] uppercase text-[var(--ink-secondary)]">Aadhaar</div>
                  <div className="font-mono-aerm font-semibold">{pii.aadhaarNumber || '—'}</div>
                </div>
              </div>
            )}
          </section>
        )}
      </div>
    </div>
  );
};
