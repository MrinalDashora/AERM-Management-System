import React, { useMemo, useState } from 'react';
import {
  Copy,
  Download,
  Edit3,
  KeyRound,
  Layers,
  Plus,
  Search,
  Settings,
  ShieldCheck,
  Trash2,
  Users,
  Wrench,
  X,
} from 'lucide-react';
import { useAerm } from '../context/AermContext';
import {
  createMemberSlot,
  deleteMemberSlot,
  exportWorkspaceBackupJson,
  resolveMemberJoinRequest,
  saveWorkspaceTeams,
  updateMaintenanceMode,
  updateMemberAccountStatus,
  updateMemberRoleAndTeam,
  updateSystemOtaAndPush,
} from '../lib/repository';
import {
  DESIGNATED_OWNER_EMAIL,
  formatTimestamp,
  ROLE_LABELS,
  type AccountStatus,
  type MemberRole,
  type WorkspaceMembership,
} from '../types/aerm';

type AdminSubTab = 'teams' | 'directory' | 'invites' | 'system';

export const AdminTab: React.FC = () => {
  const {
    myMembership,
    isOwner,
    isAdminOrOwner,
    isTech,
    workspaceMeta,
    teams,
    memberships,
    memberSlots,
    memberRequests,
    systemConfig,
    showToast,
  } = useAerm();

  const defaultTab: AdminSubTab = isAdminOrOwner ? 'directory' : 'system';
  const [subTab, setSubTab] = useState<AdminSubTab>(defaultTab);

  // Teams state
  const [newTeamName, setNewTeamName] = useState('');
  const [savingTeams, setSavingTeams] = useState(false);

  // Directory state
  const [searchQuery, setSearchQuery] = useState('');
  const [editingMember, setEditingMember] = useState<WorkspaceMembership | null>(null);
  const [editRole, setEditRole] = useState<MemberRole>('member');
  const [editTeamId, setEditTeamId] = useState('');
  const [editDesignation, setEditDesignation] = useState('');
  const [savingMember, setSavingMember] = useState(false);

  // Invites state
  const [slotId, setSlotId] = useState('');
  const [slotTeamId, setSlotTeamId] = useState(teams[0]?.id || 'executive');
  const [slotRole, setSlotRole] = useState<MemberRole>('member');
  const [slotDesignation, setSlotDesignation] = useState('Member');
  const [slotEmail, setSlotEmail] = useState('');
  const [slotIsTech, setSlotIsTech] = useState(false);
  const [creatingSlot, setCreatingSlot] = useState(false);

  // System Controls state
  const [maintEnabled, setMaintEnabled] = useState(Boolean(systemConfig?.maintenanceMode));
  const [maintMsg, setMaintMsg] = useState(systemConfig?.maintenanceMessage || '');
  const [savingMaint, setSavingMaint] = useState(false);

  const [pushUrl, setPushUrl] = useState(
    systemConfig?.pushApiBaseUrl || (typeof window !== 'undefined' ? window.location.origin : '')
  );
  const [verName, setVerName] = useState(systemConfig?.latestVersionName || '1.8');
  const [verCode, setVerCode] = useState(String(systemConfig?.latestVersionCode || 10));
  const [minVerCode, setMinVerCode] = useState(String(systemConfig?.minSupportedVersionCode || 1));
  const [mandatoryUpd, setMandatoryUpd] = useState(Boolean(systemConfig?.mandatoryUpdate));
  const [apkUrl, setApkUrl] = useState(systemConfig?.apkDownloadUrl || '');
  const [relNotes, setRelNotes] = useState(systemConfig?.releaseNotes || '');
  const [savingOta, setSavingOta] = useState(false);
  const [exporting, setExporting] = useState(false);

  const filteredMembers = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return memberships;
    return memberships.filter(
      (m) =>
        m.displayName.toLowerCase().includes(q) ||
        m.email.toLowerCase().includes(q) ||
        m.teamName.toLowerCase().includes(q) ||
        m.memberIdDisplay.toLowerCase().includes(q)
    );
  }, [memberships, searchQuery]);

  const unclaimedSlots = useMemo(
    () => memberSlots.filter((s) => !s.claimedByUid),
    [memberSlots]
  );

  const pendingJoinReqs = useMemo(
    () => memberRequests.filter((r) => r.status === 'pending'),
    [memberRequests]
  );

  const handleAddTeam = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!workspaceMeta || !newTeamName.trim()) return;
    const slug = newTeamName
      .trim()
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '_')
      .replace(/^_|_$/g, '');
    if (!slug) return;
    if (workspaceMeta.teamIds.includes(slug)) {
      showToast('A team with this ID already exists.', true);
      return;
    }
    setSavingTeams(true);
    try {
      await saveWorkspaceTeams(
        workspaceMeta,
        [...workspaceMeta.teamIds, slug],
        [...workspaceMeta.teamNames, newTeamName.trim()]
      );
      setNewTeamName('');
      showToast(`Team "${newTeamName.trim()}" added.`);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to add team.', true);
    } finally {
      setSavingTeams(false);
    }
  };

  const handleRemoveTeam = async (teamId: string) => {
    if (!workspaceMeta) return;
    if (workspaceMeta.teamIds.length <= 1) {
      showToast('At least one team must remain.', true);
      return;
    }
    if (!window.confirm('Remove this team from the workspace list?')) return;
    const idx = workspaceMeta.teamIds.indexOf(teamId);
    if (idx < 0) return;
    const nextIds = workspaceMeta.teamIds.filter((_, i) => i !== idx);
    const nextNames = workspaceMeta.teamNames.filter((_, i) => i !== idx);
    setSavingTeams(true);
    try {
      await saveWorkspaceTeams(workspaceMeta, nextIds, nextNames);
      showToast('Team removed.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not remove team.', true);
    } finally {
      setSavingTeams(false);
    }
  };

  const handleStatusChange = async (member: WorkspaceMembership, status: AccountStatus) => {
    if (status === 'suspended' && !isOwner) {
      showToast('Only the Organization Owner can suspend an account.', true);
      return;
    }
    try {
      await updateMemberAccountStatus(member.uid, status);
      showToast(`${member.displayName} is now ${status.toUpperCase()}.`);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to update status.', true);
    }
  };

  const handleSaveEditMember = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingMember) return;
    const pickedTeam = teams.find((t) => t.id === editTeamId) || teams[0];
    setSavingMember(true);
    try {
      await updateMemberRoleAndTeam({
        member: editingMember,
        role: editRole,
        teamId: pickedTeam?.id || editingMember.teamId,
        teamName: pickedTeam?.name || editingMember.teamName,
        designation: editDesignation,
      });
      showToast(`Updated ${editingMember.displayName}.`);
      setEditingMember(null);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Could not update member.', true);
    } finally {
      setSavingMember(false);
    }
  };

  const handleCreateSlot = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!slotId.trim()) return;
    const pickedTeam = teams.find((t) => t.id === (slotTeamId || teams[0]?.id));
    setCreatingSlot(true);
    try {
      await createMemberSlot({
        rawMemberId: slotId,
        teamId: pickedTeam?.id || 'executive',
        teamName: pickedTeam?.name || 'Organization',
        role: slotRole,
        designation: slotDesignation,
        assignedEmail: slotEmail,
        isTechMember: slotIsTech,
        workspaceAdminUids: workspaceMeta?.adminUids || [],
      });
      showToast(`Invite slot ${slotId.trim().toUpperCase()} created!`);
      setSlotId('');
      setSlotEmail('');
      setSlotIsTech(false);
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to create invite.', true);
    } finally {
      setCreatingSlot(false);
    }
  };

  const handleSaveMaintenance = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingMaint(true);
    try {
      await updateMaintenanceMode(maintEnabled, maintMsg);
      showToast(maintEnabled ? 'Maintenance Mode ENABLED.' : 'Maintenance Mode disabled.');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to update maintenance.', true);
    } finally {
      setSavingMaint(false);
    }
  };

  const handleSaveOtaAndPush = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingOta(true);
    try {
      await updateSystemOtaAndPush({
        pushApiBaseUrl: pushUrl,
        latestVersionName: verName,
        latestVersionCode: Number(verCode) || 10,
        minSupportedVersionCode: Number(minVerCode) || 1,
        mandatoryUpdate: mandatoryUpd,
        apkDownloadUrl: apkUrl,
        releaseNotes: relNotes,
      });
      showToast('Push API URL & OTA settings saved!');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Failed to save system config.', true);
    } finally {
      setSavingOta(false);
    }
  };

  const handleExportBackup = async () => {
    setExporting(true);
    try {
      const json = await exportWorkspaceBackupJson();
      const blob = new Blob([json], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `aerm-backup-${new Date().toISOString().slice(0, 10)}.json`;
      a.click();
      URL.revokeObjectURL(url);
      showToast('AERM JSON backup downloaded!');
    } catch (err: unknown) {
      showToast(err instanceof Error ? err.message : 'Backup export failed.', true);
    } finally {
      setExporting(false);
    }
  };

  const tabs: Array<{ id: AdminSubTab; label: string; icon: React.ComponentType<{ className?: string }>; visible: boolean }> = [
    { id: 'teams', label: `Teams (${teams.length})`, icon: Layers, visible: isAdminOrOwner },
    { id: 'directory', label: 'Directory', icon: Users, visible: isAdminOrOwner },
    { id: 'invites', label: `Invites (${unclaimedSlots.length})`, icon: KeyRound, visible: isAdminOrOwner },
    { id: 'system', label: 'System', icon: Settings, visible: isAdminOrOwner || isTech },
  ];

  return (
    <div className="space-y-4">
      <div className="aerm-card p-4 sm:p-5 bg-gradient-to-r from-[var(--primary-soft)]/70 to-[var(--bg-surface)]">
        <div className="flex items-center gap-2 text-xs font-bold text-[var(--primary)]">
          <ShieldCheck className="w-4 h-4" />
          <span>Admin Console • AERM</span>
        </div>
        <p className="text-xs text-[var(--ink-secondary)] mt-1">
          {isOwner
            ? 'Owner privileges: Active / Inactive / Suspend accounts, Teams, Invites, Maintenance, OTA & Instant Push.'
            : isAdminOrOwner
            ? 'Admin privileges: Teams, Member Active/Inactive controls, Invites, OTA & Instant Push.'
            : 'Tech Personnel privileges: Maintenance Mode & workspace diagnostics.'}
        </p>
      </div>

      {/* Sub-Tabs */}
      <div className="aerm-card p-1.5 flex flex-wrap gap-1">
        {tabs
          .filter((t) => t.visible)
          .map((t) => {
            const Icon = t.icon;
            const active = subTab === t.id;
            return (
              <button
                key={t.id}
                onClick={() => setSubTab(t.id)}
                className={`flex-1 min-w-[90px] flex items-center justify-center gap-1.5 py-2 px-2.5 rounded-xl text-xs font-semibold transition ${
                  active
                    ? 'bg-[var(--primary)] text-white shadow-sm'
                    : 'text-[var(--ink-secondary)] hover:text-[var(--ink)]'
                }`}
              >
                <Icon className="w-3.5 h-3.5 shrink-0" />
                <span className="truncate">{t.label}</span>
              </button>
            );
          })}
      </div>

      {/* 1. TEAMS */}
      {subTab === 'teams' && isAdminOrOwner && (
        <div className="space-y-4">
          <form onSubmit={handleAddTeam} className="aerm-card p-4 flex flex-col sm:flex-row gap-2.5">
            <input
              className="aerm-input flex-1"
              placeholder="New Team Name (e.g. Design Studio)"
              value={newTeamName}
              onChange={(e) => setNewTeamName(e.target.value)}
              required
            />
            <button type="submit" disabled={savingTeams} className="aerm-btn-primary text-xs shrink-0">
              <Plus className="w-4 h-4" />
              Add Team
            </button>
          </form>

          <div className="aerm-card divide-y divide-[var(--border)]">
            {teams.map((t) => {
              const count = memberships.filter((m) => m.teamId === t.id || m.teamIds?.includes(t.id)).length;
              return (
                <div key={t.id} className="p-4 flex items-center justify-between gap-3">
                  <div>
                    <div className="text-sm font-bold">{t.name}</div>
                    <div className="text-xs text-[var(--ink-secondary)] font-mono-aerm">
                      {t.id} • {count} member{count === 1 ? '' : 's'}
                    </div>
                  </div>
                  <button
                    onClick={() => void handleRemoveTeam(t.id)}
                    disabled={savingTeams}
                    aria-label={`Remove ${t.name}`}
                    className="p-2 rounded-xl text-[var(--ink-secondary)] hover:text-[var(--danger)] hover:bg-[var(--danger-soft)] transition"
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* 2. MEMBER DIRECTORY (Last Seen + Active / Inactive / Suspend) */}
      {subTab === 'directory' && isAdminOrOwner && (
        <div className="space-y-3">
          <div className="relative">
            <Search className="w-4 h-4 text-[var(--ink-secondary)] absolute left-3.5 top-1/2 -translate-y-1/2" />
            <input
              className="aerm-input !pl-10"
              placeholder="Search by name, email, team, or Member ID..."
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
          </div>

          <div className="space-y-3">
            {filteredMembers.map((m) => {
              const status: AccountStatus = m.accountStatus || 'active';
              const isTargetOwner =
                m.role === 'owner' || m.email.toLowerCase() === DESIGNATED_OWNER_EMAIL;
              const statusOptions: AccountStatus[] = isOwner
                ? ['active', 'inactive', 'suspended']
                : ['active', 'inactive'];

              return (
                <article key={m.uid} className="aerm-card p-4 space-y-3">
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0 space-y-0.5">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <span className="text-sm font-bold">{m.displayName}</span>
                        <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                          {ROLE_LABELS[m.role]}
                        </span>
                        <span className="font-mono-aerm text-[10px] px-2 py-0.5 rounded-full bg-[var(--bg-subtle)] text-[var(--ink-secondary)]">
                          {m.memberIdDisplay}
                        </span>
                      </div>
                      <div className="text-xs text-[var(--ink-secondary)] truncate">{m.email}</div>
                      <div className="text-xs text-[var(--ink-secondary)]">
                        {m.teamName} • {m.designation}
                      </div>
                      <div className="text-[11px] text-[var(--ink-secondary)]">
                        Last seen:{' '}
                        <span className="font-semibold text-[var(--ink)]">
                          {m.lastSeenAt ? formatTimestamp(m.lastSeenAt) : 'Not recorded yet'}
                        </span>
                      </div>
                    </div>

                    {!isTargetOwner && (
                      <button
                        onClick={() => {
                          setEditingMember(m);
                          setEditRole(m.role);
                          setEditTeamId(m.teamId);
                          setEditDesignation(m.designation);
                        }}
                        aria-label={`Edit ${m.displayName}`}
                        className="p-2 rounded-xl bg-[var(--bg-subtle)] text-[var(--ink)] hover:border-[var(--primary)] border border-[var(--border)]"
                      >
                        <Edit3 className="w-4 h-4" />
                      </button>
                    )}
                  </div>

                  {/* Account Status Segmented Controls */}
                  {!isTargetOwner && (
                    <div className="grid grid-cols-3 gap-1.5 pt-1">
                      {statusOptions.map((opt) => {
                        const selected = status === opt;
                        const activeStyle =
                          opt === 'active'
                            ? 'bg-[var(--success)] text-white border-[var(--success)]'
                            : opt === 'inactive'
                            ? 'bg-[var(--warning)] text-white border-[var(--warning)]'
                            : 'bg-[var(--danger)] text-white border-[var(--danger)]';
                        return (
                          <button
                            key={opt}
                            onClick={() => void handleStatusChange(m, opt)}
                            className={`py-2 px-2 rounded-xl text-[11px] font-bold capitalize border transition ${
                              selected
                                ? activeStyle
                                : 'bg-[var(--bg-subtle)] text-[var(--ink-secondary)] border-[var(--border)] hover:border-[var(--primary)]'
                            }`}
                          >
                            {opt}
                          </button>
                        );
                      })}
                    </div>
                  )}
                </article>
              );
            })}
          </div>
        </div>
      )}

      {/* 3. INVITES & MEMBER REQUESTS (Clean, non-overlapping responsive layout) */}
      {subTab === 'invites' && isAdminOrOwner && (
        <div className="space-y-4">
          <form onSubmit={handleCreateSlot} className="aerm-card p-5 space-y-3">
            <h3 className="text-sm font-bold">Issue New Member Invite ID</h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-semibold mb-1">Member ID</label>
                <input
                  className="aerm-input font-mono-aerm"
                  placeholder="Enter Member ID (e.g. AERM-12)"
                  value={slotId}
                  onChange={(e) => setSlotId(e.target.value)}
                  autoCapitalize="off"
                  autoCorrect="off"
                  autoComplete="off"
                  spellCheck={false}
                  required
                />
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">Team</label>
                <select
                  className="aerm-input"
                  value={slotTeamId || teams[0]?.id || ''}
                  onChange={(e) => setSlotTeamId(e.target.value)}
                >
                  {teams.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name}
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">Role</label>
                <select
                  className="aerm-input"
                  value={slotRole}
                  onChange={(e) => setSlotRole(e.target.value as MemberRole)}
                >
                  <option value="member">Member</option>
                  <option value="leader">Team Leader</option>
                  <option value="team_head">Team Head</option>
                  <option value="core">Core</option>
                  {isOwner && <option value="admin">Admin</option>}
                </select>
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">Designation</label>
                <input
                  className="aerm-input"
                  placeholder="Engineer / Coordinator"
                  value={slotDesignation}
                  onChange={(e) => setSlotDesignation(e.target.value)}
                />
              </div>
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Lock to Google Email (Optional)</label>
              <input
                type="email"
                className="aerm-input"
                placeholder="member@gmail.com"
                value={slotEmail}
                onChange={(e) => setSlotEmail(e.target.value)}
              />
            </div>
            <label className="flex items-center gap-2 text-xs cursor-pointer">
              <input
                type="checkbox"
                checked={slotIsTech}
                onChange={(e) => setSlotIsTech(e.target.checked)}
                className="accent-[var(--primary)]"
              />
              <span>Grant Tech Personnel privileges (Maintenance access)</span>
            </label>
            <button type="submit" disabled={creatingSlot} className="aerm-btn-primary text-xs w-full sm:w-auto">
              <Plus className="w-4 h-4" />
              {creatingSlot ? 'Creating...' : 'Create Invite Slot'}
            </button>
          </form>

          {/* Pending Member Join Requests */}
          {pendingJoinReqs.length > 0 && (
            <div className="aerm-card p-5 space-y-3">
              <h3 className="text-sm font-bold">Pending Join Requests ({pendingJoinReqs.length})</h3>
              <div className="space-y-2.5">
                {pendingJoinReqs.map((req) => (
                  <div key={req.id} className="rounded-xl bg-[var(--bg-subtle)] p-3.5 space-y-2">
                    <div className="text-sm font-bold">
                      {req.memberIdDisplay} • {req.teamName}
                    </div>
                    <div className="text-xs text-[var(--ink-secondary)]">
                      {req.assignedEmail} ({req.requestedRole}) — Requested by {req.requestedByName}
                    </div>
                    <div className="flex flex-wrap gap-2">
                      <button
                        onClick={async () => {
                          try {
                            await resolveMemberJoinRequest({
                              request: req,
                              approve: true,
                              reviewerName: myMembership?.displayName || 'Admin',
                              workspaceAdminUids: workspaceMeta?.adminUids || [],
                              sysConfig: systemConfig,
                            });
                            showToast('Invite approved & slot created!');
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
                            await resolveMemberJoinRequest({
                              request: req,
                              approve: false,
                              reviewerName: myMembership?.displayName || 'Admin',
                              workspaceAdminUids: workspaceMeta?.adminUids || [],
                              sysConfig: systemConfig,
                            });
                            showToast('Request declined.');
                          } catch (err: unknown) {
                            showToast(err instanceof Error ? err.message : 'Failed.', true);
                          }
                        }}
                        className="aerm-btn-secondary !min-h-[36px] text-xs"
                      >
                        Decline
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Active Unclaimed Invite Slots */}
          <div className="aerm-card p-5 space-y-3">
            <h3 className="text-sm font-bold">Unclaimed Invite Slots ({unclaimedSlots.length})</h3>
            {unclaimedSlots.length === 0 ? (
              <p className="text-xs text-[var(--ink-secondary)]">No unclaimed invite slots.</p>
            ) : (
              <div className="space-y-2.5">
                {unclaimedSlots.map((slot) => (
                  <div
                    key={slot.id}
                    className="rounded-xl bg-[var(--bg-subtle)] p-3.5 flex flex-col sm:flex-row sm:items-center justify-between gap-2.5"
                  >
                    <div className="min-w-0 space-y-0.5">
                      <div className="flex items-center gap-2">
                        <span className="font-mono-aerm text-sm font-bold">{slot.memberIdDisplay}</span>
                        <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--primary-soft)] text-[var(--primary)]">
                          {ROLE_LABELS[slot.role]}
                        </span>
                      </div>
                      <div className="text-xs text-[var(--ink-secondary)] truncate">
                        {slot.teamName} • {slot.designation}
                        {slot.assignedEmail ? ` • ${slot.assignedEmail}` : ''}
                      </div>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      <button
                        onClick={() => {
                          void navigator.clipboard?.writeText(slot.memberIdDisplay);
                          showToast(`Copied ${slot.memberIdDisplay}`);
                        }}
                        className="aerm-btn-secondary !min-h-[36px] !px-3 text-xs"
                      >
                        <Copy className="w-3.5 h-3.5" />
                        Copy
                      </button>
                      <button
                        onClick={async () => {
                          if (!window.confirm(`Delete slot ${slot.memberIdDisplay}?`)) return;
                          try {
                            await deleteMemberSlot(slot.id);
                            showToast('Invite slot deleted.');
                          } catch (err: unknown) {
                            showToast(err instanceof Error ? err.message : 'Delete failed.', true);
                          }
                        }}
                        aria-label="Delete invite slot"
                        className="p-2 rounded-xl text-[var(--danger)] hover:bg-[var(--danger-soft)]"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* 4. SYSTEM CONTROLS (Maintenance = Tech+Owner; Push URL & OTA = Admin+Owner) */}
      {subTab === 'system' && (
        <div className="space-y-4">
          {isTech && (
            <form onSubmit={handleSaveMaintenance} className="aerm-card p-5 space-y-3">
              <div className="flex items-center gap-2">
                <Wrench className="w-4 h-4 text-[var(--primary)]" />
                <h3 className="text-sm font-bold">Maintenance Mode (Owner &amp; Tech Only)</h3>
              </div>
              <label className="flex items-center justify-between gap-3 rounded-xl bg-[var(--bg-subtle)] p-3 cursor-pointer">
                <div>
                  <div className="text-xs font-bold">Pause Workspace Access</div>
                  <div className="text-[11px] text-[var(--ink-secondary)]">
                    Blocks regular members while Owner &amp; Tech Personnel retain full access.
                  </div>
                </div>
                <input
                  type="checkbox"
                  checked={maintEnabled}
                  onChange={(e) => setMaintEnabled(e.target.checked)}
                  className="w-5 h-5 accent-[var(--primary)]"
                />
              </label>
              <input
                className="aerm-input text-xs"
                placeholder="Maintenance notice displayed to members..."
                value={maintMsg}
                onChange={(e) => setMaintMsg(e.target.value)}
              />
              <button type="submit" disabled={savingMaint} className="aerm-btn-primary text-xs">
                {savingMaint ? 'Saving...' : 'Update Maintenance Mode'}
              </button>
            </form>
          )}

          {isAdminOrOwner && (
            <form onSubmit={handleSaveOtaAndPush} className="aerm-card p-5 space-y-3">
              <h3 className="text-sm font-bold">Instant Push API &amp; Android OTA Controls (Owner &amp; Admin Only)</h3>
              <div>
                <label className="block text-xs font-semibold mb-1">
                  Instant Push &amp; Web App URL (Vercel HTTPS URL)
                </label>
                <input
                  className="aerm-input font-mono-aerm text-xs"
                  placeholder="https://your-aerm-app.vercel.app"
                  value={pushUrl}
                  onChange={(e) => setPushUrl(e.target.value)}
                />
                <p className="text-[11px] text-[var(--ink-secondary)] mt-1">
                  Used by AERM Android to send instant WhatsApp-style FCM push notifications via{' '}
                  <span className="font-mono-aerm">/api/send-push</span>.
                </p>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <div>
                  <label className="block text-xs font-semibold mb-1">Latest Version</label>
                  <input className="aerm-input" value={verName} onChange={(e) => setVerName(e.target.value)} />
                </div>
                <div>
                  <label className="block text-xs font-semibold mb-1">Version Code</label>
                  <input
                    type="number"
                    className="aerm-input"
                    value={verCode}
                    onChange={(e) => setVerCode(e.target.value)}
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold mb-1">Min Supported Code</label>
                  <input
                    type="number"
                    className="aerm-input"
                    value={minVerCode}
                    onChange={(e) => setMinVerCode(e.target.value)}
                  />
                </div>
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">APK / Drive Download URL</label>
                <input
                  className="aerm-input text-xs"
                  placeholder="https://github.com/.../AERM-AMS-v1.8.apk"
                  value={apkUrl}
                  onChange={(e) => setApkUrl(e.target.value)}
                />
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">Release Notes</label>
                <textarea
                  className="aerm-input min-h-[70px] text-xs"
                  value={relNotes}
                  onChange={(e) => setRelNotes(e.target.value)}
                />
              </div>
              <label className="flex items-center gap-2 text-xs cursor-pointer">
                <input
                  type="checkbox"
                  checked={mandatoryUpd}
                  onChange={(e) => setMandatoryUpd(e.target.checked)}
                  className="accent-[var(--primary)]"
                />
                <span>Require mandatory update for older Android APKs</span>
              </label>
              <button type="submit" disabled={savingOta} className="aerm-btn-primary text-xs">
                {savingOta ? 'Saving...' : 'Save Push & OTA Configuration'}
              </button>
            </form>
          )}

          {isAdminOrOwner && (
            <div className="aerm-card p-5 space-y-3">
              <h3 className="text-sm font-bold">Organization Backup</h3>
              <p className="text-xs text-[var(--ink-secondary)]">
                Download a complete JSON snapshot of AERM teams, member directory, tasks, meetings, and notices.
              </p>
              <button onClick={() => void handleExportBackup()} disabled={exporting} className="aerm-btn-secondary text-xs">
                <Download className="w-4 h-4" />
                {exporting ? 'Exporting...' : 'Export AERM JSON Backup'}
              </button>
            </div>
          )}
        </div>
      )}

      {/* Edit Member Modal */}
      {editingMember && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4">
          <form onSubmit={handleSaveEditMember} className="aerm-card max-w-md w-full p-6 space-y-4 shadow-2xl">
            <div className="flex items-center justify-between">
              <h3 className="text-base font-bold">Edit {editingMember.displayName}</h3>
              <button type="button" onClick={() => setEditingMember(null)} className="p-1 text-[var(--ink-secondary)]">
                <X className="w-5 h-5" />
              </button>
            </div>
            <div className="space-y-3">
              <div>
                <label className="block text-xs font-semibold mb-1">Role</label>
                <select
                  className="aerm-input"
                  value={editRole}
                  onChange={(e) => setEditRole(e.target.value as MemberRole)}
                >
                  <option value="member">Member</option>
                  <option value="leader">Team Leader</option>
                  <option value="team_head">Team Head</option>
                  <option value="core">Core</option>
                  {isOwner && <option value="admin">Admin</option>}
                </select>
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">Primary Team</label>
                <select
                  className="aerm-input"
                  value={editTeamId}
                  onChange={(e) => setEditTeamId(e.target.value)}
                >
                  {teams.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name}
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label className="block text-xs font-semibold mb-1">Designation</label>
                <input
                  className="aerm-input"
                  value={editDesignation}
                  onChange={(e) => setEditDesignation(e.target.value)}
                />
              </div>
            </div>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setEditingMember(null)} className="aerm-btn-secondary text-xs">
                Cancel
              </button>
              <button type="submit" disabled={savingMember} className="aerm-btn-primary text-xs">
                {savingMember ? 'Saving...' : 'Save Changes'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
