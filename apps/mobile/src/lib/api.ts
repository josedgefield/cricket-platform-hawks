import type { Rate } from './format';

/**
 * Backend base URL. Set EXPO_PUBLIC_API_URL in .env.local (see .env.example):
 * localhost for web, 10.0.2.2 for the Android emulator, your computer's IP for a phone.
 */
export const API_URL = (process.env.EXPO_PUBLIC_API_URL ?? 'http://localhost:8080').replace(/\/+$/, '');

const TIMEOUT_MS = 10_000;

// ---- Types mirroring the backend's StatsViews (null always means "unknown") ----

export type SourceCode = 'sca' | 'cricheroes';

export type Batting = {
  inns: number | null;
  notOuts: number | null;
  runs: number | null;
  balls: number | null;
  highScore: number | null;
  fours: number | null;
  sixes: number | null;
  average: Rate;
  strikeRate: Rate;
};

export type Bowling = {
  inns: number | null;
  overs: string | null;
  balls: number | null;
  maidens: number | null;
  runs: number | null;
  wickets: number | null;
  average: Rate;
  economy: Rate;
  strikeRate: Rate;
};

export type Fielding = {
  catches: number | null;
  stumpings: number | null;
  runOuts: number | null;
  dismissals: number | null;
};

export type PlayerStats = {
  playerId: string;
  name: string;
  sources: SourceCode[];
  matches: number | null;
  batting: Batting | null;
  bowling: Bowling | null;
  fielding: Fielding | null;
  /** Counts recovered exactly from a published rate, as "batting.balls", "bowling.runs" etc. */
  recovered: string[];
  /** Which sources each category total adds up (a source may not list the player in every category). */
  coverage: { batting: SourceCode[]; bowling: SourceCode[]; fielding: SourceCode[] };
  /** Figures that include a correction by the club's stats admin, named like `recovered`. */
  corrected: string[];
};

export type StatCorrection = {
  id: string;
  playerId: string;
  player: string;
  competitionId: string;
  competition: string;
  field: string;
  value: number;
  reason: string;
  createdAt: string;
  live: boolean;
};

export type SourceStatus = {
  source: SourceCode;
  lastSucceededAt: string | null;
  lastRunAt: string | null;
  lastRunStatus: string | null;
  lastError: string | null;
};

export type Competition = { id: string; source: SourceCode; name: string; season: string | null };

export type PlayerProfile = {
  playerId: string;
  name: string;
  overall: PlayerStats;
  competitions: { competition: Competition; stats: PlayerStats }[];
};

export type Standing = {
  group: string;
  position: number;
  team: string;
  clubTeam: boolean;
  matches: number | null;
  won: number | null;
  lost: number | null;
  noResult: number | null;
  points: number | null;
  netRunRate: string | null;
};

// ---- Members and sign-in (backend identity module) ----

export type Role = 'player' | 'admin' | 'superuser';
export type MemberStatus = 'invited' | 'active' | 'deactivated';

export type Member = {
  id: string;
  email: string;
  displayName: string;
  phone: string | null;
  role: Role;
  status: MemberStatus;
  playerId: string | null;
  invitedAt: string | null;
  inviteSentAt: string | null;
  /** Why the last invite email couldn't be sent, if it failed. */
  inviteEmailError: string | null;
  lastSignInAt: string | null;
  /** Whether the signed-in member may change this member. */
  manageable: boolean;
  /** Only in the answer to an invite or resend: the link to send yourself, e.g. on WhatsApp. */
  inviteLink?: string | null;
};

/**
 * Either a session (token and member), or, for a member with two-step sign-in on, a short-lived
 * ticket to send back with the code from their authenticator app.
 */
export type SignedIn =
  | { token: string; member: Member; twoFactorTicket: null }
  | { token: null; member: null; twoFactorTicket: string };

export type PrivacyRequest = {
  id: string;
  memberId: string;
  memberName: string;
  reason: string | null;
  status: 'open' | 'completed' | 'declined';
  note: string | null;
  createdAt: string;
  handledAt: string | null;
};

export type NotificationSettings = {
  devices: number;
  topics: { topic: 'notices' | 'team' | 'fixture_changes'; label: string; enabled: boolean }[];
};

export type CalendarFeed = { active: boolean; url: string | null };

