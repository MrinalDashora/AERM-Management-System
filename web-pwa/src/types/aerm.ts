import type { Timestamp } from 'firebase/firestore';

export const WORKSPACE_ID = 'aerm_main';
export const DESIGNATED_OWNER_EMAIL = 'tanujkumar2405@gmail.com';

export type MemberRole = 'owner' | 'admin' | 'core' | 'team_head' | 'leader' | 'member';
export type AccountStatus = 'active' | 'inactive' | 'suspended';
export type TaskStatus = 'not_started' | 'ongoing' | 'completed';
export type MeetingPlatform = 'google_meet' | 'zoom' | 'other';
export type AttendanceStatus = 'present' | 'remote' | 'half_day' | 'leave';
export type LeaveRequestStatus = 'pending' | 'approved' | 'declined' | 'cancelled';

export interface TeamDescriptor {
  id: string;
  name: string;
}

export interface SystemConfig {
  id: string;
  ownerUid: string;
  ownerEmail: string;
  maintenanceMode: boolean;
  maintenanceMessage: string;
  techMemberUids: string[];
  otaManifestUrl?: string;
  latestVersionName?: string;
  latestVersionCode?: number;
  minSupportedVersionCode?: number;
  mandatoryUpdate?: boolean;
  releaseNotes?: string;
  apkDownloadUrl?: string;
  apkSha256?: string;
  pushApiBaseUrl?: string;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface WorkspaceMeta {
  id: string;
  workspaceId: string;
  name: string;
  teamIds: string[];
  teamNames: string[];
  adminUids: string[];
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface WorkspaceMembership {
  id: string;
  uid: string;
  workspaceId: string;
  memberIdDisplay: string;
  memberIdNormalized: string;
  teamId: string;
  teamName: string;
  teamIds?: string[];
  teamNames?: string[];
  teamRoles?: Record<string, string>;
  role: MemberRole;
  isTechMember: boolean;
  accountStatus?: AccountStatus;
  lastSeenAt?: Timestamp | null;
  designation: string;
  displayName: string;
  photoBase64?: string | null;
  email: string;
  allowedViewerUids: string[];
  requestedByName?: string;
  approvedByName?: string;
  addedByName?: string;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface MemberSlot {
  id: string;
  workspaceId: string;
  memberIdDisplay: string;
  memberIdNormalized: string;
  teamId: string;
  teamName: string;
  role: MemberRole;
  designation: string;
  isTechMember: boolean;
  assignedEmail?: string | null;
  claimedByUid: string;
  createdByUid: string;
  createdByName?: string;
  requestedByName?: string;
  approvedByName?: string;
  workspaceAdminUids: string[];
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface MemberPrivatePii {
  uid: string;
  workspaceId: string;
  fullName: string;
  email: string;
  phoneNumber: string;
  aadhaarNumber: string;
  dateOfBirth: string;
  designation: string;
  teamName: string;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface WorkspaceTask {
  id: string;
  workspaceId: string;
  title: string;
  description: string;
  teamId: string;
  teamName: string;
  teamIds?: string[];
  teamNames?: string[];
  assigneeUids: string[];
  assigneeNames: string[];
  allowedViewerUids: string[];
  deadlineEpochMs: number;
  requiredHours: number;
  status: TaskStatus;
  checkpointIds: string[];
  checkpointTitles: string[];
  checkpointDoneFlags: boolean[];
  checkpointCompletedBy?: string[];
  acceptedByUids?: string[];
  acceptedAtByUid?: Record<string, number>;
  requiresAcceptance?: boolean;
  isPriority?: boolean;
  createdByUid: string;
  createdByName: string;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface FeedPost {
  id: string;
  workspaceId: string;
  authorUid: string;
  authorName: string;
  teamId: string;
  teamName: string;
  caption: string;
  linkedTaskId?: string | null;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  driveFileId: string;
  driveWebUrl: string;
  storageOwnerEmail: string;
  allowedViewerUids: string[];
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface DepartmentInfo {
  id: string;
  workspaceId: string;
  teamId: string;
  teamName: string;
  description: string;
  guidelines: string;
  updatedByUid: string;
  updatedByName: string;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface DownloadedDocument {
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  blob: Blob;
  blobUrl: string;
}

export interface WorkspaceMeeting {
  id: string;
  workspaceId: string;
  subject: string;
  description: string;
  platform: MeetingPlatform;
  meetingLink: string;
  scheduledAtEpochMs: number;
  organizerUid: string;
  organizerName: string;
  scope: 'all_teams' | 'specific_team' | 'multi_team' | 'individual';
  targetTeamId: string;
  targetTeamName: string;
  targetTeamIds?: string[];
  targetTeamNames?: string[];
  invitedMemberUids?: string[];
  invitedMemberNames?: string[];
  allowedViewerUids: string[];
  status?: 'scheduled' | 'completed';
  momSummary?: string;
  momFileName?: string;
  momMimeType?: string;
  momSizeBytes?: number;
  hasMomAttachment?: boolean;
  momSubmittedByUid?: string;
  momSubmittedByName?: string;
  momSubmittedAt?: Timestamp | null;
  isDeleted?: boolean;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface MeetingRequest {
  id: string;
  workspaceId: string;
  requestedByUid: string;
  requestedByName: string;
  teamId: string;
  teamName: string;
  subject: string;
  description: string;
  platform: MeetingPlatform;
  meetingLink: string;
  scheduledAtEpochMs: number;
  status: 'pending' | 'approved' | 'rejected';
  reviewedByUid: string;
  reviewedByName?: string;
  reviewedAt?: Timestamp | null;
  invitedMemberUids?: string[];
  invitedMemberNames?: string[];
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface WorkspaceAnnouncement {
  id: string;
  workspaceId: string;
  title: string;
  body: string;
  scope: 'all_teams' | 'specific_team' | 'multi_team' | 'individual';
  targetTeamId: string;
  targetTeamName: string;
  targetTeamIds?: string[];
  targetTeamNames?: string[];
  authorUid: string;
  authorName: string;
  authorRole: MemberRole;
  isPriorityNotice?: boolean;
  targetMemberUids?: string[];
  targetMemberNames?: string[];
  seenByUids?: string[];
  fileName?: string;
  mimeType?: string;
  sizeBytes?: number;
  hasInlineAttachment?: boolean;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface AttendanceRecord {
  id: string;
  workspaceId: string;
  uid: string;
  displayName: string;
  teamId: string;
  teamName: string;
  dateKey: string;
  status: AttendanceStatus;
  note: string;
  markedByUid: string;
  markedByName: string;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface LeaveRequest {
  id: string;
  workspaceId: string;
  uid: string;
  displayName: string;
  teamId: string;
  teamName: string;
  startDateKey: string;
  endDateKey: string;
  reason: string;
  status: LeaveRequestStatus;
  reviewedByUid: string;
  reviewedByName: string;
  reviewedAt?: Timestamp | null;
  cancelledByUid?: string;
  cancelledByName?: string;
  cancelledAt?: Timestamp | null;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface MemberJoinRequest {
  id: string;
  workspaceId: string;
  requestedByUid: string;
  requestedByName: string;
  teamId: string;
  teamName: string;
  memberIdDisplay: string;
  memberIdNormalized: string;
  assignedEmail: string;
  designation: string;
  requestedRole: 'member' | 'leader';
  status: 'pending' | 'approved' | 'rejected';
  reviewedByUid: string;
  reviewedByName?: string;
  reviewedAt?: Timestamp | null;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export interface WorkspaceNotification {
  id: string;
  workspaceId: string;
  recipientUid: string;
  senderUid: string;
  teamId: string;
  type:
    | 'task'
    | 'task_deadline'
    | 'meeting'
    | 'meeting_request'
    | 'announcement'
    | 'notice'
    | 'member_request'
    | 'leave_request'
    | 'security'
    | 'system';
  title: string;
  body: string;
  referenceId: string;
  isRead: boolean;
  createdAt?: Timestamp | null;
  updatedAt?: Timestamp | null;
}

export const ROLE_LABELS: Record<MemberRole, string> = {
  owner: 'Owner',
  admin: 'Admin',
  core: 'Core',
  team_head: 'Team Head',
  leader: 'Team Leader',
  member: 'Member',
};

export const ROLE_RANK: Record<MemberRole, number> = {
  owner: 0,
  admin: 1,
  core: 2,
  team_head: 3,
  leader: 4,
  member: 5,
};

export function memberUidOf(m: WorkspaceMembership | null | undefined): string {
  if (!m) return '';
  return (m.uid || m.id || '').trim();
}

export function memberTeamIds(m: WorkspaceMembership | null | undefined): string[] {
  if (!m) return [];
  const list = [...(m.teamIds || []), m.teamId]
    .map((t) => (t || '').trim())
    .filter((t) => Boolean(t) && t !== 'executive');
  return Array.from(new Set(list));
}

export function memberTeamPairs(
  m: WorkspaceMembership | null | undefined,
  workspaceTeams?: TeamDescriptor[]
): Array<{ teamId: string; teamName: string; role: MemberRole }> {
  if (!m) return [];
  const ids = memberTeamIds(m);
  const nameById = new Map<string, string>();
  (workspaceTeams || []).forEach((t) => nameById.set(t.id, t.name));
  (m.teamIds || []).forEach((tid, idx) => {
    const nm = m.teamNames?.[idx];
    if (tid && nm && !nameById.has(tid)) nameById.set(tid, nm);
  });
  if (m.teamId && m.teamName && m.teamName.toLowerCase() !== 'organization' && !nameById.has(m.teamId)) {
    nameById.set(m.teamId, m.teamName);
  }
  return ids.map((tid) => ({
    teamId: tid,
    teamName:
      nameById.get(tid) ||
      tid
        .replace(/_/g, ' ')
        .replace(/\b\w/g, (c) => c.toUpperCase()),
    role: roleForTeam(m, tid),
  }));
}

export function belongsToTeam(m: WorkspaceMembership | null | undefined, teamId: string): boolean {
  if (!m || !teamId) return false;
  if (teamId === 'all') return true;
  return m.teamId === teamId || (m.teamIds || []).includes(teamId);
}

export function roleForTeam(m: WorkspaceMembership | null | undefined, teamId: string): MemberRole {
  if (!m) return 'member';
  if (m.role === 'owner' || m.role === 'admin' || m.role === 'core') return m.role;
  const scoped = m.teamRoles?.[teamId];
  if (scoped && scoped in ROLE_LABELS) return scoped as MemberRole;
  return m.role;
}

export function hasMixedTeamRoles(m: WorkspaceMembership | null | undefined): boolean {
  if (!m) return false;
  if (m.role === 'owner' || m.role === 'admin' || m.role === 'core') return false;
  const ids = memberTeamIds(m);
  if (ids.length <= 1) return false;
  return new Set(ids.map((tid) => roleForTeam(m, tid))).size > 1;
}

export function memberHeadTeamIds(m: WorkspaceMembership | null | undefined): string[] {
  if (!m) return [];
  if (m.role === 'owner' || m.role === 'admin' || m.role === 'core') return [];
  return memberTeamIds(m).filter((tid) => roleForTeam(m, tid) === 'team_head');
}

export function memberLeaderTeamIds(m: WorkspaceMembership | null | undefined): string[] {
  if (!m) return [];
  if (m.role === 'owner' || m.role === 'admin' || m.role === 'core') return [];
  return memberTeamIds(m).filter((tid) => roleForTeam(m, tid) === 'leader');
}

export function memberPhotoSrc(photoBase64?: string | null): string | null {
  const raw = (photoBase64 || '').trim();
  if (!raw || raw.length < 16) return null;
  if (raw.startsWith('data:image/')) return raw;
  return `data:image/jpeg;base64,${raw}`;
}

export function isLeaveActiveOnDate(leave: LeaveRequest, dateKey: string): boolean {
  return (
    leave.status === 'approved' &&
    Boolean(leave.startDateKey) &&
    Boolean(leave.endDateKey) &&
    leave.startDateKey <= dateKey &&
    leave.endDateKey >= dateKey
  );
}

export function getActiveLeaveForMember(
  uid: string,
  leaveRequests: LeaveRequest[],
  dateKey = todayDateKey()
): LeaveRequest | undefined {
  if (!uid) return undefined;
  return leaveRequests.find((l) => l.uid === uid && isLeaveActiveOnDate(l, dateKey));
}

export function formatFileSize(bytes?: number): string {
  if (!bytes || bytes <= 0) return '';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function isTechPersonnel(m: WorkspaceMembership | null | undefined, sys: SystemConfig | null): boolean {
  if (!m) return false;
  if (m.isTechMember) return true;
  if (sys?.techMemberUids?.includes(m.uid)) return true;
  const hay = [m.teamId, m.teamName, ...(m.teamIds || []), ...(m.teamNames || [])]
    .join(' ')
    .toLowerCase();
  return hay.includes('tech');
}

export function formatTimestamp(ts?: Timestamp | null): string {
  if (!ts) return 'Just now';
  const date = typeof ts.toDate === 'function' ? ts.toDate() : new Date();
  return date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  });
}

export function formatEpoch(ms: number): string {
  if (!ms) return 'No date';
  return new Date(ms).toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  });
}

export function todayDateKey(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function isSafeHttpUrl(url: string): boolean {
  try {
    const parsed = new URL(url.trim());
    return parsed.protocol === 'https:' || parsed.protocol === 'http:';
  } catch {
    return false;
  }
}
