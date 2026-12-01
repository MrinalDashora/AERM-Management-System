import React, { useMemo, useState } from 'react';
import {
  BookOpen,
  CalendarClock,
  CalendarOff,
  Edit3,
  Layers,
  ListChecks,
  Save,
  Users,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { upsertDepartmentInfo } from '../lib/repository';
import {
  ROLE_LABELS,
  ROLE_RANK,
  belongsToTeam,
  formatEpoch,
  getActiveLeaveForMember,
  memberUidOf,
  roleForTeam,
  type WorkspaceMembership,
} from '../types/aerm';
import { MemberAvatar } from './MemberAvatar';

interface TeamDetailModalProps {
  teamId: string | null;
  onClose: () => void;
  onSelectMember: (member: WorkspaceMembership) => void;
}

export const TeamDetailModal: React.FC<TeamDetailModalProps> = ({
  teamId,
  onClose,
  onSelectMember,
}) => {
  const {
    myMembership,
    isAdminOrOwner,
    teams,
    departments,
    memberships,
    tasks,
    meetings,
    leaveRequests,
    showToast,
  } = useAerm();

  const team = useMemo(() => teams.find((t) => t.id === teamId) || null, [teams, teamId]);
  const deptInfo = useMemo(
    () => departments.find((d) => d.teamId === teamId || d.id === teamId) || null,
    [departments, teamId]
  );

  const [editingDept, setEditingDept] = useState(false);
  const [descDraft, setDescDraft] = useState('');
  const [guideDraft, setGuideDraft] = useState('');
  const [savingDept, setSavingDept] = useState(false);

  const teamMembers = useMemo(() => {
    if (!teamId) return [];
    return memberships
      .filter((m) => belongsToTeam(m, teamId))
      .sort((a, b) => {
        const ra = ROLE_RANK[roleForTeam(a, teamId)] ?? 9;
        const rb = ROLE_RANK[roleForTeam(b, teamId)] ?? 9;
        if (ra !== rb) return ra - rb;
        return (a.displayName || '').localeCompare(b.displayName || '');
      });
  }, [memberships, teamId]);

  const teamTasks = useMemo(
    () => (teamId ? tasks.filter((t) => t.teamId === teamId) : []),
    [tasks, teamId]
  );

  const teamMeetings = useMemo(
    () =>
      teamId
        ? meetings
            .filter(
              (m) =>
                m.targetTeamId === teamId ||
                (m.targetTeamIds || []).includes(teamId)
            )
            .slice(0, 6)
        : [],
    [meetings, teamId]
  );

  if (!teamId || !team) return null;

  const canEditDept =
    isAdminOrOwner ||
    (belongsToTeam(myMembership, teamId) && roleForTeam(myMembership, teamId) === 'team_head');

  const handleOpenEdit = () => {
    setDescDraft(deptInfo?.description || '');
    setGuideDraft(deptInfo?.guidelines || '');
    setEditingDept(true);
  };

  const handleSaveDept = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingDept(true);
    try {
      await upsertDepartmentInfo({
        teamId: team.id,
        teamName: team.name,
        description: descDraft,
        guidelines: guideDraft,
        updatedByName: myMembership?.displayName || 'Admin',
      });
      showToast(`${team.name} guidelines saved!`);
      setEditingDept(false);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not save department guidelines.', true);
    } finally {
      setSavingDept(false);
    }
  };

  const activeTasksCount = teamTasks.filter((t) => t.status !== 'completed').length;

  return (
    <div
      className="fixed inset-0 z-50 bg-black/65 backdrop-blur-sm flex items-center justify-center p-3 sm:p-5"
      onClick={onClose}
    >
      <div
        className="aerm-card max-w-2xl w-full max-h-[90vh] overflow-y-auto p-5 sm:p-6 space-y-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-11 h-11 rounded-2xl bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center shrink-0">
              <Layers className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <h3 className="text-lg font-bold truncate">{team.name}</h3>
              <p className="text-xs text-[var(--ink-secondary)]">
                {teamMembers.length} member{teamMembers.length === 1 ? '' : 's'} • {activeTasksCount} active task
                {activeTasksCount === 1 ? '' : 's'}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close team details"
            className="p-2 rounded-xl text-[var(--ink-secondary)] hover:text-[var(--ink)] hover:bg-[var(--bg-subtle)]"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Department Info & Guidelines */}
        <section className="rounded-2xl bg-[var(--bg-subtle)] p-4 space-y-2.5">
          <div className="flex items-center justify-between gap-2">
            <h4 className="text-xs font-bold uppercase tracking-wider text-[var(--primary)] flex items-center gap-1.5">
              <BookOpen className="w-3.5 h-3.5" />
              Department Overview &amp; Guidelines
            </h4>
            {canEditDept && !editingDept && (
              <button
                type="button"
                onClick={handleOpenEdit}
                className="inline-flex items-center gap-1 text-xs font-semibold text-[var(--primary)] hover:underline"
              >
                <Edit3 className="w-3.5 h-3.5" />
                Edit
              </button>
            )}
          </div>

          {editingDept ? (
            <form onSubmit={handleSaveDept} className="space-y-3">
              <div>
                <label className="block text-xs font-semibold mb-1">Department Description</label>
                <textarea
                  className="aerm-input min-h-[68px] text-xs"
                  placeholder="What does this department own and deliver?"
                  value={descDraft}
                  onChange={(e) => setDescDraft(e.target.value)}
                />
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">Team Guidelines &amp; SOPs</label>
                <textarea
                  className="aerm-input min-h-[96px] text-xs"
                  placeholder="Workflow rules, checklists, handoff expectations..."
                  value={guideDraft}
                  onChange={(e) => setGuideDraft(e.target.value)}
                />
              </div>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setEditingDept(false)}
                  className="aerm-btn-secondary !min-h-[36px] text-xs"
                >
                  Cancel
                </button>
                <button type="submit" disabled={savingDept} className="aerm-btn-primary !min-h-[36px] text-xs">
                  <Save className="w-3.5 h-3.5" />
                  {savingDept ? 'Saving...' : 'Save Guidelines'}
                </button>
              </div>
            </form>
          ) : deptInfo && (deptInfo.description || deptInfo.guidelines) ? (
            <div className="space-y-2 text-xs">
              {deptInfo.description && (
                <p className="text-[var(--ink)] whitespace-pre-wrap leading-relaxed">{deptInfo.description}</p>
              )}
              {deptInfo.guidelines && (
                <div className="rounded-xl bg-[var(--bg-surface)] border border-[var(--border)] p-3 whitespace-pre-wrap text-[var(--ink-secondary)] leading-relaxed">
                  {deptInfo.guidelines}
                </div>
              )}
              {deptInfo.updatedByName && (
                <div className="text-[11px] text-[var(--ink-secondary)]">
                  Last updated by {deptInfo.updatedByName}
                </div>
              )}
            </div>
          ) : (
            <p className="text-xs text-[var(--ink-secondary)]">
              No department description or guidelines added yet.
              {canEditDept ? ' Tap Edit to publish team guidelines.' : ''}
            </p>
          )}
        </section>

        {/* Team Member Roster */}
        <section className="space-y-2.5">
          <h4 className="text-sm font-bold flex items-center gap-1.5">
            <Users className="w-4 h-4 text-[var(--primary)]" />
            Team Members ({teamMembers.length})
          </h4>
          {teamMembers.length === 0 ? (
            <p className="text-xs text-[var(--ink-secondary)] rounded-xl bg-[var(--bg-subtle)] p-4 text-center">
              No members assigned to {team.name} yet.
            </p>
          ) : (
            <div className="space-y-2">
              {teamMembers.map((m) => {
                const uid = memberUidOf(m);
                const scopedRole = roleForTeam(m, team.id);
                const activeLeave = getActiveLeaveForMember(uid, leaveRequests);
                const roleBadgeStyle =
                  scopedRole === 'team_head'
                    ? 'bg-[var(--priority-soft)] text-[var(--priority)]'
                    : scopedRole === 'leader'
                    ? 'bg-[var(--warning-soft)] text-[var(--warning)]'
                    : 'bg-[var(--primary-soft)] text-[var(--primary)]';
                return (
                  <button
                    key={uid}
                    type="button"
                    onClick={() => onSelectMember(m)}
                    className="w-full text-left rounded-xl bg-[var(--bg-subtle)] hover:border-[var(--primary)] border border-transparent p-3 flex items-center justify-between gap-3 transition"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <MemberAvatar member={m} size="sm" onLeave={Boolean(activeLeave)} />
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="text-sm font-bold truncate">{m.displayName}</span>
                          <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${roleBadgeStyle}`}>
                            {ROLE_LABELS[scopedRole]}
                          </span>
                          {activeLeave && (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--warning-soft)] text-[var(--warning)]">
                              <CalendarOff className="w-3 h-3" />
                              ON LEAVE
                            </span>
                          )}
                        </div>
                        <div className="text-xs text-[var(--ink-secondary)] truncate">
                          {m.designation || 'Member'} • {m.memberIdDisplay}
                        </div>
                      </div>
                    </div>
                    <span className="text-[11px] font-semibold text-[var(--primary)] shrink-0">View</span>
                  </button>
                );
              })}
            </div>
          )}
        </section>

        {/* Team Tasks & Meetings Summary */}
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div className="rounded-xl bg-[var(--bg-subtle)] p-3.5 space-y-2">
            <div className="text-xs font-bold flex items-center gap-1.5">
              <ListChecks className="w-4 h-4 text-[var(--primary)]" />
              Team Tasks ({teamTasks.length})
            </div>
            {teamTasks.length === 0 ? (
              <p className="text-[11px] text-[var(--ink-secondary)]">No tasks assigned to this team.</p>
            ) : (
              <div className="space-y-1.5">
                {teamTasks.slice(0, 4).map((t) => (
                  <div key={t.id} className="text-xs flex items-center justify-between gap-2">
                    <span className="truncate font-medium">{t.title}</span>
                    <span className="text-[10px] uppercase text-[var(--ink-secondary)] shrink-0">
                      {t.status.replace('_', ' ')}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="rounded-xl bg-[var(--bg-subtle)] p-3.5 space-y-2">
            <div className="text-xs font-bold flex items-center gap-1.5">
              <CalendarClock className="w-4 h-4 text-[var(--warning)]" />
              Team Meetings ({teamMeetings.length})
            </div>
            {teamMeetings.length === 0 ? (
              <p className="text-[11px] text-[var(--ink-secondary)]">No team meetings yet.</p>
            ) : (
              <div className="space-y-1.5">
                {teamMeetings.slice(0, 4).map((m) => (
                  <div key={m.id} className="text-xs flex items-center justify-between gap-2">
                    <span className="truncate font-medium">{m.subject}</span>
                    <span className="text-[10px] text-[var(--ink-secondary)] shrink-0">
                      {formatEpoch(m.scheduledAtEpochMs)}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