export type MembershipType = 'full' | 'student' | 'social' | 'guest';
export type MembershipStatus = 'active' | 'inactive' | 'guest' | 'alumni';

export type Season = { id: string; label: string; startsOn: string; endsOn: string; current: boolean; members: number };

export type Roster = {
  season: Season;
  members: {
    memberId: string;
    name: string;
    memberStatus: string;
    type: MembershipType | null;
    status: MembershipStatus | null;
    note: string | null;
  }[];
};

export type MyMembership = {
  season: string;
  startsOn: string;
  endsOn: string;
  current: boolean;
  type: MembershipType;
  status: MembershipStatus;
};

export type ReminderResult = { reminded: number; remindedRecently: number; nothingOwed: number; notActive: number };

export type PaymentReminder = {
  id: string;
  memberId: string;
  memberName: string;
  owedCents: number;
  overdueCents: number;
  emailStatus: 'sending' | 'sent' | 'failed';
  createdAt: string;
};

export type TwoFactorStatus = { enabled: boolean; required: boolean; adminLocked: boolean; recoveryCodesLeft: number };
export type Invitation = { email: string; displayName: string; clubName: string };

// ---- Finance (backend finance module). Amounts are whole cents. ----

export type ChargeStatus = 'open' | 'part_paid' | 'paid' | 'waived' | 'void';
export type PaymentMethod = 'paynow' | 'bank' | 'cash' | 'other';
export type AdjustmentKind = 'void' | 'waiver' | 'credit' | 'refund' | 'reversal';

export type ChargeLine = {
  id: string;
  reference: string;
  description: string;
  amountCents: number;
  paidCents: number;
  writtenOffCents: number;
  outstandingCents: number;
  dueDate: string | null;
  status: ChargeStatus;
  overdue: boolean;
  createdAt: string;
};

export type PaymentLine = {
  id: string;
  reference: string;
  amountCents: number;
  method: PaymentMethod;
  receivedOn: string;
  externalRef: string | null;
  note: string | null;
  refundedCents: number;
  unallocatedCents: number;
  reversed: boolean;
  createdAt: string;
};

export type StatementEntry = {
  at: string;
  date: string;
  kind: 'charge' | 'payment' | AdjustmentKind;
  reference: string | null;
  description: string;
  /** Positive increases what the member owes; negative reduces it. */
  amountCents: number;
  balanceCents: number;
};

export type Statement = {
  memberId: string;
  displayName: string;
  /** Owed when positive, in credit when negative. Always calculated from the ledger. */
  balanceCents: number;
  owedCents: number;
  unusedCents: number;
  overdueCents: number;
  charges: ChargeLine[];
  payments: PaymentLine[];
  entries: StatementEntry[];
};

export type MemberBalance = {
  memberId: string;
  displayName: string;
  memberStatus: MemberStatus;
  balanceCents: number;
  owedCents: number;
  unusedCents: number;
  overdueCents: number;
  openCharges: number;
};

export type FinanceOverview = {
  owedCents: number;
  overdueCents: number;
  unusedCents: number;
  collectedCents: number;
  members: MemberBalance[];
};

export type FeedbackItem = {
  id: string;
  category: 'app' | 'club' | 'other';
  body: string;
  status: 'new' | 'read' | 'done';
  /** Null when sent anonymously. */
  from: string | null;
  createdAt: string;
};

// ---- Stats admin (backend stats module) ----

export type StatsKind = 'batting' | 'bowling' | 'fielding' | 'standings';

export type ImportPreview = {
  unchanged: boolean;
  rowCount: number;
  rows: { name: string; known: boolean; figures: Record<string, string | number | null> }[];
  newPlayers: string[];
  warnings: string[];
  errors: string[];
};

export type ImportResult = {
  status: 'IMPORTED' | 'UNCHANGED';
  kind: string;
  rowsApplied: number;
  playersCreated: number;
  newPlayers: string[];
  warnings: string[];
};

export type LinkResult = { playerId: string; player: string; source: SourceCode; sourceName: string; outcome: 'LINKED' | 'UNCHANGED'; rowsMoved: number };

// ---- Notices (backend comms module) ----

export type ReactionKey = 'like' | 'done' | 'cricket' | 'clap' | 'question';

