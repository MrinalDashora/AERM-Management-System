import React, { useMemo, useState } from 'react';
import {
  CheckCircle2,
  Circle,
  Clock,
  Flame,
  Plus,
  Trash2,
  UserCheck,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import { acceptTask, createTask, deleteTask, toggleTaskCheckpoint } from '../lib/repository';
import { belongsToTeam, formatEpoch, type TaskStatus } from '../types/aerm';

export const TasksTab: React.FC = () => {
  const {
    user,
    myMembership,
    isAdminOrOwner,
    isCore,
    teams,
    memberships,
    tasks,
    systemConfig,
    showToast,
  } = useAerm();

  const [statusFilter, setStatusFilter] = useState<'all' | TaskStatus>('all');
  const [teamFilter, setTeamFilter] = useState<string>('all');
  const [showCreate, setShowCreate] = useState(false);

  // Create form state
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [teamId, setTeamId] = useState(teams[0]?.id || myMembership?.teamId || '');
  const [selectedAssignees, setSelectedAssignees] = useState<string[]>([]);
  const [deadlineLocal, setDeadlineLocal] = useState(() => {
    const dt = new Date(Date.now() + 48 * 60 * 60 * 1000);
    return dt.toISOString().slice(0, 16);
  });
  const [requiredHours, setRequiredHours] = useState('4');
  const [checkpointsRaw, setCheckpointsRaw] = useState('Research & Plan\nExecution\nFinal Review');
  const [isPriority, setIsPriority] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [busyTaskId, setBusyTaskId] = useState<string | null>(null);

  const canCreateTask =
    isAdminOrOwner ||
    isCore ||
    myMembership?.role === 'team_head' ||
    myMembership?.role === 'leader';

  const filteredTasks = useMemo(() => {
    return tasks.filter((t) => {
      if (statusFilter !== 'all' && t.status !== statusFilter) return false;
      if (teamFilter !== 'all' && t.teamId !== teamFilter) return false;
      return true;
    });
  }, [tasks, statusFilter, teamFilter]);

  const effectiveTeamId = teamId || teams[0]?.id || myMembership?.teamId || 'executive';
  const teamMembersForCreate = useMemo(
    () =>
      memberships.filter(
        (m) => (m.accountStatus || 'active') !== 'suspended' && belongsToTeam(m, effectiveTeamId)
      ),
    [memberships, effectiveTeamId]
  );

  const toggleAssignee = (uid: string) => {
    setSelectedAssignees((prev) =>
      prev.includes(uid) ? prev.filter((id) => id !== uid) : [...prev, uid]
    );
  };

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    const chosenTeam = teams.find((t) => t.id === effectiveTeamId);
    const chosenTeamName = chosenTeam?.name || myMembership?.teamName || 'Organization';
    const assigneeObjs = memberships.filter((m) => selectedAssignees.includes(m.uid));
    const deadlineMs = deadlineLocal ? new Date(deadlineLocal).getTime() : Date.now() + 86400000;

    setSubmitting(true);
    try {
      await createTask({
        title,
        description,
        teamId: effectiveTeamId,
        teamName: chosenTeamName,
        assigneeUids: assigneeObjs.map((m) => m.uid),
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

  const handleToggleCheckpoint = async (taskId: string, idx: number) => {
    const t = tasks.find((x) => x.id === taskId);
    if (!t) return;
    setBusyTaskId(taskId);
    try {
      await toggleTaskCheckpoint(t, idx);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not update checkpoint.', true);
    } finally {
      setBusyTaskId(null);
    }
  };

  const handleDelete = async (taskId: string) => {
    if (!window.confirm('Delete this task permanently?')) return;
    setBusyTaskId(taskId);
    try {
      await deleteTask(taskId);
      showToast('Task deleted.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not delete task.', true);
    } finally {
      setBusyTaskId(null);
    }
  };

  return (
    <div className="space-y-4">
      {/* Header & Filters */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold">Tasks &amp; Checkpoints</h2>
          <p className="text-xs text-[var(--ink-secondary)]">
            {filteredTasks.length} task{filteredTasks.length === 1 ? '' : 's'} shown
          </p>
        </div>
        {canCreateTask && (
          <button onClick={() => setShowCreate(true)} className="aerm-btn-primary text-xs">
            <Plus className="w-4 h-4" />
            New Task
          </button>
        )}
      </div>

      {/* Status & Team Filter Row */}
      <div className="flex flex-wrap items-center gap-2">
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
          No tasks match your current filters.
        </div>
      ) : (
        <div className="space-y-3">
          {filteredTasks.map((task) => {
            const flags = task.checkpointDoneFlags || [];
            const titles = task.checkpointTitles || [];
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
                  <div className="min-w-0 space-y-1">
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
                    <h3 className="text-base font-bold leading-snug">{task.title}</h3>
                    {task.description && (
                      <p className="text-xs text-[var(--ink-secondary)] whitespace-pre-wrap leading-relaxed">
                        {task.description}
                      </p>
                    )}
                  </div>
                  {canDelete && (
                    <button
                      onClick={() => void handleDelete(task.id)}
                      disabled={busyTaskId === task.id}
                      aria-label="Delete task"
                      className="p-2 rounded-xl text-[var(--ink-secondary)] hover:text-[var(--danger)] hover:bg-[var(--danger-soft)] transition"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  )}
                </div>

                {/* Meta Row */}
                <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-[var(--ink-secondary)]">
                  <span className="inline-flex items-center gap-1">
                    <Clock className="w-3.5 h-3.5" />
                    Due {formatEpoch(task.deadlineEpochMs)}
                  </span>
                  <span>Assignees: {task.assigneeNames.join(', ') || 'Entire Team'}</span>
                  <span>By {task.createdByName}</span>
                </div>

                {/* Accept Task CTA */}
                {showAccept && (
                  <button
                    onClick={() => void handleAccept(task.id)}
                    disabled={busyTaskId === task.id}
                    className="aerm-btn-primary w-full sm:w-auto text-xs"
                  >
                    <UserCheck className="w-4 h-4" />
                    {busyTaskId === task.id ? 'Accepting...' : 'Accept Task'}
                  </button>
                )}

                {/* Progress Bar + Checkpoints */}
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
                    <div className="space-y-1.5 pt-1">
                      {titles.map((cpTitle, idx) => {
                        const checked = Boolean(flags[idx]);
                        return (
                          <button
                            key={`${task.id}_cp_${idx}`}
                            onClick={() => void handleToggleCheckpoint(task.id, idx)}
                            disabled={busyTaskId === task.id}
                            className="w-full text-left flex items-center gap-2.5 p-2 rounded-xl hover:bg-[var(--bg-subtle)] transition"
                          >
                            {checked ? (
                              <CheckCircle2 className="w-4 h-4 text-[var(--success)] shrink-0" />
                            ) : (
                              <Circle className="w-4 h-4 text-[var(--ink-secondary)] shrink-0" />
                            )}
                            <span
                              className={`text-xs ${
                                checked ? 'line-through text-[var(--ink-secondary)]' : 'text-[var(--ink)]'
                              }`}
                            >
                              {cpTitle}
                            </span>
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

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-semibold mb-1">Team</label>
                  <select
                    className="aerm-input"
                    value={effectiveTeamId}
                    onChange={(e) => {
                      setTeamId(e.target.value);
                      setSelectedAssignees([]);
                    }}
                  >
                    {teams.map((t) => (
                      <option key={t.id} value={t.id}>
                        {t.name}
                      </option>
                    ))}
                  </select>
                </div>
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

              <div>
                <label className="block text-xs font-semibold mb-1.5">
                  Assignees ({selectedAssignees.length} selected)
                </label>
                <div className="max-h-32 overflow-y-auto rounded-xl border border-[var(--border)] bg-[var(--bg-subtle)] p-2 space-y-1">
                  {teamMembersForCreate.length === 0 ? (
                    <p className="text-xs text-[var(--ink-secondary)] p-1">
                      No active members in this team yet.
                    </p>
                  ) : (
                    teamMembersForCreate.map((m) => (
                      <label
                        key={m.uid}
                        className="flex items-center gap-2 p-1.5 rounded-lg hover:bg-[var(--bg-surface)] cursor-pointer text-xs"
                      >
                        <input
                          type="checkbox"
                          checked={selectedAssignees.includes(m.uid)}
                          onChange={() => toggleAssignee(m.uid)}
                          className="accent-[var(--primary)]"
                        />
                        <span className="font-medium">{m.displayName}</span>
                        <span className="text-[var(--ink-secondary)] ml-auto">{m.designation}</span>
                      </label>
                    ))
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
    </div>
  );
};
