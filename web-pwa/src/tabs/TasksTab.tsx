import React, { useEffect, useMemo, useState } from 'react';
import {
  Check,
  CheckCircle2,
  Circle,
  Clock,
  Eye,
  Flame,
  Plus,
  Search,
  Trash2,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { acceptTask, createTask, deleteTask, toggleTaskCheckpoint } from '../lib/repository';
import {
  belongsToTeam,
  formatEpoch,
  getActiveLeaveForMember,
  memberHeadTeamIds,
  memberLeaderTeamIds,
  memberUidOf,
  type TaskStatus,
  type WorkspaceMembership,
  type WorkspaceTask,
} from '../types/aerm';
import { MemberAvatar } from '../components/MemberAvatar';
import { MemberProfileModal } from '../components/MemberProfileModal';

interface TasksTabProps {
  initialTaskId?: string | null;
  onClearInitialTask?: () => void;
}

export const TasksTab: React.FC<TasksTabProps> = ({ initialTaskId, onClearInitialTask }) => {
  const {
    user,
    myMembership,
    isAdminOrOwner,
    isCore,
    teams,
    memberships,
    tasks,
    leaveRequests,
    systemConfig,
    showToast,
  } = useAerm();

  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | TaskStatus>('all');
  const [assignedToMeOnly, setAssignedToMeOnly] = useState(false);
  const [teamFilter, setTeamFilter] = useState<string>('all');
  const [showCreate, setShowCreate] = useState(false);

  // Detail modal state
  const [detailTaskId, setDetailTaskId] = useState<string | null>(initialTaskId || null);
  const [profileMember, setProfileMember] = useState<WorkspaceMembership | null>(null);

  // Create form state (supports multi-team selection)
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [selectedTeamIds, setSelectedTeamIds] = useState<string[]>(() => {
    const initial = teams[0]?.id || myMembership?.teamId || '';
    return initial ? [initial] : [];
  });
  const [selectedAssignees, setSelectedAssignees] = useState<string[]>([]);
  const [assigneeSearch, setAssigneeSearch] = useState('');
  const [deadlineLocal, setDeadlineLocal] = useState(() => {
    const dt = new Date(Date.now() + 48 * 60 * 60 * 1000);
    return dt.toISOString().slice(0, 16);
  });
  const [requiredHours, setRequiredHours] = useState('4');
  const [checkpointsRaw, setCheckpointsRaw] = useState('Research & Plan\nExecution\nFinal Review');
  const [isPriority, setIsPriority] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [busyTaskId, setBusyTaskId] = useState<string | null>(null);
  const [busyCheckpointKey, setBusyCheckpointKey] = useState<string | null>(null);

  useEffect(() => {
    if (initialTaskId) {
      setDetailTaskId(initialTaskId);
      onClearInitialTask?.();
    }
  }, [initialTaskId, onClearInitialTask]);

  const canCreateTask =
    isAdminOrOwner ||
    isCore ||
    myMembership?.role === 'team_head' ||
    myMembership?.role === 'leader' ||
    memberHeadTeamIds(myMembership).length > 0 ||
    memberLeaderTeamIds(myMembership).length > 0;

  const memberByUid = useMemo(() => {
    const map = new Map<string, WorkspaceMembership>();
    memberships.forEach((m) => {
      const uid = memberUidOf(m);
      if (uid) map.set(uid, m);
    });
    return map;
  }, [memberships]);

  const myAssignedCount = useMemo(() => {
    const uid = user?.uid || '';
    if (!uid) return 0;
    return tasks.filter((t) => (t.assigneeUids || []).includes(uid)).length;
  }, [tasks, user]);

  const filteredTasks = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const myUid = user?.uid || '';
    const list = tasks.filter((t) => {
      if (assignedToMeOnly && !(t.assigneeUids || []).includes(myUid)) return false;
      if (statusFilter !== 'all' && t.status !== statusFilter) return false;
      if (teamFilter !== 'all') {
        const taskTeams = Array.from(new Set([...(t.teamIds || []), t.teamId].filter(Boolean)));
        if (!taskTeams.includes(teamFilter)) return false;
      }
      if (!q) return true;
      const hay = [
        t.title,
        t.description,
        t.teamName,
        ...(t.teamNames || []),
        t.createdByName,
        ...(t.assigneeNames || []),
        ...(t.checkpointTitles || []),
      ]
        .join(' ')
        .toLowerCase();
      return hay.includes(q);
    });
    // Sort latest/nearest deadline -> farthest deadline (active first when viewing All)
    return [...list].sort((a, b) => {
      if (statusFilter === 'all') {
        const aDone = a.status === 'completed' ? 1 : 0;
        const bDone = b.status === 'completed' ? 1 : 0;
        if (aDone !== bDone) return aDone - bDone;
      }
      const da = a.deadlineEpochMs > 0 ? a.deadlineEpochMs : Number.MAX_SAFE_INTEGER;
      const db = b.deadlineEpochMs > 0 ? b.deadlineEpochMs : Number.MAX_SAFE_INTEGER;
      if (da !== db) return da - db;
      return (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0);
    });
  }, [tasks, statusFilter, assignedToMeOnly, teamFilter, searchQuery, user]);

  const detailTask: WorkspaceTask | null = useMemo(
    () => (detailTaskId ? tasks.find((t) => t.id === detailTaskId) || null : null),
    [tasks, detailTaskId]
  );

  const effectiveTeamIds = useMemo(() => {
    if (selectedTeamIds.length > 0) return selectedTeamIds;
    const fallback = teams[0]?.id || myMembership?.teamId || 'executive';
    return fallback ? [fallback] : [];
  }, [selectedTeamIds, teams, myMembership]);

  const toggleCreateTeam = (tid: string) => {
    setSelectedTeamIds((prev) => {
      if (prev.includes(tid)) {
        return prev.length <= 1 ? prev : prev.filter((id) => id !== tid);
      }
      return [...prev, tid];
    });
  };

  const teamMembersForCreate = useMemo(() => {
    const q = assigneeSearch.trim().toLowerCase();
    return memberships.filter((m) => {
      const uid = memberUidOf(m);
      if (!uid) return false;
      if ((m.accountStatus || 'active') === 'suspended') return false;
      if (!effectiveTeamIds.some((tid) => belongsToTeam(m, tid))) return false;
      if (!q) return true;
      return (
        m.displayName.toLowerCase().includes(q) ||
        (m.designation || '').toLowerCase().includes(q) ||
        (m.memberIdDisplay || '').toLowerCase().includes(q)
      );
    });
  }, [memberships, effectiveTeamIds, assigneeSearch]);

  // Deterministic toggle using exact normalized uid (fixes multi-select/deselect glitch!)
  const toggleAssignee = (uid: string) => {
    const clean = uid.trim();
    if (!clean) return;
    setSelectedAssignees((prev) =>
      prev.includes(clean) ? prev.filter((id) => id !== clean) : [...prev, clean]
    );
  };

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    const pickedIds = effectiveTeamIds;
    const pickedNames = pickedIds.map(
      (id) => teams.find((t) => t.id === id)?.name || myMembership?.teamName || id
    );
    const primaryTeamId = pickedIds[0] || myMembership?.teamId || 'executive';
    const resolvedTeamName = pickedNames.join(', ').slice(0, 120) || 'Organization';
    const assigneeObjs = selectedAssignees
      .map((uid) => memberByUid.get(uid))
      .filter((m): m is WorkspaceMembership => Boolean(m));
    const deadlineMs = deadlineLocal ? new Date(deadlineLocal).getTime() : Date.now() + 86400000;

    setSubmitting(true);
    try {
      await createTask({
        title,
        description,
        teamId: primaryTeamId,
        teamName: resolvedTeamName,
        teamIds: pickedIds,
        teamNames: pickedNames,
        assigneeUids: assigneeObjs.map((m) => memberUidOf(m)),
        assigneeNames: assigneeObjs.map((m) => m.displayName),
        deadlineEpochMs: Number.isFinite(deadlineMs) ? deadlineMs : Date.now() + 86400000,
        requiredHours: Number(requiredHours) || 2,
        checkpointTitles: checkpointsRaw.split('\n').map((s) => s.trim()).filter(Boolean),
        isPriority: isAdminOrOwner ? isPriority : false,
        createdByName: myMembership?.displayName || user?.displayName || 'Member',
        memberships,
        sysConfig: systemConfig,
      });
      showToast('Task created & notifications sent!');
      setTitle('');
      setDescription('');
      setSelectedAssignees([]);
      setAssigneeSearch('');
      setIsPriority(false);
      setShowCreate(false);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to create task.', true);
    } finally {
      setSubmitting(false);
    }
  };

  const handleAccept = async (taskId: string) => {
    const t = tasks.find((x) => x.id === taskId);
    if (!t) return;
    setBusyTaskId(taskId);
    try {
      await acceptTask(t, myMembership?.displayName || user?.displayName || 'Member', systemConfig);
      showToast('Task accepted — moved to Ongoing.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not accept task.', true);
    } finally {
      setBusyTaskId(null);
    }
  };

  const handleToggleCheckpoint = async (task: WorkspaceTask, idx: number) => {
    const key = `${task.id}_${idx}`;
    if (busyCheckpointKey === key) return;
    setBusyCheckpointKey(key);
    try {
      const actorName = myMembership?.displayName || user?.displayName || 'Member';
      await toggleTaskCheckpoint(task, idx, actorName);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not update checkpoint.', true);
    } finally {
      setBusyCheckpointKey(null);
    }
  };

  const handleDelete = async (taskId: string) => {
    if (!window.confirm('Delete this task permanently?')) return;
    setBusyTaskId(taskId);
    try {
      await deleteTask(taskId);
      if (detailTaskId === taskId) setDetailTaskId(null);
      showToast('Task deleted.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not delete task.', true);
    } finally {
      setBusyTaskId(null);
    }
  };

  return (
    <div className="space-y-4">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold">Tasks &amp; Checkpoints</h2>
          <p className="text-xs text-[var(--ink-secondary)]">
            {filteredTasks.length} of {tasks.length} task{tasks.length === 1 ? '' : 's'} shown
          </p>
        </div>
        {canCreateTask && (
          <button
            type="button"
            onClick={() => {
              setSelectedAssignees([]);
              setAssigneeSearch('');
              setShowCreate(true);
            }}
            className="aerm-btn-primary text-xs"
          >
            <Plus className="w-4 h-4" />
            New Task
          </button>
        )}
      </div>

      {/* Search Bar */}
      <div className="relative">
        <Search className="w-4 h-4 text-[var(--ink-secondary)] absolute left-3.5 top-1/2 -translate-y-1/2" />
        <input
          className="aerm-input !pl-10"
          placeholder="Search tasks by title, description, assignee, team, or checkpoint..."
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
        />
        {searchQuery && (
          <button
            type="button"
            onClick={() => setSearchQuery('')}
            aria-label="Clear search"
            className="absolute right-3 top-1/2 -translate-y-1/2 p-1 rounded-lg text-[var(--ink-secondary)] hover:text-[var(--ink)]"
          >
            <X className="w-4 h-4" />
          </button>
        )}
      </div>

      {/* Status, Assigned to Me & Team Filter Row */}
      <div className="flex flex-wrap items-center gap-2">
        <button
          type="button"
          onClick={() => setAssignedToMeOnly((prev) => !prev)}
          className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-semibold transition border ${
            assignedToMeOnly
              ? 'bg-[var(--primary)] text-white border-[var(--primary)] shadow-sm'
              : 'bg-[var(--bg-surface)] text-[var(--ink)] border-[var(--border)] hover:border-[var(--primary)]'
          }`}
        >
          <UserCheck className="w-3.5 h-3.5" />
          <span>Assigned to Me ({myAssignedCount})</span>
        </button>

        {(['all', 'not_started', 'ongoing', 'completed'] as const).map((st) => {
          const labels: Record<typeof st, string> = {
            all: 'All',
            not_started: 'Pending',
            ongoing: 'Ongoing',
            completed: 'Completed',
          };
          const active = statusFilter === st;
          return (
            <button
              key={st}
              type="button"
              onClick={() => setStatusFilter(st)}
              className={`px-3.5 py-2 rounded-xl text-xs font-semibold transition border ${
                active
                  ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                  : 'bg-[var(--bg-surface)] text-[var(--ink-secondary)] border-[var(--border)] hover:border-[var(--primary)]'
              }`}
            >
              {labels[st]}
            </button>
          );
        })}

        {teams.length > 1 && (
          <select
            value={teamFilter}
            onChange={(e) => setTeamFilter(e.target.value)}
            aria-label="Filter tasks by team"
            className="aerm-input !w-auto !py-2 !text-xs ml-auto"
          >
            <option value="all">All Teams</option>
            {teams.map((t) => (
              <option key={t.id} value={t.id}>
                {t.name}
              </option>
            ))}
          </select>
        )}
      </div>

      {/* Task List */}
      {filteredTasks.length === 0 ? (
        <div className="aerm-card p-8 text-center text-sm text-[var(--ink-secondary)]">
          No tasks match your current search or filters.
        </div>
      ) : (
        <div className="space-y-3">
          {filteredTasks.map((task) => {
            const titles = task.checkpointTitles || [];
            const flags = Array.from({ length: titles.length }, (_, i) =>
              Boolean(task.checkpointDoneFlags?.[i])
            );
            const doneCount = flags.filter(Boolean).length;
            const total = titles.length || 1;
            const pct = Math.round((doneCount / total) * 100);
            const myUid = user?.uid || '';
            const isAssigned = task.assigneeUids.includes(myUid) || task.assigneeUids.length === 0;
            const hasAccepted = (task.acceptedByUids || []).includes(myUid);
            const showAccept =
              task.status !== 'completed' &&
              task.requiresAcceptance !== false &&
              isAssigned &&
              !hasAccepted;
            const canDelete =
              isAdminOrOwner ||
              task.createdByUid === myUid ||
              (myMembership?.role === 'team_head' && belongsToTeam(myMembership, task.teamId));

            const statusBadge = {
              not_started: 'bg-[var(--warning-soft)] text-[var(--warning)]',
              ongoing: 'bg-[var(--primary-soft)] text-[var(--primary)]',
              completed: 'bg-[var(--success-soft)] text-[var(--success)]',
            }[task.status];

            return (
              <article key={task.id} className="aerm-card p-4 sm:p-5 space-y-3">
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0 space-y-1 flex-1">
                    <div className="flex flex-wrap items-center gap-1.5">
                      {task.isPriority && (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--priority-soft)] text-[var(--priority)]">
                          <Flame className="w-3 h-3" />
                          PRIORITY
                        </span>
                      )}
                      <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase ${statusBadge}`}>
                        {task.status.replace('_', ' ')}
                      </span>
                      <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                        {task.teamName}
                      </span>
                    </div>
                    <button
                      type="button"
                      onClick={() => setDetailTaskId(task.id)}
                      className="text-left text-base font-bold leading-snug hover:text-[var(--primary)] transition"
                    >
                      {task.title}
                    </button>
                    {task.description && (
                      <p className="text-xs text-[var(--ink-secondary)] whitespace-pre-wrap leading-relaxed line-clamp-3">
                        {task.description}
                      </p>
                    )}
                  </div>
                  <div className="flex items-center gap-1 shrink-0">
                    <button
                      type="button"
                      onClick={() => setDetailTaskId(task.id)}
                      aria-label="View task details"
                      className="p-2 rounded-xl text-[var(--ink-secondary)] hover:text-[var(--primary)] hover:bg-[var(--primary-soft)]/60 transition"
                    >
                      <Eye className="w-4 h-4" />
                    </button>
                    {canDelete && (
                      <button
                        type="button"
                        onClick={() => void handleDelete(task.id)}
                        disabled={busyTaskId === task.id}
                        aria-label="Delete task"
                        className="p-2 rounded-xl text-[var(--ink-secondary)] hover:text-[var(--danger)] hover:bg-[var(--danger-soft)] transition"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    )}
                  </div>
                </div>

                {/* Meta Row with Clickable Assignee Chips */}
                <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-[var(--ink-secondary)]">
                  <span className="inline-flex items-center gap-1">
                    <Clock className="w-3.5 h-3.5" />
                    Due {formatEpoch(task.deadlineEpochMs)}
                  </span>
                  <span>By {task.createdByName}</span>
                  {task.assigneeUids.length > 0 ? (
                    <div className="flex flex-wrap items-center gap-1">
                      {task.assigneeUids.slice(0, 4).map((uid, idx) => {
                        const member = memberByUid.get(uid);
                        const name = member?.displayName || task.assigneeNames?.[idx] || 'Member';
                        return (
                          <button
                            key={`${task.id}_asgn_${uid}`}
                            type="button"
                            onClick={() => member && setProfileMember(member)}
                            className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-[var(--bg-subtle)] text-[11px] font-medium text-[var(--ink)] hover:border-[var(--primary)] border border-transparent transition"
                          >
                            <MemberAvatar member={member} name={name} size="xs" />
                            <span>{name}</span>
                          </button>
                        );
                      })}
                      {task.assigneeUids.length > 4 && (
                        <span className="text-[11px]">+{task.assigneeUids.length - 4} more</span>
                      )}
                    </div>
                  ) : (
                    <span>Assignees: Entire Team</span>
                  )}
                </div>

                {/* Accept Task CTA */}
                {showAccept && (
                  <button
                    type="button"
                    onClick={() => void handleAccept(task.id)}
                    disabled={busyTaskId === task.id}
                    className="aerm-btn-primary w-full sm:w-auto text-xs"
                  >
                    <UserCheck className="w-4 h-4" />
                    {busyTaskId === task.id ? 'Accepting...' : 'Accept Task'}
                  </button>
                )}

                {/* Progress Bar + Deterministic Checkpoints */}
                {titles.length > 0 && (
                  <div className="space-y-2 pt-1">
                    <div className="flex items-center justify-between text-xs font-semibold">
                      <span className="text-[var(--ink-secondary)]">
                        Checkpoints ({doneCount}/{titles.length})
                      </span>
                      <span className="font-mono-aerm text-[var(--primary)]">{pct}%</span>
                    </div>
                    <div className="h-2 rounded-full bg-[var(--bg-subtle)] overflow-hidden">
                      <div
                        className="h-full rounded-full bg-[var(--primary)] transition-all duration-300"
                        style={{ width: `${pct}%` }}
                      />
                    </div>
                    <div className="space-y-1 pt-1">
                      {titles.map((cpTitle, idx) => {
                        const checked = flags[idx];
                        const clearedBy = (task.checkpointCompletedBy?.[idx] || '').trim();
                        const cpKey = `${task.id}_${idx}`;
                        const isBusy = busyCheckpointKey === cpKey;
                        return (
                          <button
                            key={task.checkpointIds?.[idx] ? `${task.id}_${task.checkpointIds[idx]}_${idx}` : cpKey}
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              void handleToggleCheckpoint(task, idx);
                            }}
                            disabled={isBusy}
                            className={`w-full text-left flex items-start gap-2.5 p-2 rounded-xl hover:bg-[var(--bg-subtle)] transition ${
                              isBusy ? 'opacity-60' : ''
                            }`}
                          >
                            {checked ? (
                              <CheckCircle2 className="w-4 h-4 text-[var(--success)] shrink-0 mt-0.5" />
                            ) : (
                              <Circle className="w-4 h-4 text-[var(--ink-secondary)] shrink-0 mt-0.5" />
                            )}
                            <div className="min-w-0 flex-1">
                              <span
                                className={`block text-xs ${
                                  checked ? 'line-through text-[var(--ink-secondary)]' : 'text-[var(--ink)]'
                                }`}
                              >
                                {cpTitle}
                              </span>
                              {checked && clearedBy && (
                                <span className="block text-[10px] font-semibold text-[var(--success)] mt-0.5">
                                  Cleared by {clearedBy}
                                </span>
                              )}
                            </div>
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

      {/* Task Detail Modal */}
      {detailTask && (
        <div
          className="fixed inset-0 z-50 bg-black/65 backdrop-blur-sm flex items-center justify-center p-3 sm:p-5"
          onClick={() => setDetailTaskId(null)}
        >
          <div
            className="aerm-card max-w-xl w-full max-h-[90vh] overflow-y-auto p-5 sm:p-6 space-y-4 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div className="space-y-1 min-w-0">
                <div className="flex flex-wrap items-center gap-1.5">
                  {detailTask.isPriority && (
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--priority-soft)] text-[var(--priority)]">
                      <Flame className="w-3 h-3" />
                      PRIORITY
                    </span>
                  )}
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-bold uppercase bg-[var(--primary-soft)] text-[var(--primary)]">
                    {detailTask.status.replace('_', ' ')}
                  </span>
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                    {detailTask.teamName}
                  </span>
                </div>
                <h3 className="text-lg font-bold leading-snug">{detailTask.title}</h3>
              </div>
              <button
                type="button"
                onClick={() => setDetailTaskId(null)}
                aria-label="Close task detail"
                className="p-2 rounded-xl text-[var(--ink-secondary)] hover:bg-[var(--bg-subtle)]"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {detailTask.description && (
              <p className="text-sm text-[var(--ink)] whitespace-pre-wrap leading-relaxed rounded-xl bg-[var(--bg-subtle)] p-3.5">
                {detailTask.description}
              </p>
            )}

            <div className="grid grid-cols-2 sm:grid-cols-3 gap-2 text-xs">
              <div className="rounded-xl bg-[var(--bg-subtle)] p-2.5">
                <div className="text-[10px] text-[var(--ink-secondary)] uppercase">Deadline</div>
                <div className="font-semibold mt-0.5">{formatEpoch(detailTask.deadlineEpochMs)}</div>
              </div>
              <div className="rounded-xl bg-[var(--bg-subtle)] p-2.5">
                <div className="text-[10px] text-[var(--ink-secondary)] uppercase">Est. Effort</div>
                <div className="font-semibold mt-0.5">{detailTask.requiredHours || 0} hrs</div>
              </div>
              <div className="rounded-xl bg-[var(--bg-subtle)] p-2.5">
                <div className="text-[10px] text-[var(--ink-secondary)] uppercase">Created By</div>
                <div className="font-semibold mt-0.5 truncate">{detailTask.createdByName}</div>
              </div>
            </div>

            {/* Assignees & Acceptance */}
            <div className="space-y-2">
              <h4 className="text-xs font-bold uppercase tracking-wider text-[var(--ink-secondary)] flex items-center gap-1.5">
                <Users className="w-3.5 h-3.5" />
                Assignees ({detailTask.assigneeUids.length || 'Team-Wide'})
              </h4>
              {detailTask.assigneeUids.length === 0 ? (
                <p className="text-xs text-[var(--ink-secondary)]">Assigned to all members of {detailTask.teamName}.</p>
              ) : (
                <div className="space-y-1.5">
                  {detailTask.assigneeUids.map((uid, idx) => {
                    const member = memberByUid.get(uid);
                    const accepted = (detailTask.acceptedByUids || []).includes(uid);
                    const onLeave = Boolean(getActiveLeaveForMember(uid, leaveRequests));
                    return (
                      <button
                        key={`dt_${uid}`}
                        type="button"
                        onClick={() => member && setProfileMember(member)}
                        className="w-full text-left rounded-xl bg-[var(--bg-subtle)] p-2.5 flex items-center justify-between gap-2 hover:border-[var(--primary)] border border-transparent transition"
                      >
                        <div className="flex items-center gap-2.5 min-w-0">
                          <MemberAvatar
                            member={member}
                            name={detailTask.assigneeNames?.[idx] || 'Member'}
                            size="xs"
                            onLeave={onLeave}
                          />
                          <div className="min-w-0">
                            <div className="text-xs font-bold truncate">
                              {member?.displayName || detailTask.assigneeNames?.[idx] || 'Member'}
                            </div>
                            <div className="text-[10px] text-[var(--ink-secondary)] truncate">
                              {member?.designation || 'Team Member'}
                              {onLeave ? ' • ON LEAVE' : ''}
                            </div>
                          </div>
                        </div>
                        <span
                          className={`px-2 py-0.5 rounded-full text-[10px] font-bold shrink-0 ${
                            accepted
                              ? 'bg-[var(--success-soft)] text-[var(--success)]'
                              : 'bg-[var(--warning-soft)] text-[var(--warning)]'
                          }`}
                        >
                          {accepted ? 'Accepted' : 'Pending'}
                        </span>
                      </button>
                    );
                  })}
                </div>
              )}
            </div>

            {/* Interactive Checkpoints */}
            {(detailTask.checkpointTitles || []).length > 0 && (
              <div className="space-y-2">
                <h4 className="text-xs font-bold uppercase tracking-wider text-[var(--ink-secondary)]">
                  Checkpoints
                </h4>
                <div className="space-y-1">
                  {detailTask.checkpointTitles.map((cpTitle, idx) => {
                    const checked = Boolean(detailTask.checkpointDoneFlags?.[idx]);
                    const clearedBy = (detailTask.checkpointCompletedBy?.[idx] || '').trim();
                    const cpKey = `${detailTask.id}_${idx}`;
                    return (
                      <button
                        key={`dt_cp_${idx}`}
                        type="button"
                        onClick={() => void handleToggleCheckpoint(detailTask, idx)}
                        disabled={busyCheckpointKey === cpKey}
                        className="w-full text-left flex items-start gap-2.5 p-2.5 rounded-xl bg-[var(--bg-subtle)] hover:border-[var(--primary)] border border-transparent transition"
                      >
                        {checked ? (
                          <CheckCircle2 className="w-4 h-4 text-[var(--success)] shrink-0 mt-0.5" />
                        ) : (
                          <Circle className="w-4 h-4 text-[var(--ink-secondary)] shrink-0 mt-0.5" />
                        )}
                        <div className="min-w-0 flex-1">
                          <span className={`block text-xs ${checked ? 'line-through text-[var(--ink-secondary)]' : ''}`}>
                            {cpTitle}
                          </span>
                          {checked && clearedBy && (
                            <span className="block text-[10px] font-semibold text-[var(--success)] mt-0.5">
                              Cleared by {clearedBy}
                            </span>
                          )}
                        </div>
                      </button>
                    );
                  })}
                </div>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Create Task Modal */}
      {showCreate && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4">
          <form
            onSubmit={handleCreate}
            className="aerm-card max-w-lg w-full max-h-[90vh] overflow-y-auto p-5 sm:p-6 space-y-4 shadow-2xl"
          >
            <div className="flex items-center justify-between">
              <h3 className="text-lg font-bold">Create New Task</h3>
              <button
                type="button"
                onClick={() => setShowCreate(false)}
                aria-label="Close modal"
                className="p-1.5 rounded-lg text-[var(--ink-secondary)] hover:text-[var(--ink)]"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="space-y-3">
              <div>
                <label className="block text-xs font-semibold mb-1">Task Title</label>
                <input
                  className="aerm-input"
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  placeholder="e.g. Finalize Q4 Launch Assets"
                  required
                />
              </div>

              <div>
                <label className="block text-xs font-semibold mb-1">Description</label>
                <textarea
                  className="aerm-input min-h-[76px]"
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="Key deliverables, links, or notes..."
                />
              </div>

              {/* Multi-Team Selection */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="block text-xs font-semibold">
                    Select Team(s) ({effectiveTeamIds.length} selected)
                  </label>
                  {teams.length > 1 && (
                    <button
                      type="button"
                      onClick={() =>
                        setSelectedTeamIds(
                          effectiveTeamIds.length === teams.length
                            ? [teams[0].id]
                            : teams.map((t) => t.id)
                        )
                      }
                      className="text-[11px] font-semibold text-[var(--primary)] hover:underline"
                    >
                      {effectiveTeamIds.length === teams.length ? 'Select one' : 'Select all teams'}
                    </button>
                  )}
                </div>
                <div className="flex flex-wrap gap-1.5 rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-2">
                  {teams.map((t) => {
                    const active = effectiveTeamIds.includes(t.id);
                    return (
                      <button
                        key={t.id}
                        type="button"
                        onClick={() => toggleCreateTeam(t.id)}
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

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-semibold mb-1">Estimated Hours</label>
                  <input
                    type="number"
                    min={1}
                    max={500}
                    className="aerm-input"
                    value={requiredHours}
                    onChange={(e) => setRequiredHours(e.target.value)}
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold mb-1">Deadline</label>
                  <input
                    type="datetime-local"
                    className="aerm-input"
                    value={deadlineLocal}
                    onChange={(e) => setDeadlineLocal(e.target.value)}
                    required
                  />
                </div>
              </div>

              {/* Deterministic Assignee Picker (Fixes wrong-member selection/deselection glitch) */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="block text-xs font-semibold">
                    Assignees ({selectedAssignees.length} selected)
                  </label>
                  {selectedAssignees.length > 0 && (
                    <button
                      type="button"
                      onClick={() => setSelectedAssignees([])}
                      className="text-[11px] font-semibold text-[var(--primary)] hover:underline"
                    >
                      Clear all
                    </button>
                  )}
                </div>
                <input
                  type="text"
                  className="aerm-input !py-1.5 !text-xs"
                  placeholder="Filter team members..."
                  value={assigneeSearch}
                  onChange={(e) => setAssigneeSearch(e.target.value)}
                />
                <div className="max-h-40 overflow-y-auto rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-1.5 space-y-1">
                  {teamMembersForCreate.length === 0 ? (
                    <p className="text-xs text-[var(--ink-secondary)] p-2">
                      No active members in this team yet.
                    </p>
                  ) : (
                    teamMembersForCreate.map((m) => {
                      const mUid = memberUidOf(m);
                      const isSelected = selectedAssignees.includes(mUid);
                      const onLeave = Boolean(getActiveLeaveForMember(mUid, leaveRequests));
                      return (
                        <button
                          key={mUid}
                          type="button"
                          onClick={() => toggleAssignee(mUid)}
                          className={`w-full text-left flex items-center gap-2.5 p-2 rounded-lg text-xs transition border ${
                            isSelected
                              ? 'bg-[var(--primary-soft)] border-[var(--primary)]/40 text-[var(--ink)]'
                              : 'bg-transparent border-transparent hover:bg-[var(--bg-surface)] text-[var(--ink)]'
                          }`}
                        >
                          <span
                            className={`w-4 h-4 rounded flex items-center justify-center shrink-0 border ${
                              isSelected
                                ? 'bg-[var(--primary)] border-[var(--primary)] text-white'
                                : 'border-[var(--border)] bg-[var(--bg-surface)]'
                            }`}
                          >
                            {isSelected && <Check className="w-3 h-3" />}
                          </span>
                          <MemberAvatar member={m} size="xs" onLeave={onLeave} />
                          <div className="min-w-0 flex-1">
                            <div className="font-semibold truncate">
                              {m.displayName}
                              {onLeave ? ' (On Leave)' : ''}
                            </div>
                            <div className="text-[10px] text-[var(--ink-secondary)] truncate">
                              {m.designation || 'Member'}
                            </div>
                          </div>
                        </button>
                      );
                    })
                  )}
                </div>
              </div>

              <div>
                <label className="block text-xs font-semibold mb-1">Checkpoints (one per line)</label>
                <textarea
                  className="aerm-input min-h-[76px] font-mono-aerm text-xs"
                  value={checkpointsRaw}
                  onChange={(e) => setCheckpointsRaw(e.target.value)}
                />
              </div>

              {isAdminOrOwner && (
                <label className="flex items-center justify-between gap-3 rounded-xl bg-[var(--priority-soft)]/60 border border-[var(--priority)]/30 p-3 cursor-pointer">
                  <div>
                    <div className="text-xs font-bold text-[var(--priority)]">Priority Task (Auto-Accept)</div>
                    <div className="text-[11px] text-[var(--ink-secondary)]">
                      Moves directly into Ongoing and triggers priority push notifications.
                    </div>
                  </div>
                  <input
                    type="checkbox"
                    checked={isPriority}
                    onChange={(e) => setIsPriority(e.target.checked)}
                    className="w-5 h-5 accent-[var(--priority)]"
                  />
                </label>
              )}
            </div>

            <div className="flex items-center justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setShowCreate(false)}
                className="aerm-btn-secondary text-xs"
              >
                Cancel
              </button>
              <button type="submit" disabled={submitting} className="aerm-btn-primary text-xs">
                {submitting ? 'Creating...' : 'Publish Task'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Member Profile Modal */}
      <MemberProfileModal member={profileMember} onClose={() => setProfileMember(null)} />
    </div>
  );
};
