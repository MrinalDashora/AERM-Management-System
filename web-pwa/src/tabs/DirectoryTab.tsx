import React, { useMemo, useState } from 'react';
import {
  BookOpen,
  CalendarOff,
  ChevronRight,
  Layers,
  ListChecks,
  Search,
  Users,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import {
  ROLE_LABELS,
  belongsToTeam,
  formatTimestamp,
  getActiveLeaveForMember,
  hasMixedTeamRoles,
  memberTeamPairs,
  memberUidOf,
  roleForTeam,
  todayDateKey,
  type WorkspaceMembership,
} from '../types/aerm';
import { MemberAvatar } from '../components/MemberAvatar';
import { MemberProfileModal } from '../components/MemberProfileModal';
import { TeamDetailModal } from '../components/TeamDetailModal';

type DirectorySubTab = 'teams' | 'people';

interface DirectoryTabProps {
  initialTeamId?: string | null;
  onClearInitialTeam?: () => void;
}

export const DirectoryTab: React.FC<DirectoryTabProps> = ({
  initialTeamId,
  onClearInitialTeam,
}) => {
  const { teams, departments, memberships, tasks, meetings, leaveRequests } = useAerm();

  const [subTab, setSubTab] = useState<DirectorySubTab>('teams');
  const [searchQuery, setSearchQuery] = useState('');
  const [teamFilter, setTeamFilter] = useState<string>('all');
  const [statusFilter, setStatusFilter] = useState<'all' | 'active' | 'on_leave'>('all');
  const [selectedMember, setSelectedMember] = useState<WorkspaceMembership | null>(null);
  const [selectedTeamId, setSelectedTeamId] = useState<string | null>(initialTeamId || null);

  React.useEffect(() => {
    if (initialTeamId) {
      setSelectedTeamId(initialTeamId);
      onClearInitialTeam?.();
    }
  }, [initialTeamId, onClearInitialTeam]);

  const today = todayDateKey();

  const activeMembersCount = useMemo(
    () => memberships.filter((m) => (m.accountStatus || 'active') === 'active').length,
    [memberships]
  );

  const onLeaveTodayMembers = useMemo(
    () =>
      memberships.filter((m) =>
        Boolean(getActiveLeaveForMember(memberUidOf(m), leaveRequests, today))
      ),
    [memberships, leaveRequests, today]
  );

  const filteredMembers = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return memberships.filter((m) => {
      const uid = memberUidOf(m);
      const status = m.accountStatus || 'active';
      const activeLeave = getActiveLeaveForMember(uid, leaveRequests, today);

      if (statusFilter === 'active' && status !== 'active') return false;
      if (statusFilter === 'on_leave' && !activeLeave) return false;
      if (teamFilter !== 'all' && !belongsToTeam(m, teamFilter)) return false;

      if (!q) return true;
      const pairs = memberTeamPairs(m, teams);
      const hay = [
        m.displayName,
        m.email,
        m.memberIdDisplay,
        m.designation,
        m.teamName,
        ROLE_LABELS[m.role],
        ...pairs.map((p) => `${p.teamName} ${ROLE_LABELS[p.role]}`),
      ]
        .join(' ')
        .toLowerCase();
      return hay.includes(q);
    });
  }, [memberships, searchQuery, teamFilter, statusFilter, leaveRequests, today, teams]);

  const deptByTeamId = useMemo(() => {
    const map = new Map<string, (typeof departments)[number]>();
    departments.forEach((d) => map.set(d.teamId || d.id, d));
    return map;
  }, [departments]);

  return (
    <div className="space-y-4">
      {/* Header & KPI Strip */}
      <div>
        <h2 className="text-lg font-bold">Organization Directory &amp; Departments</h2>
        <p className="text-xs text-[var(--ink-secondary)]">
          Tap any department to inspect team members &amp; guidelines, or tap any person for their complete profile &amp; live work.
        </p>
      </div>

      <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
        <div className="aerm-card p-3.5">
          <div className="text-xl font-bold font-mono-aerm">{memberships.length}</div>
          <div className="text-[11px] text-[var(--ink-secondary)] font-medium">Total People</div>
        </div>
        <div className="aerm-card p-3.5">
          <div className="text-xl font-bold font-mono-aerm text-[var(--success)]">{activeMembersCount}</div>
          <div className="text-[11px] text-[var(--ink-secondary)] font-medium">Active Accounts</div>
        </div>
        <div className="aerm-card p-3.5">
          <div className="text-xl font-bold font-mono-aerm text-[var(--warning)]">
            {onLeaveTodayMembers.length}
          </div>
          <div className="text-[11px] text-[var(--ink-secondary)] font-medium">On Leave Today</div>
        </div>
        <div className="aerm-card p-3.5">
          <div className="text-xl font-bold font-mono-aerm text-[var(--primary)]">{teams.length}</div>
          <div className="text-[11px] text-[var(--ink-secondary)] font-medium">Departments</div>
        </div>
      </div>

      {/* Sub-Tab Switcher */}
      <div className="aerm-card p-1.5 grid grid-cols-2 gap-1">
        <button
          type="button"
          onClick={() => setSubTab('teams')}
          className={`flex items-center justify-center gap-2 py-2.5 px-3 rounded-xl text-xs font-semibold transition ${
            subTab === 'teams'
              ? 'bg-[var(--primary)] text-white shadow-sm'
              : 'text-[var(--ink-secondary)] hover:text-[var(--ink)]'
          }`}
        >
          <Layers className="w-4 h-4" />
          Teams &amp; Departments ({teams.length})
        </button>
        <button
          type="button"
          onClick={() => setSubTab('people')}
          className={`flex items-center justify-center gap-2 py-2.5 px-3 rounded-xl text-xs font-semibold transition ${
            subTab === 'people'
              ? 'bg-[var(--primary)] text-white shadow-sm'
              : 'text-[var(--ink-secondary)] hover:text-[var(--ink)]'
          }`}
        >
          <Users className="w-4 h-4" />
          People Directory ({memberships.length})
        </button>
      </div>

      {/* SUB-TAB 1: Teams & Departments */}
      {subTab === 'teams' && (
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          {teams.length === 0 ? (
            <div className="aerm-card p-8 text-center text-sm text-[var(--ink-secondary)] sm:col-span-2">
              No departments configured yet.
            </div>
          ) : (
            teams.map((team) => {
              const teamMembers = memberships.filter((m) => belongsToTeam(m, team.id));
              const heads = teamMembers.filter((m) => roleForTeam(m, team.id) === 'team_head');
              const leaders = teamMembers.filter((m) => roleForTeam(m, team.id) === 'leader');
              const activeTaskCount = tasks.filter(
                (t) => t.teamId === team.id && t.status !== 'completed'
              ).length;
              const teamMeetCount = meetings.filter(
                (m) =>
                  m.status !== 'completed' &&
                  (m.targetTeamId === team.id || (m.targetTeamIds || []).includes(team.id))
              ).length;
              const onLeaveCount = teamMembers.filter((m) =>
                Boolean(getActiveLeaveForMember(memberUidOf(m), leaveRequests, today))
              ).length;
              const dept = deptByTeamId.get(team.id);

              return (
                <button
                  key={team.id}
                  type="button"
                  onClick={() => setSelectedTeamId(team.id)}
                  className="aerm-card p-4 sm:p-5 text-left hover:border-[var(--primary)] transition space-y-3 flex flex-col justify-between"
                >
                  <div className="space-y-2">
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <h3 className="text-base font-bold truncate">{team.name}</h3>
                        <p className="text-xs text-[var(--ink-secondary)]">
                          {teamMembers.length} member{teamMembers.length === 1 ? '' : 's'}
                          {onLeaveCount > 0 ? ` • ${onLeaveCount} on leave` : ''}
                        </p>
                      </div>
                      <ChevronRight className="w-5 h-5 text-[var(--ink-secondary)] shrink-0 mt-0.5" />
                    </div>

                    {dept?.description && (
                      <p className="text-xs text-[var(--ink-secondary)] line-clamp-2 leading-relaxed">
                        {dept.description}
                      </p>
                    )}

                    {/* Team Head / Leader Preview */}
                    {(heads.length > 0 || leaders.length > 0) && (
                      <div className="flex flex-wrap gap-1.5 pt-0.5">
                        {heads.map((h) => (
                          <span
                            key={`h_${memberUidOf(h)}`}
                            className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--priority-soft)] text-[var(--priority)]"
                          >
                            Head: {h.displayName}
                          </span>
                        ))}
                        {leaders.slice(0, 2).map((l) => (
                          <span
                            key={`l_${memberUidOf(l)}`}
                            className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--warning-soft)] text-[var(--warning)]"
                          >
                            Lead: {l.displayName}
                          </span>
                        ))}
                      </div>
                    )}
                  </div>

                  {/* Avatar Stack & Stats */}
                  <div className="flex items-center justify-between gap-2 pt-2 border-t border-[var(--border)]">
                    <div className="flex items-center -space-x-2">
                      {teamMembers.slice(0, 5).map((m) => (
                        <MemberAvatar
                          key={memberUidOf(m)}
                          member={m}
                          size="xs"
                          className="ring-2 ring-[var(--bg-surface)] rounded-full"
                        />
                      ))}
                      {teamMembers.length > 5 && (
                        <span className="w-7 h-7 rounded-full bg-[var(--bg-subtle)] border border-[var(--border)] text-[10px] font-bold flex items-center justify-center">
                          +{teamMembers.length - 5}
                        </span>
                      )}
                    </div>
                    <div className="flex items-center gap-2.5 text-[11px] text-[var(--ink-secondary)]">
                      <span className="inline-flex items-center gap-1">
                        <ListChecks className="w-3.5 h-3.5 text-[var(--primary)]" />
                        {activeTaskCount}
                      </span>
                      {dept?.guidelines && (
                        <span className="inline-flex items-center gap-1 text-[var(--primary)] font-semibold">
                          <BookOpen className="w-3.5 h-3.5" />
                          SOP
                        </span>
                      )}
                      {teamMeetCount > 0 && <span>{teamMeetCount} meets</span>}
                    </div>
                  </div>
                </button>
              );
            })
          )}
        </div>
      )}

      {/* SUB-TAB 2: People Directory */}
      {subTab === 'people' && (
        <div className="space-y-3">
          {/* Search & Filters */}
          <div className="flex flex-col sm:flex-row gap-2">
            <div className="relative flex-1">
              <Search className="w-4 h-4 text-[var(--ink-secondary)] absolute left-3.5 top-1/2 -translate-y-1/2" />
              <input
                className="aerm-input !pl-10"
                placeholder="Search by name, ID, email, designation, role, or team..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
              />
            </div>
            <select
              value={teamFilter}
              onChange={(e) => setTeamFilter(e.target.value)}
              aria-label="Filter people by team"
              className="aerm-input sm:!w-auto text-xs"
            >
              <option value="all">All Departments</option>
              {teams.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
          </div>

          <div className="flex flex-wrap items-center gap-1.5">
            {(
              [
                { id: 'all', label: `All (${memberships.length})` },
                { id: 'active', label: `Active (${activeMembersCount})` },
                { id: 'on_leave', label: `On Leave Today (${onLeaveTodayMembers.length})` },
              ] as const
            ).map((opt) => (
              <button
                key={opt.id}
                type="button"
                onClick={() => setStatusFilter(opt.id)}
                className={`px-3 py-1.5 rounded-xl text-xs font-semibold border transition ${
                  statusFilter === opt.id
                    ? 'bg-[var(--primary)] text-white border-[var(--primary)]'
                    : 'bg-[var(--bg-surface)] text-[var(--ink-secondary)] border-[var(--border)] hover:border-[var(--primary)]'
                }`}
              >
                {opt.label}
              </button>
            ))}
          </div>

          {filteredMembers.length === 0 ? (
            <div className="aerm-card p-8 text-center text-sm text-[var(--ink-secondary)]">
              No members match your search or filters.
            </div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              {filteredMembers.map((m) => {
                const uid = memberUidOf(m);
                const activeLeave = getActiveLeaveForMember(uid, leaveRequests, today);
                const teamRolePairs = memberTeamPairs(m, teams);
                const mixed = hasMixedTeamRoles(m);
                const activeTaskCount = tasks.filter(
                  (t) => t.status !== 'completed' && t.assigneeUids.includes(uid)
                ).length;
                const designations = (m.designation || '')
                  .split(/[,/|]+/)
                  .map((s) => s.trim())
                  .filter(Boolean);

                return (
                  <button
                    key={uid}
                    type="button"
                    onClick={() => setSelectedMember(m)}
                    className="aerm-card p-4 text-left hover:border-[var(--primary)] transition space-y-2.5"
                  >
                    <div className="flex items-start gap-3">
                      <MemberAvatar member={m} size="md" onLeave={Boolean(activeLeave)} />
                      <div className="min-w-0 flex-1 space-y-1">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="text-sm font-bold truncate">{m.displayName}</span>
                          <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                            {ROLE_LABELS[m.role]}
                          </span>
                          {activeLeave && (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--warning-soft)] text-[var(--warning)]">
                              <CalendarOff className="w-3 h-3" />
                              ON LEAVE
                            </span>
                          )}
                        </div>

                        <div className="text-xs text-[var(--ink-secondary)] truncate">
                          <span className="font-mono-aerm text-[11px]">{m.memberIdDisplay}</span> • {m.email}
                        </div>

                        {/* Multiple designations chips */}
                        {designations.length > 0 && (
                          <div className="flex flex-wrap gap-1 pt-0.5">
                            {designations.map((des, idx) => (
                              <span
                                key={`${uid}_des_${idx}`}
                                className="px-2 py-0.5 rounded-md text-[10px] font-semibold bg-[var(--bg-subtle)] text-[var(--ink)]"
                              >
                                {des}
                              </span>
                            ))}
                          </div>
                        )}
                      </div>
                      <ChevronRight className="w-4 h-4 text-[var(--ink-secondary)] shrink-0 mt-1" />
                    </div>

                    {/* Team-scoped role chips */}
                    <div className="flex flex-wrap items-center gap-1.5">
                      {teamRolePairs.length === 0 ? (
                        <span className="text-[11px] text-[var(--ink-secondary)]">{m.teamName}</span>
                      ) : (
                        teamRolePairs.map((pair) => (
                          <span
                            key={`${uid}_${pair.teamId}`}
                            className={`px-2 py-0.5 rounded-lg text-[10px] font-semibold ${
                              mixed && pair.role === 'team_head'
                                ? 'bg-[var(--priority-soft)] text-[var(--priority)]'
                                : mixed && pair.role === 'leader'
                                ? 'bg-[var(--warning-soft)] text-[var(--warning)]'
                                : 'bg-[var(--bg-subtle)] text-[var(--ink-secondary)]'
                            }`}
                          >
                            {pair.teamName}
                            {mixed || pair.role !== m.role ? ` (${ROLE_LABELS[pair.role]})` : ''}
                          </span>
                        ))
                      )}
                    </div>

                    <div className="flex items-center justify-between text-[11px] text-[var(--ink-secondary)] pt-1 border-t border-[var(--border)]">
                      <span>
                        {activeTaskCount} active task{activeTaskCount === 1 ? '' : 's'}
                      </span>
                      <span>
                        {activeLeave
                          ? `Leave until ${activeLeave.endDateKey}`
                          : m.lastSeenAt
                          ? `Active ${formatTimestamp(m.lastSeenAt)}`
                          : 'Tap for details'}
                      </span>
                    </div>
                  </button>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* Member Detail Modal */}
      <MemberProfileModal
        member={selectedMember}
        onClose={() => setSelectedMember(null)}
        onOpenTeam={(tid) => setSelectedTeamId(tid)}
      />

      {/* Team Detail Modal */}
      <TeamDetailModal
        teamId={selectedTeamId}
        onClose={() => setSelectedTeamId(null)}
        onSelectMember={(m) => {
          setSelectedTeamId(null);
          setSelectedMember(m);
        }}
      />
    </div>
  );
};
