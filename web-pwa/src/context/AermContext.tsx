import React, { createContext, useContext, useEffect, useMemo, useRef, useState, useCallback } from 'react';
import { onAuthStateChanged, type User } from 'firebase/auth';
import { collection, doc, limit, onSnapshot, query, where } from 'firebase/firestore';
import {
  auth,
  db,
  diagnoseFirestoreConnectivity,
  isFirebaseConfigured,
  registerWebPushToken,
  unregisterWebPushToken,
} from '../lib/firebase';
import { touchLastSeen } from '../lib/repository';
import {
  WORKSPACE_ID,
  DESIGNATED_OWNER_EMAIL,
  memberTeamIds,
  memberHeadTeamIds,
  memberLeaderTeamIds,
  isTechPersonnel,
  type DepartmentInfo,
  type FeedPost,
  type LeaveRequest,
  type MeetingRequest,
  type MemberJoinRequest,
  type MemberSlot,
  type SystemConfig,
  type TeamDescriptor,
  type WorkspaceAnnouncement,
  type WorkspaceMeeting,
  type WorkspaceMembership,
  type WorkspaceMeta,
  type WorkspaceNotification,
  type WorkspaceTask,
} from '../types/aerm';

export interface ToastState {
  message: string;
  isError?: boolean;
}

interface AermContextValue {
  firebaseReady: boolean;
  authLoading: boolean;
  user: User | null;
  systemConfig: SystemConfig | null;
  workspaceMeta: WorkspaceMeta | null;
  teams: TeamDescriptor[];
  departments: DepartmentInfo[];
  memberships: WorkspaceMembership[];
  myMembership: WorkspaceMembership | null;
  membershipLoaded: boolean;
  isRefreshing: boolean;
  syncError: string | null;
  retrySync: () => void;
  applyClaimedMembership: (membership: WorkspaceMembership) => void;
  isOwner: boolean;
  isAdminOrOwner: boolean;
  isCore: boolean;
  isTech: boolean;
  tasks: WorkspaceTask[];
  meetings: WorkspaceMeeting[];
  meetingRequests: MeetingRequest[];
  announcements: WorkspaceAnnouncement[];
  feedPosts: FeedPost[];
  leaveRequests: LeaveRequest[];
  memberSlots: MemberSlot[];
  memberRequests: MemberJoinRequest[];
  notifications: WorkspaceNotification[];
  unreadNotificationsCount: number;
  unreadPriorityNotices: WorkspaceAnnouncement[];
  pushEnabled: boolean;
  pushReason: string | null;
  enablePushNotifications: () => Promise<void>;
  toast: ToastState | null;
  showToast: (message: string, isError?: boolean) => void;
  clearToast: () => void;
}

const AermContext = createContext<AermContextValue | null>(null);

