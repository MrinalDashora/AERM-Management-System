import React, { createContext, useContext, useEffect, useMemo, useRef, useState, useCallback } from 'react';
import { onAuthStateChanged, type User } from 'firebase/auth';
import { collection, doc, getDocFromServer, onSnapshot, query, where } from 'firebase/firestore';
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
  isTechPersonnel,
  type AttendanceRecord,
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
  memberships: WorkspaceMembership[];
  myMembership: WorkspaceMembership | null;
  membershipLoaded: boolean;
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
  attendance: AttendanceRecord[];
  leaveRequests: LeaveRequest[];
  memberSlots: MemberSlot[];
  memberRequests: MemberJoinRequest[];
  notifications: WorkspaceNotification[];
  unreadNotificationsCount: number;
  unreadPriorityNotices: WorkspaceAnnouncement[];
  pushEnabled: boolean;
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
  const [memberships, setMemberships] = useState<WorkspaceMembership[]>([]);
  const [myMembership, setMyMembership] = useState<WorkspaceMembership | null>(null);
  const [membershipLoaded, setMembershipLoaded] = useState(false);
  const [syncError, setSyncError] = useState<string | null>(null);
  const [syncEpoch, setSyncEpoch] = useState(0);

  const [tasks, setTasks] = useState<WorkspaceTask[]>([]);
  const [meetings, setMeetings] = useState<WorkspaceMeeting[]>([]);
  const [meetingRequests, setMeetingRequests] = useState<MeetingRequest[]>([]);
  const [announcements, setAnnouncements] = useState<WorkspaceAnnouncement[]>([]);
  const [feedPosts, setFeedPosts] = useState<FeedPost[]>([]);
  const [attendance, setAttendance] = useState<AttendanceRecord[]>([]);
  const [leaveRequests, setLeaveRequests] = useState<LeaveRequest[]>([]);
  const [memberSlots, setMemberSlots] = useState<MemberSlot[]>([]);
  const [memberRequests, setMemberRequests] = useState<MemberJoinRequest[]>([]);
  const [notifications, setNotifications] = useState<WorkspaceNotification[]>([]);
  const [pushEnabled, setPushEnabled] = useState(
    typeof window !== 'undefined' && 'Notification' in window && Notification.permission === 'granted'
  );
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
        setTasks([]);
        setMeetings([]);
        setAnnouncements([]);
        setNotifications([]);
      }
    });
  }, []);

  const retrySync = useCallback(() => {
    setSyncError(null);
    setMembershipLoaded(false);
    setSyncEpoch((n) => n + 1);
  }, []);

  const applyClaimedMembership = useCallback((membership: WorkspaceMembership) => {
    setMyMembership(membership);
    setMembershipLoaded(true);
    setSyncError(null);
  }, []);

  // 2. Core global docs (systemConfig, myMembership)
  useEffect(() => {
    if (!user || !db) return;
    const firestore = db;
    setSyncError(null);
    const unsubs: Array<() => void> = [];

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

    let cancelled = false;
    const memberRef = doc(firestore, 'workspaces', WORKSPACE_ID, 'memberships', user.uid);

    // Explicitly verify membership from the server so an empty offline cache snapshot
    // never falsely sends an existing member to the "Activate Your Member ID" screen.
    getDocFromServer(memberRef)
      .then((snap) => {
        if (cancelled) return;
        setSyncError(null);
        setMyMembership(snap.exists() ? ({ id: snap.id, ...snap.data() } as WorkspaceMembership) : null);
        setMembershipLoaded(true);
      })
      .catch(async (err: unknown) => {
        if (cancelled) return;
        const code = (err as { code?: string })?.code || '';
        const rawMsg = err instanceof Error ? err.message : 'Could not reach AERM Firestore database.';
        if (code === 'resource-exhausted' || rawMsg.toLowerCase().includes('quota exceeded')) {
          setSyncError('[resource-exhausted] Daily Firebase Firestore quota exceeded.');
          setMembershipLoaded(true);
          return;
        }
        const diag = await diagnoseFirestoreConnectivity().catch(() => null);
        if (cancelled) return;
        setSyncError(diag || rawMsg);
        setMembershipLoaded(true);
      });

    unsubs.push(
      onSnapshot(
        memberRef,
        (snap) => {
          // Ignore empty offline cache emissions before server responds
          if (!snap.exists() && snap.metadata.fromCache) return;
          setSyncError(null);
          setMyMembership(snap.exists() ? ({ id: snap.id, ...snap.data() } as WorkspaceMembership) : null);
          setMembershipLoaded(true);
        },
        async (err) => {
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
            diag || `${err.code ? `[${err.code}] ` : ''}${err.message || 'Could not reach AERM Firestore database.'}`
          );
          setMembershipLoaded(true);
        }
      )
    );

    return () => {
      cancelled = true;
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
  const canAccessWorkspace = Boolean(user && (isOwner || (myMembership && accountStatus === 'active')));

  // Stable primitive keys derived from myMembership so lastSeenAt/displayName changes
  // NEVER re-trigger touchLastSeen() or tear down/re-subscribe all Firestore listeners.
  const currentUid = user?.uid || '';
  const membershipUid = myMembership?.uid || '';
  const membershipRole = myMembership?.role || '';
  const membershipTeamsKey = useMemo(
    () => memberTeamIds(myMembership).filter((t) => t && t !== 'executive').sort().join(','),
    [myMembership]
  );
  const lastSeenSentAtRef = useRef<number>(0);

  // 3. Last Seen heartbeat & Suspended push cleanup (strictly throttled to once per 10 min)
  useEffect(() => {
    if (!currentUid || !membershipUid) return;
    if (!isOwner && accountStatus === 'suspended') {
      void unregisterWebPushToken(currentUid);
      return;
    }
    if (accountStatus === 'active') {
      const sendHeartbeatIfDue = () => {
        const now = Date.now();
        if (now - lastSeenSentAtRef.current < 600_000) return;
        lastSeenSentAtRef.current = now;
        void touchLastSeen().catch(() => {});
      };
      sendHeartbeatIfDue();
      const interval = setInterval(() => {
        if (document.visibilityState === 'visible') {
          sendHeartbeatIfDue();
        }
      }, 600_000);
      return () => clearInterval(interval);
    }
  }, [currentUid, membershipUid, isOwner, accountStatus]);

  // 4. Real-time workspace subscriptions aligned 1:1 with firestore.rules list predicates
  useEffect(() => {
    if (!currentUid || !db || !canAccessWorkspace) return;
    const firestore = db;
    const unsubs: Array<() => void> = [];
    const uid = currentUid;
    const myTeams = membershipTeamsKey ? membershipTeamsKey.split(',') : [];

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

    // Memberships directory
    unsubs.push(
      onSnapshot(
        collection(firestore, 'workspaces', WORKSPACE_ID, 'memberships'),
        (snap) => {
          const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceMembership));
          list.sort((a, b) => (a.displayName || '').localeCompare(b.displayName || ''));
          setMemberships(list);
        },
        (err) => console.error('[AERM] memberships listener error:', err)
      )
    );

    // Notifications (strictly single-field recipientUid == uid — zero composite index!)
    unsubs.push(
      onSnapshot(
        query(collection(firestore, 'workspaces', WORKSPACE_ID, 'notifications'), where('recipientUid', '==', uid)),
        (snap) => {
          const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceNotification));
          list.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
          setNotifications(list);
        },
        (err) => console.error('[AERM] notifications listener error:', err)
      )
    );

    // Tasks (Admin/Owner sees all; members query per team)
    if (isAdminOrOwner) {
      unsubs.push(
        onSnapshot(
          collection(firestore, 'workspaces', WORKSPACE_ID, 'tasks'),
          (snap) => {
            const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceTask));
            list.sort((a, b) => (a.deadlineEpochMs || 0) - (b.deadlineEpochMs || 0));
            setTasks(list);
          },
          (err) => console.error('[AERM] tasks listener error:', err)
        )
      );
    } else if (myTeams.length > 0) {
      const byTeam = new Map<string, WorkspaceTask[]>();
      const flushTasks = () => {
        const merged = Array.from(new Map(Array.from(byTeam.values()).flat().map((t) => [t.id, t])).values());
        merged.sort((a, b) => (a.deadlineEpochMs || 0) - (b.deadlineEpochMs || 0));
        setTasks(merged);
      };
      myTeams.forEach((tid) => {
        unsubs.push(
          onSnapshot(
            query(collection(firestore, 'workspaces', WORKSPACE_ID, 'tasks'), where('teamId', '==', tid)),
            (snap) => {
              byTeam.set(tid, snap.docs.map((d) => ({ id: d.id, ...d.data() } as WorkspaceTask)));
              flushTasks();
            },
            (err) => console.error('[AERM] team tasks listener error:', tid, err)
          )
        );
      });
    } else {
      setTasks([]);
    }

    // Meetings (Admin/Owner sees all; others merge all_teams + each of myTeams + allowedViewerUids)
    if (isAdminOrOwner) {
      unsubs.push(
        onSnapshot(
          collection(firestore, 'workspaces', WORKSPACE_ID, 'meetings'),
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

    // Meeting Requests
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
    } else if (membershipRole === 'team_head' || membershipRole === 'leader') {
      const reqBuckets = new Map<string, MeetingRequest[]>();
      const flushReqs = () => {
        const merged = Array.from(new Map(Array.from(reqBuckets.values()).flat().map((r) => [r.id, r])).values());
        merged.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
        setMeetingRequests(merged);
      };
      if (membershipRole === 'team_head' && myTeams.length > 0) {
        myTeams.forEach((tid) => {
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
      }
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
      // Individual priority notices targeted to me (works for Leaders too!)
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
      if (membershipRole !== 'leader') {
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
        myTeams.forEach((tid) => {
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
        collection(firestore, 'workspaces', WORKSPACE_ID, 'feedPosts'),
        (snap) => {
          const list = snap.docs.map((d) => ({ id: d.id, ...d.data() } as FeedPost));
          list.sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
          setFeedPosts(list);
        },
        (err) => console.error('[AERM] feedPosts listener error:', err)
      )
    );

    // Attendance
    if (isAdminOrOwner || isCore) {
      unsubs.push(
        onSnapshot(
          collection(firestore, 'workspaces', WORKSPACE_ID, 'attendance'),
          (snap) => {
            setAttendance(snap.docs.map((d) => ({ id: d.id, ...d.data() } as AttendanceRecord)));
          },
          (err) => console.error('[AERM] attendance listener error:', err)
        )
      );
    } else if ((membershipRole === 'team_head' || membershipRole === 'leader') && myTeams.length > 0) {
      const attBuckets = new Map<string, AttendanceRecord[]>();
      const flushAttendance = () => {
        const merged = Array.from(new Map(Array.from(attBuckets.values()).flat().map((r) => [r.id, r])).values());
        setAttendance(merged);
      };
      myTeams.forEach((tid) => {
        unsubs.push(
          onSnapshot(
            query(collection(firestore, 'workspaces', WORKSPACE_ID, 'attendance'), where('teamId', '==', tid)),
            (snap) => {
              attBuckets.set(`team_${tid}`, snap.docs.map((d) => ({ id: d.id, ...d.data() } as AttendanceRecord)));
              flushAttendance();
            },
            (err) => console.error('[AERM] team attendance listener error:', tid, err)
          )
        );
      });
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'attendance'), where('uid', '==', uid)),
          (snap) => {
            attBuckets.set('mine', snap.docs.map((d) => ({ id: d.id, ...d.data() } as AttendanceRecord)));
            flushAttendance();
          },
          (err) => console.error('[AERM] own attendance listener error:', err)
        )
      );
    } else {
      unsubs.push(
        onSnapshot(
          query(collection(firestore, 'workspaces', WORKSPACE_ID, 'attendance'), where('uid', '==', uid)),
          (snap) => {
            setAttendance(snap.docs.map((d) => ({ id: d.id, ...d.data() } as AttendanceRecord)));
          },
          (err) => console.error('[AERM] attendance listener error:', err)
        )
      );
    }

    // Leave Requests
    if (isAdminOrOwner) {
      unsubs.push(
        onSnapshot(
          collection(firestore, 'workspaces', WORKSPACE_ID, 'leaveRequests'),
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
  }, [currentUid, canAccessWorkspace, isAdminOrOwner, isCore, membershipRole, membershipTeamsKey, syncEpoch]);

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
      showToast('Instant Push Notifications enabled for this device!');
    } else {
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
    memberships,
    myMembership,
    membershipLoaded,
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
    attendance,
    leaveRequests,
    memberSlots,
    memberRequests,
    notifications,
    unreadNotificationsCount,
    unreadPriorityNotices,
    pushEnabled,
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