export type Notice = {
  id: string;
  title: string;
  body: string;
  pinned: boolean;
  authorName: string;
  createdAt: string;
  editedAt: string | null;
  reactions: Partial<Record<ReactionKey, number>>;
  myReaction: ReactionKey | null;
  replyCount: number;
  unread: boolean;
  /** Admins only. */
  readCount: number | null;
  /** Admins only: how the email copy went, if one was asked for. */
  email: { status: 'sending' | 'sent' | 'failed'; sent: number | null; failed: number | null } | null;
};

export type NoticeReply = {
  id: string;
  authorName: string;
  mine: boolean;
  /** Null when hidden. */
  body: string | null;
  createdAt: string;
  hidden: boolean;
  hiddenReason: string | null;
};

export type NoticeWithReplies = { notice: Notice; replies: NoticeReply[] };

// ---- Fixtures (backend matches module) ----

export type AvailabilityStatus = 'yes' | 'maybe' | 'no';
export type SelectionRole = 'player' | 'captain' | 'wicketkeeper' | 'twelfth';
export type Outcome = 'won' | 'lost' | 'tied' | 'no_result';

export type Fixture = {
  id: string;
  competition: string;
  opponent: string;
  venue: string | null;
  venueNotes: string | null;
  mapUrl: string | null;
  startsAt: string;
  /** YYYY-MM-DD and HH:mm in the club's time zone. */
  date: string;
  time: string;
  homeAway: 'home' | 'away' | 'neutral' | null;
  status: 'scheduled' | 'completed' | 'cancelled';
  /** Still takes availability answers. */
  open: boolean;
  outcome: Outcome | null;
  hawksScore: string | null;
  opponentScore: string | null;
  resultNote: string | null;
  cancelReason: string | null;
  myAvailability: { status: AvailabilityStatus; note: string | null } | null;
  counts: { yes: number; maybe: number; no: number; noAnswer: number };
  selectionPublished: boolean;
  mySelection: SelectionRole | null;
};

export type SquadMember = { memberId: string; name: string; status: AvailabilityStatus | null; note: string | null };
export type SelectedPlayer = { memberId: string; name: string; role: SelectionRole };
export type FixtureDetail = { fixture: Fixture; squad: SquadMember[]; selection: SelectedPlayer[] };

export type FixtureInput = {
  competition: string;
  opponent: string;
  venue?: string;
  venueNotes?: string;
  mapUrl?: string;
  date: string;
  time: string;
  homeAway?: 'home' | 'away' | 'neutral';
};

/**
 * A new random key for one submitted form. Sending the same key again (double tap, retry
 * after a timeout) makes the server return the first result instead of doing it twice.
 */
export function newRequestKey(): string {
  const c = globalThis.crypto as { randomUUID?: () => string } | undefined;
  if (c?.randomUUID) {
    return c.randomUUID();
  }
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}-${Math.random().toString(36).slice(2)}`;
}

/** An error the UI can show as-is: the server's own message when it sent one. */
export class ApiError extends Error {
  constructor(message: string, readonly status?: number) {
    super(message);
  }
}

let authToken: string | null = null;
let onUnauthorized: (() => void) | null = null;

/** Set by the auth provider; every request then carries the session token. */
export function setAuthToken(token: string | null) {
  authToken = token;
}

/** Called when the server says the session is no longer valid (expired, revoked, deactivated). */
export function setUnauthorizedHandler(handler: (() => void) | null) {
  onUnauthorized = handler;
}

async function request<T>(
  method: string,
  path: string,
  body?: unknown,
  text?: boolean,
  accept = 'application/json',
): Promise<T> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  const headers: Record<string, string> = { Accept: accept };
  if (body !== undefined) headers['Content-Type'] = text ? 'text/csv; charset=utf-8' : 'application/json';
  if (authToken) headers.Authorization = `Bearer ${authToken}`;
  try {
    const res = await fetch(API_URL + path, {
      method,
      headers,
      body: body === undefined ? undefined : text ? String(body) : JSON.stringify(body),
      signal: controller.signal,
    });
    if (!res.ok) {
      let detail: string | undefined;
      try {
        const problem = (await res.json()) as { detail?: string };
        detail = problem.detail;
      } catch {
        // no JSON body
      }
      if (res.status === 401 && authToken) {
        onUnauthorized?.();
        throw new ApiError('Your session has ended. Please sign in again.', 401);
      }
      throw new ApiError(detail ?? `The server answered ${res.status}.`, res.status);
    }
    if (res.status === 202 || res.status === 204) {
      return undefined as T;
    }
    return (accept === 'application/json' ? await res.json() : await res.text()) as T;
  } catch (e) {
    if (e instanceof ApiError) throw e;
    if (e instanceof Error && e.name === 'AbortError') {
      throw new ApiError('The server took too long to answer.');
    }
    throw new ApiError(`Can't reach the club server at ${API_URL}.`);
  } finally {
    clearTimeout(timer);
  }
}