export const AermProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [authLoading, setAuthLoading] = useState(true);
  const [user, setUser] = useState<User | null>(null);
  const [systemConfig, setSystemConfig] = useState<SystemConfig | null>(null);
  const [workspaceMeta, setWorkspaceMeta] = useState<WorkspaceMeta | null>(null);
  const [departments, setDepartments] = useState<DepartmentInfo[]>([]);
  const [memberships, setMemberships] = useState<WorkspaceMembership[]>([]);
  const [myMembership, setMyMembership] = useState<WorkspaceMembership | null>(null);
  const [membershipLoaded, setMembershipLoaded] = useState(false);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [syncError, setSyncError] = useState<string | null>(null);
  const [syncEpoch, setSyncEpoch] = useState(0);

  const [tasks, setTasks] = useState<WorkspaceTask[]>([]);
  const [meetings, setMeetings] = useState<WorkspaceMeeting[]>([]);
  const [meetingRequests, setMeetingRequests] = useState<MeetingRequest[]>([]);
  const [announcements, setAnnouncements] = useState<WorkspaceAnnouncement[]>([]);
  const [feedPosts, setFeedPosts] = useState<FeedPost[]>([]);
  const [leaveRequests, setLeaveRequests] = useState<LeaveRequest[]>([]);
  const [memberSlots, setMemberSlots] = useState<MemberSlot[]>([]);
  const [memberRequests, setMemberRequests] = useState<MemberJoinRequest[]>([]);
  const [notifications, setNotifications] = useState<WorkspaceNotification[]>([]);
  const [pushEnabled, setPushEnabled] = useState(false);
  const [pushReason, setPushReason] = useState<string | null>(null);
  const [toast, setToast] = useState<ToastState | null>(null);

  const showToast = useCallback((message: string, isError = false) => {
    setToast({ message, isError });
  }, []);

  const clearToast = useCallback(() => setToast(null), []);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 4200);
    return () => clearTimeout(t);
  }, [toast]);

  // 1. Auth listener
  useEffect(() => {
    if (!isFirebaseConfigured || !auth) {
      setAuthLoading(false);
      return;
    }
    return onAuthStateChanged(auth, (u) => {
      setUser(u);
      setAuthLoading(false);
      if (!u) {
        setMyMembership(null);
        setMembershipLoaded(false);
        setMemberships([]);
        setDepartments([]);
        setTasks([]);
        setMeetings([]);
        setAnnouncements([]);
        setFeedPosts([]);
        setLeaveRequests([]);
        setNotifications([]);
        setPushEnabled(false);
        setPushReason(null);
      }
    });
  }, []);

  const retrySync = useCallback(() => {
    setSyncError(null);
    setIsRefreshing(true);
    setSyncEpoch((n) => n + 1);
    setTimeout(() => setIsRefreshing(false), 1800);
  }, []);

  const applyClaimedMembership = useCallback((membership: WorkspaceMembership) => {
    setMyMembership(membership);
    setMembershipLoaded(true);
    setSyncError(null);
  }, []);

  // 2. Core global docs (systemConfig, myMembership) with 12s connection watchdog
  useEffect(() => {
    if (!user || !db) return;
    const firestore = db;
    setSyncError(null);
    const unsubs: Array<() => void> = [];
    let cancelled = false;
    let resolvedInitial = false;

    const watchdog = setTimeout(async () => {
      if (cancelled || resolvedInitial) return;
      const diag = await diagnoseFirestoreConnectivity().catch(() => null);
      if (cancelled || resolvedInitial) return;
      setSyncError(
        diag || 'Connection to AERM server timed out. Check your internet or pause any Ad Blocker, then tap Retry Sync.'
      );
      setMembershipLoaded(true);
    }, 12000);

    unsubs.push(
      onSnapshot(
        doc(firestore, 'systemConfig', 'global'),
        (snap) => {
          setSystemConfig(snap.exists() ? ({ id: snap.id, ...snap.data() } as SystemConfig) : null);
        },
        (err) => {
          console.error('[AERM] systemConfig listener error:', err);
        }
      )
    );

    const memberRef = doc(firestore, 'workspaces', WORKSPACE_ID, 'memberships', user.uid);

    unsubs.push(
      onSnapshot(
        memberRef,
        (snap) => {
          if (!snap.exists() && snap.metadata.fromCache) return;
          resolvedInitial = true;
          clearTimeout(watchdog);
          setSyncError(null);
          if (snap.exists()) {
            const raw = snap.data() as WorkspaceMembership;
            setMyMembership({ ...raw, id: snap.id, uid: raw.uid || snap.id });
          } else {
            setMyMembership(null);
          }
          setMembershipLoaded(true);
        },
        async (err) => {
          resolvedInitial = true;
          clearTimeout(watchdog);
          console.error('[AERM] membership listener error:', err);
          if (err.code === 'resource-exhausted' || (err.message || '').toLowerCase().includes('quota exceeded')) {
            if (!cancelled) {
              setSyncError('[resource-exhausted] Daily Firebase Firestore quota exceeded.');
              setMembershipLoaded(true);
            }
            return;
          }
          const diag = await diagnoseFirestoreConnectivity().catch(() => null);
          if (cancelled) return;
          setSyncError(
            diag || 'Could not reach AERM workspace right now. Please tap Retry Sync.'
          );
          setMembershipLoaded(true);
        }
      )
    );

    return () => {
      cancelled = true;
      clearTimeout(watchdog);
      unsubs.forEach((u) => u());
    };
  }, [user, syncEpoch]);

  const isOwner = useMemo(() => {
    if (!user) return false;
    const email = (user.email || '').trim().toLowerCase();
    return (
      systemConfig?.ownerUid === user.uid ||
      email === DESIGNATED_OWNER_EMAIL ||
      myMembership?.role === 'owner'
    );
  }, [user, systemConfig, myMembership]);

  const isAdminOrOwner = useMemo(
    () => isOwner || myMembership?.role === 'admin',
    [isOwner, myMembership]
  );

  const isCore = useMemo(() => myMembership?.role === 'core', [myMembership]);

  const isTech = useMemo(
    () => isOwner || isTechPersonnel(myMembership, systemConfig),
    [isOwner, myMembership, systemConfig]
  );

  const accountStatus = myMembership?.accountStatus || 'active';
  const maintenanceBlocked = Boolean(systemConfig?.maintenanceMode && !isOwner && !isTech);
  const canAccessWorkspace = Boolean(
    user && !maintenanceBlocked && (isOwner || (myMembership && accountStatus === 'active'))
  );

  // Stable primitive keys derived from myMembership so lastSeenAt/displayName/photo changes
  // NEVER re-trigger touchLastSeen() or tear down/re-subscribe all Firestore listeners.
  const currentUid = user?.uid || '';
  const membershipUid = myMembership?.uid || '';
  const membershipRole = myMembership?.role || '';
  const membershipTeamsKey = useMemo(
    () => memberTeamIds(myMembership).sort().join(','),
    [myMembership]
  );
  const membershipTeamRolesKey = useMemo(
    () =>
      Object.entries(myMembership?.teamRoles || {})
        .sort(([a], [b]) => a.localeCompare(b))
        .map(([k, v]) => `${k}:${v}`)
        .join(','),
    [myMembership]
  );
  const lastSeenSentAtRef = useRef<number>(0);

  // 2b. Silently auto-register / refresh Web Push token whenever permission is already granted
  useEffect(() => {
    if (!currentUid || !canAccessWorkspace) return;
    if (typeof window === 'undefined' || !('Notification' in window)) return;
    if (Notification.permission !== 'granted') {
      setPushEnabled(false);
      return;
    }
    let active = true;
    registerWebPushToken(currentUid, { silent: true })
      .then((res) => {
        if (!active) return;
        setPushEnabled(res.enabled);
        setPushReason(res.enabled ? null : res.reason || null);
      })
      .catch(() => {
        if (active) setPushEnabled(false);
      });
    return () => {
      active = false;
    };
  }, [currentUid, canAccessWorkspace]);

  // 3. Last Seen heartbeat & Suspended push cleanup (strictly throttled to once per 30 min)
  useEffect(() => {
    if (!currentUid || !membershipUid || maintenanceBlocked) return;
    if (!isOwner && accountStatus === 'suspended') {
      void unregisterWebPushToken(currentUid);
      return;
    }
    if (accountStatus === 'active') {
      const storageKey = `aerm_last_seen_ts_${currentUid}`;
      const cooldownMs = 1_800_000;
      const sendHeartbeatIfDue = () => {
        const now = Date.now();
        let storedTs = lastSeenSentAtRef.current;
        try {
          const fromStorage = Number(window.localStorage.getItem(storageKey) || '0');
          if (Number.isFinite(fromStorage) && fromStorage > storedTs) storedTs = fromStorage;
        } catch {
          // Ignore storage restrictions
        }
        if (now - storedTs < cooldownMs) return;
        lastSeenSentAtRef.current = now;
        try {
          window.localStorage.setItem(storageKey, String(now));
        } catch {
          // Ignore storage restrictions
        }
        void touchLastSeen().catch(() => {});
      };
      sendHeartbeatIfDue();
      const interval = setInterval(() => {
        if (document.visibilityState === 'visible') {
          sendHeartbeatIfDue();
        }
      }, cooldownMs);
      return () => clearInterval(interval);
    }
  }, [currentUid, membershipUid, isOwner, accountStatus, maintenanceBlocked]);

  // 4. Real-time workspace subscriptions aligned 1:1 with firestore.rules list predicates
  useEffect(() => {
    if (!currentUid || !db || !canAccessWorkspace) return;
    const firestore = db;
    const unsubs: Array<() => void> = [];
    const uid = currentUid;
    const myTeams = membershipTeamsKey ? membershipTeamsKey.split(',') : [];
    const headTeams = memberHeadTeamIds(myMembership);
    const leaderTeams = memberLeaderTeamIds(myMembership);

    // Workspace meta
    unsubs.push(
      onSnapshot(
        doc(firestore, 'workspaces', WORKSPACE_ID),
        (snap) => {
          setWorkspaceMeta(snap.exists() ? ({ id: snap.id, ...snap.data() } as WorkspaceMeta) : null);
        },
        (err) => console.error('[AERM] workspaceMeta listener error:', err)
      )
    );

    // Department info & guidelines (all workspace members)
    unsubs.push(
      onSnapshot(
        query(collection(firestore, 'workspaces', WORKSPACE_ID, 'departments'), limit(40)),
        (snap) => {
          const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as DepartmentInfo));
          setDepartments(list);
        },
        (err) => console.error('[AERM] departments listener error:', err)
      )
    );

    // Memberships directory (normalize uid = raw.uid || d.id so selection/lookup never collides!)
    unsubs.push(
      onSnapshot(
        collection(firestore, 'workspaces', WORKSPACE_ID, 'memberships'),
        (snap) => {
          const list = snap.docs.map((d) => {
            const raw = d.data() as WorkspaceMembership;
            return { ...raw, id: d.id, uid: raw.uid || d.id };
          });
          list.sort((a, b) => (a.displayName || '').localeCompare(b.displayName || ''));
          setMemberships(list);
        },
        (err) => console.error('[AERM] memberships listener error:', err)
      )
    );

    // Notifications (strictly single-field recipientUid == uid + limit)
    unsubs.push(
      onSnapshot(
        query(collection(firestore, 'workspaces', WORKSPACE_ID, 'notifications'), where('recipientUid', '==', uid), limit(50)),
        (snap) => {
          const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceNotification));
          list.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
          setNotifications(list);
        },
        (err) => console.error('[AERM] notifications listener error:', err)
      )
    );

    // Tasks (includes allowedViewerUids listener so multi-team tasks appear for every selected team)
    if (isAdminOrOwner) {
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'tasks'), limit(150)),
          (snap) => {
            const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceTask));
            list.sort((a, b) => (a.deadlineEpochMs || Number.MAX_SAFE_INTEGER) - (b.deadlineEpochMs || Number.MAX_SAFE_INTEGER));
            setTasks(list);
          },
          (err) => console.error('[AERM] tasks listener error:', err)
        )
      );
    } else {
      const byBucket = new Map<string, WorkspaceTask[]>();
      const flushTasks = () => {
        const merged = Array.from(new Map(Array.from(byBucket.values()).flat().map((t) => [t.id, t])).values());
        merged.sort((a, b) => (a.deadlineEpochMs || Number.MAX_SAFE_INTEGER) - (b.deadlineEpochMs || Number.MAX_SAFE_INTEGER));
        setTasks(merged);
      };
      myTeams.forEach((tid) => {
        unsubs.push(
          onSnapshot(
            query(collection(firestore, 'workspaces', WORKSPACE_ID, 'tasks'), where('teamId', '==', tid), limit(100)),
            (snap) => {
              byBucket.set(`team_${tid}`, snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceTask)));
              flushTasks();
            },
            (err) => console.error('[AERM] team tasks listener error:', tid, err)
          )
        );
      });
      unsubs.push(
        onSnapshot(
          query(
            collection(firestore, 'workspaces', WORKSPACE_ID, 'tasks'),
            where('allowedViewerUids', 'array-contains', uid),
            limit(100)
          ),
          (snap) => {
            byBucket.set('viewer', snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceTask)));
            flushTasks();
          },
          (err) => console.error('[AERM] viewer tasks listener error:', err)
        )
      );
    }

    // Meetings
    if (isAdminOrOwner) {
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'meetings'), limit(100)),
          (snap) => {
            const list = snap.docs
              .map((d) => ({ id: d.id, ...d.data() } as WorkspaceMeeting))
              .filter((m) => !m.isDeleted);
            list.sort((a, b) => (b.scheduledAtEpochMs || 0) - (a.scheduledAtEpochMs || 0));
            setMeetings(list);
          },
          (err) => console.error('[AERM] meetings listener error:', err)
        )
      );
    } else {
      const buckets = new Map<string, WorkspaceMeeting[]>();
      const flushMeetings = () => {
        const merged = Array.from(new Map(Array.from(buckets.values()).flat().map((m) => [m.id, m])).values())
          .filter((m) => !m.isDeleted);
        merged.sort((a, b) => (b.scheduledAtEpochMs || 0) - (a.scheduledAtEpochMs || 0));
        setMeetings(merged);
      };
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'meetings'), where('targetTeamId', '==', 'all')),
          (snap) => {
            buckets.set('all', snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceMeeting)));
            flushMeetings();
          },
          (err) => console.error('[AERM] all meetings listener error:', err)
        )
      );
      myTeams.forEach((tid) => {
        unsubs.push(
          onSnapshot(
            query(collection(firestore, 'workspaces', WORKSPACE_ID, 'meetings'), where('targetTeamId', '==', tid)),
            (snap) => {
              buckets.set(`team_${tid}`, snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceMeeting)));
              flushMeetings();
            },
            (err) => console.error('[AERM] team meetings listener error:', tid, err)
          )
        );
      });
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'meetings'), where('allowedViewerUids', 'array-contains', uid)),
          (snap) => {
            buckets.set('viewer', snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceMeeting)));
            flushMeetings();
          },
          (err) => console.error('[AERM] viewer meetings listener error:', err)
        )
      );
    }

    // Meeting Requests (team-scoped head + leader support)
    if (isAdminOrOwner) {
      unsubs.push(
        onSnapshot(
          collection(firestore, 'workspaces', WORKSPACE_ID, 'meetingRequests'),
          (snap) => {
            const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as MeetingRequest));
            list.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
            setMeetingRequests(list);
          },
          (err) => console.error('[AERM] meetingRequests listener error:', err)
        )
      );
    } else if (headTeams.length > 0 || leaderTeams.length > 0 || membershipRole === 'team_head' || membershipRole === 'leader') {
      const reqBuckets = new Map<string, MeetingRequest[]>();
      const flushReqs = () => {
        const merged = Array.from(new Map(Array.from(reqBuckets.values()).flat().map((r) => [r.id, r])).values());
        merged.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
        setMeetingRequests(merged);
      };
      const scopedHeadTeams = headTeams.length > 0 ? headTeams : membershipRole === 'team_head' ? myTeams : [];
      scopedHeadTeams.forEach((tid) => {
        unsubs.push(
          onSnapshot(
            query(collection(firestore, 'workspaces', WORKSPACE_ID, 'meetingRequests'), where('teamId', '==', tid)),
            (snap) => {
              reqBuckets.set(`team_${tid}`, snap.docs.map((d) => ({ id: d.id, ...d.data() } as MeetingRequest)));
              flushReqs();
            },
            (err) => console.error('[AERM] team meetingRequests listener error:', tid, err)
          )
        );
      });
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'meetingRequests'), where('requestedByUid', '==', uid)),
          (snap) => {
            reqBuckets.set('mine', snap.docs.map((d) => ({ id: d.id, ...d.data() } as MeetingRequest)));
            flushReqs();
          },
          (err) => console.error('[AERM] own meetingRequests listener error:', err)
        )
      );
    }

    // Announcements & Priority Notices
    if (isAdminOrOwner || isCore) {
      unsubs.push(
        onSnapshot(
          collection(firestore, 'workspaces', WORKSPACE_ID, 'announcements'),
          (snap) => {
            const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceAnnouncement));
            list.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
            setAnnouncements(list);
          },
          (err) => console.error('[AERM] announcements listener error:', err)
        )
      );
    } else {
      const buckets = new Map<string, WorkspaceAnnouncement[]>();
      const flushAnns = () => {
        const merged = Array.from(new Map(Array.from(buckets.values()).flat().map((a) => [a.id, a])).values());
        merged.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
        setAnnouncements(merged);
      };
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'announcements'), where('targetMemberUids', 'array-contains', uid)),
          (snap) => {
            buckets.set('indiv', snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceAnnouncement)));
            flushAnns();
          },
          (err) => console.error('[AERM] individual announcements listener error:', err)
        )
      );
      const nonLeaderTeams = myTeams.filter((tid) => !leaderTeams.includes(tid));
      const canReadAllAnns = membershipRole !== 'leader' || headTeams.length > 0 || nonLeaderTeams.length > 0;
      if (canReadAllAnns) {
        unsubs.push(
          onSnapshot(
            query(collection(firestore, 'workspaces', WORKSPACE_ID, 'announcements'), where('targetTeamId', '==', 'all')),
            (snap) => {
              buckets.set('all', snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceAnnouncement)));
              flushAnns();
            },
            (err) => console.error('[AERM] all announcements listener error:', err)
          )
        );
        nonLeaderTeams.forEach((tid) => {
          unsubs.push(
            onSnapshot(
              query(collection(firestore, 'workspaces', WORKSPACE_ID, 'announcements'), where('targetTeamId', '==', tid)),
              (snap) => {
                buckets.set(`team_${tid}`, snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceAnnouncement)));
                flushAnns();
              },
              (err) => console.error('[AERM] team announcements listener error:', tid, err)
            )
          );
        });
      }
    }

    // Feed Posts
    unsubs.push(
      onSnapshot(
        query(collection(firestore, 'workspaces', WORKSPACE_ID, 'feedPosts'), limit(60)),
        (snap) => {
          const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as FeedPost));
          list.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
          setFeedPosts(list);
        },
        (err) => console.error('[AERM] feedPosts listener error:', err)
      )
    );

    // Leave Requests (used for Leave management + "On Leave" badges across Directory/Teams)
    if (isAdminOrOwner) {
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'leaveRequests'), limit(120)),
          (snap) => {
            const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as LeaveRequest));
            list.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
            setLeaveRequests(list);
          },
          (err) => console.error('[AERM] leaveRequests listener error:', err)
        )
      );
    } else {
      const buckets = new Map<string, LeaveRequest[]>();
      const flushLeaves = () => {
        const merged = Array.from(new Map(Array.from(buckets.values()).flat().map((l) => [l.id, l])).values());
        merged.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
        setLeaveRequests(merged);
      };
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'leaveRequests'), where('uid', '==', uid)),
          (snap) => {
            buckets.set('mine', snap.docs.map((d) => ({ id: d.id, ...d.data() } as LeaveRequest)));
            flushLeaves();
          },
          (err) => console.error('[AERM] own leaveRequests listener error:', err)
        )
      );
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'leaveRequests'), where('status', '==', 'approved')),
          (snap) => {
            buckets.set('approved', snap.docs.map((d) => ({ id: d.id, ...d.data() } as LeaveRequest)));
            flushLeaves();
          },
          (err) => console.error('[AERM] approved leaveRequests listener error:', err)
        )
      );
    }

    // Admin Slots & Join Requests
    if (isAdminOrOwner || isCore) {
      unsubs.push(
        onSnapshot(
          collection(firestore, 'workspaces', WORKSPACE_ID, 'memberSlots'),
          (snap) => {
            setMemberSlots(snap.docs.map((d) => ({ id: d.id, ...d.data() } as MemberSlot)));
          },
          (err) => console.error('[AERM] memberSlots listener error:', err)
        )
      );
    }
    if (isAdminOrOwner) {
      unsubs.push(
        onSnapshot(
          collection(firestore, 'workspaces', WORKSPACE_ID, 'memberRequests'),
          (snap) => {
            setMemberRequests(snap.docs.map((d) => ({ id: d.id, ...d.data() } as MemberJoinRequest)));
          },
          (err) => console.error('[AERM] memberRequests listener error:', err)
        )
      );
    }

    return () => unsubs.forEach((u) => u());
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [currentUid, canAccessWorkspace, isAdminOrOwner, isCore, membershipRole, membershipTeamsKey, membershipTeamRolesKey, syncEpoch]);

  const teams = useMemo<TeamDescriptor[]>(() => {
    if (!workspaceMeta) return [];
    return (workspaceMeta.teamIds || []).map((id, idx) => ({
      id,
      name: workspaceMeta.teamNames?.[idx] || id,
    }));
  }, [workspaceMeta]);

  const unreadNotificationsCount = useMemo(
    () => notifications.filter((n) => !n.isRead).length,
    [notifications]
  );

  const unreadPriorityNotices = useMemo(() => {
    if (!user) return [];
    return announcements.filter(
      (a) =>
        a.isPriorityNotice === true &&
        a.authorUid !== user.uid &&
        !(a.seenByUids || []).includes(user.uid)
    );
  }, [announcements, user]);

  const enablePushNotifications = useCallback(async () => {
    if (!user) return;
    const result = await registerWebPushToken(user.uid);
    if (result.enabled) {
      setPushEnabled(true);
      setPushReason(null);
      showToast('Instant Lock-Screen Notifications enabled for this device!');
    } else {
      setPushEnabled(false);
      setPushReason(result.reason || null);
      showToast(result.reason || 'Could not enable push notifications.', true);
    }
  }, [user, showToast]);

  const value: AermContextValue = {
    firebaseReady: isFirebaseConfigured,
    authLoading,
    user,
    systemConfig,
    workspaceMeta,
    teams,
    departments,
    memberships,
    myMembership,
    membershipLoaded,
    isRefreshing,
    syncError,
    retrySync,
    applyClaimedMembership,
    isOwner,
    isAdminOrOwner,
    isCore,
    isTech,
    tasks,
    meetings,
    meetingRequests,
    announcements,
    feedPosts,
    leaveRequests,
    memberSlots,
    memberRequests,
    notifications,
    unreadNotificationsCount,
    unreadPriorityNotices,
    pushEnabled,
    pushReason,
    enablePushNotifications,
    toast,
    showToast,
    clearToast,
  };

  return <AermContext.Provider value={value}>{children}</AermContext.Provider>;
};

export function useAerm(): AermContextValue {
  const ctx = useContext(AermContext);
  if (!ctx) throw new Error('useAerm must be used inside AermProvider');
  return ctx;
}