const get = <T>(path: string) => request<T>('GET', path);
const enc = encodeURIComponent;

export const api = {
  players: (source: SourceCode | 'all') => get<PlayerStats[]>(`/api/stats/players?source=${source}`),
  player: (id: string) => get<PlayerProfile>(`/api/stats/players/${enc(id)}`),
  sources: () => get<SourceStatus[]>('/api/stats/sources'),
  statCorrections: (playerId: string) => get<StatCorrection[]>(`/api/admin/stats/corrections?playerId=${enc(playerId)}`),
  correctStat: (c: { playerId: string; competitionId: string; field: string; value: number; reason: string }) =>
    request<StatCorrection>('POST', '/api/admin/stats/corrections', c),
  withdrawCorrection: (id: string) => request<StatCorrection>('POST', `/api/admin/stats/corrections/${enc(id)}/withdraw`),
  competitions: () => get<Competition[]>('/api/stats/competitions'),
  standings: (competitionId: string) => get<Standing[]>(`/api/stats/competitions/${competitionId}/standings`),

  signIn: (email: string, password: string) => request<SignedIn>('POST', '/api/auth/sign-in', { email, password }),
  signOut: () => request<void>('POST', '/api/auth/sign-out'),
  completeSignIn: (ticket: string, code: string) => request<SignedIn>('POST', '/api/auth/sign-in/two-factor', { ticket, code }),
  myData: () => get<Record<string, unknown>>('/api/me/data'),
  myPrivacyRequests: () => get<PrivacyRequest[]>('/api/me/privacy-requests'),
  requestErasure: (reason: string) => request<PrivacyRequest>('POST', '/api/me/privacy-requests', { reason }),
  privacyRequests: (status?: PrivacyRequest['status']) =>
    get<PrivacyRequest[]>(`/api/admin/privacy-requests${status ? `?status=${status}` : ''}`),
  completePrivacyRequest: (id: string, note: string) =>
    request<PrivacyRequest>('POST', `/api/admin/privacy-requests/${enc(id)}/complete`, { note }),
  declinePrivacyRequest: (id: string, note: string) =>
    request<PrivacyRequest>('POST', `/api/admin/privacy-requests/${enc(id)}/decline`, { note }),
  registerDevice: (token: string, platform: 'ios' | 'android') =>
    request<void>('POST', '/api/me/devices', { token, platform }),
  unregisterDevice: (token: string) => request<void>('DELETE', '/api/me/devices', { token }),
  notificationSettings: () => get<NotificationSettings>('/api/me/notifications'),
  updateNotificationSettings: (changes: Record<string, boolean>) =>
    request<NotificationSettings>('PUT', '/api/me/notifications', changes),
  calendar: () => get<CalendarFeed>('/api/me/calendar'),
  createCalendar: () => request<CalendarFeed>('POST', '/api/me/calendar'),
  turnOffCalendar: () => request<void>('DELETE', '/api/me/calendar'),
  myMemberships: () => get<MyMembership[]>('/api/me/memberships'),
  seasons: () => get<Season[]>('/api/admin/seasons'),
  createSeason: (s: { label: string; startsOn: string; endsOn: string }) => request<Season>('POST', '/api/admin/seasons', s),
  roster: (seasonId: string) => get<Roster>(`/api/admin/seasons/${enc(seasonId)}/memberships`),
  setMembership: (seasonId: string, memberId: string, m: { type: MembershipType; status: MembershipStatus; note?: string }) =>
    request<Roster>('PUT', `/api/admin/seasons/${enc(seasonId)}/memberships/${enc(memberId)}`, m),
  removeMembership: (seasonId: string, memberId: string) =>
    request<Roster>('DELETE', `/api/admin/seasons/${enc(seasonId)}/memberships/${enc(memberId)}`),
  twoFactor: () => get<TwoFactorStatus>('/api/me/two-factor'),
  setUpTwoFactor: () => request<{ secret: string; uri: string }>('POST', '/api/me/two-factor/setup'),
  enableTwoFactor: (code: string) => request<{ codes: string[] }>('POST', '/api/me/two-factor/enable', { code }),
  disableTwoFactor: (code: string) => request<void>('POST', '/api/me/two-factor/disable', { code }),
  resetTwoFactor: (id: string) => request<Member>('POST', `/api/admin/members/${enc(id)}/reset-two-factor`),
  invitation: (token: string) => get<Invitation>(`/api/auth/invitations/${enc(token)}`),
  acceptInvite: (token: string, password: string) =>
    request<SignedIn>('POST', `/api/auth/invitations/${enc(token)}/accept`, { password }),
  requestPasswordReset: (email: string) => request<void>('POST', '/api/auth/password-reset', { email }),
  resetPassword: (token: string, password: string) =>
    request<SignedIn>('POST', `/api/auth/password-reset/${enc(token)}`, { password }),

  me: () => get<Member>('/api/me'),
  updateMe: (changes: { displayName?: string; phone?: string }) => request<Member>('PATCH', '/api/me', changes),
  changePassword: (currentPassword: string, newPassword: string) =>
    request<void>('POST', '/api/me/password', { currentPassword, newPassword }),

  members: (status?: MemberStatus, q?: string) => {
    const params = new URLSearchParams();
    if (status) params.set('status', status);
    if (q && q.trim()) params.set('q', q.trim());
    const query = params.toString();
    return get<Member[]>(`/api/admin/members${query ? `?${query}` : ''}`);
  },
  member: (id: string) => get<Member>(`/api/admin/members/${enc(id)}`),
  invite: (invite: { email: string; displayName: string; phone?: string; role?: Role }) =>
    request<Member>('POST', '/api/admin/members', invite),
  updateMember: (id: string, changes: { email?: string; displayName?: string; phone?: string }) =>
    request<Member>('PATCH', `/api/admin/members/${enc(id)}`, changes),
  deactivate: (id: string) => request<Member>('POST', `/api/admin/members/${enc(id)}/deactivate`),
  reactivate: (id: string) => request<Member>('POST', `/api/admin/members/${enc(id)}/reactivate`),
  resendInvite: (id: string) => request<Member>('POST', `/api/admin/members/${enc(id)}/resend-invite`),
  changeRole: (id: string, role: Role) => request<Member>('PUT', `/api/admin/members/${enc(id)}/role`, { role }),

  notices: () => get<Notice[]>('/api/notices'),
  notice: (id: string) => get<NoticeWithReplies>(`/api/notices/${enc(id)}`),
  react: (id: string, reaction: ReactionKey | null) =>
    request<NoticeWithReplies>('PUT', `/api/notices/${enc(id)}/reaction`, { reaction }),
  reply: (id: string, body: string) => request<NoticeWithReplies>('POST', `/api/notices/${enc(id)}/replies`, { body }),
  hideReply: (id: string, replyId: string, reason?: string) =>
    request<NoticeWithReplies>('POST', `/api/notices/${enc(id)}/replies/${enc(replyId)}/hide`, { reason }),
  publishNotice: (notice: { title: string; body: string; pinned: boolean; emailMembers: boolean; requestKey: string }) =>
    request<Notice>('POST', '/api/admin/notices', notice),
  editNotice: (id: string, changes: { title?: string; body?: string; pinned?: boolean }) =>
    request<Notice>('PATCH', `/api/admin/notices/${enc(id)}`, changes),
  withdrawNotice: (id: string) => request<void>('POST', `/api/admin/notices/${enc(id)}/withdraw`),

  fixtures: () => get<Fixture[]>('/api/fixtures'),
  pastFixtures: () => get<Fixture[]>('/api/fixtures/past'),
  fixture: (id: string) => get<FixtureDetail>(`/api/fixtures/${enc(id)}`),
  answer: (id: string, status: AvailabilityStatus, note?: string) =>
    request<FixtureDetail>('PUT', `/api/fixtures/${enc(id)}/availability`, { status, note }),
  createFixture: (input: FixtureInput) => request<FixtureDetail>('POST', '/api/admin/fixtures', input),
  editFixture: (id: string, input: FixtureInput) => request<FixtureDetail>('PUT', `/api/admin/fixtures/${enc(id)}`, input),
  recordResult: (id: string, result: { outcome: Outcome; hawksScore?: string; opponentScore?: string; note?: string }) =>
    request<FixtureDetail>('PUT', `/api/admin/fixtures/${enc(id)}/result`, result),
  cancelFixture: (id: string, reason: string) =>
    request<FixtureDetail>('POST', `/api/admin/fixtures/${enc(id)}/cancel`, { reason }),
  selectTeam: (id: string, players: { memberId: string; role: SelectionRole }[], publish: boolean) =>
    request<FixtureDetail>('PUT', `/api/admin/fixtures/${enc(id)}/selection`, { players, publish }),

  /** A finance report as CSV text: 'balances' or 'ledger'. */
  financeReport: (report: 'balances' | 'ledger') =>
    request<string>('GET', `/api/admin/finance/reports/${report}.csv`, undefined, false, 'text/csv'),
  sendFeedback: (f: { category: 'app' | 'club' | 'other'; body: string; anonymous: boolean }) =>
    request<void>('POST', '/api/feedback', f),
  feedback: (status?: 'new' | 'read' | 'done') => get<FeedbackItem[]>(`/api/admin/feedback${status ? `?status=${status}` : ''}`),
  setFeedbackStatus: (id: string, status: 'new' | 'read' | 'done') =>
    request<void>('PUT', `/api/admin/feedback/${enc(id)}/status`, { status }),
  createCompetition: (c: { source: SourceCode; name: string; season?: string }) =>
    request<{ id: string }>('POST', '/api/admin/stats/competitions', c),
  previewImport: (competitionId: string, kind: StatsKind, content: string) =>
    request<ImportPreview>('POST', `/api/admin/stats/competitions/${enc(competitionId)}/imports/${kind}/preview`, content, true),
  importTable: (competitionId: string, kind: StatsKind, content: string, options: { group?: string; origin?: string }) => {
    const params = new URLSearchParams({ capturedOn: new Date().toISOString().slice(0, 10) });
    if (options.group) params.set('group', options.group);
    if (options.origin) params.set('origin', options.origin);
    return request<ImportResult>('POST', `/api/admin/stats/competitions/${enc(competitionId)}/imports/${kind}?${params}`, content, true);
  },
  linkPlayer: (player: string, source: SourceCode, sourceName: string) =>
    request<LinkResult>('POST', '/api/admin/stats/player-links', { player, source, sourceName }),

  myStatement: () => get<Statement>('/api/me/statement'),
  sendReminders: (memberIds?: string[]) =>
    request<ReminderResult>('POST', '/api/admin/finance/reminders', { memberIds: memberIds ?? [] }),
  reminders: () => get<PaymentReminder[]>('/api/admin/finance/reminders'),
  financeOverview: () => get<FinanceOverview>('/api/admin/finance/overview'),
  memberStatement: (memberId: string) => get<Statement>(`/api/admin/finance/members/${enc(memberId)}/statement`),
  raiseCharges: (charges: {
    memberIds?: string[];
    everyone?: boolean;
    description: string;
    amountCents: number;
    dueDate?: string;
    requestKey: string;
  }) => request<{ batchId: string; count: number }>('POST', '/api/admin/finance/charges', charges),
  recordPayment: (payment: {
    memberId: string;
    amountCents: number;
    method: PaymentMethod;
    receivedOn?: string;
    externalRef?: string;
    note?: string;
    chargeId?: string;
    requestKey: string;
  }) => request<Statement>('POST', '/api/admin/finance/payments', payment),
  adjust: (adjustment: {
    kind: AdjustmentKind;
    chargeId?: string;
    paymentId?: string;
    memberId?: string;
    amountCents?: number;
    reason: string;
    requestKey: string;
  }) => request<Statement>('POST', '/api/admin/finance/adjustments', adjustment),
};
