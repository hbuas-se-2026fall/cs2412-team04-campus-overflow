export type Role = 'STUDENT' | 'TA' | 'TEACHER' | 'ADMIN' | 'AI';

/** 课程（发布语言 CourseView）。myRole 为 null 表示尚未加入该课程。 */
export interface Course {
  id: number;
  code: string;
  name: string;
  term: string;
  teacherId: number;
  teacherName: string;
  myRole: string | null;
}

export type CourseRole = 'STUDENT' | 'TA' | 'TEACHER';

/** 课程成员（后端 CourseMemberView）：userId + 昵称 + 课程内角色 + 全局角色 */
export interface CourseMember {
  userId: number;
  displayName: string;
  role: CourseRole;
  /** 全局角色用于前端提前判断能否任命为课程 TA/TEACHER；旧接口可能缺省 */
  globalRole?: Role;
}

export interface Author {
  id: number;
  displayName: string;
  role: string;
  verified: boolean;
}
export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export interface Me {
  id: number;
  username: string;
  displayName: string;
  email: string;
  role: Role;
  verified: boolean;
  college?: string | null;
  className?: string | null;
  courses: { id: number; code: string; name: string; term: string; teacherName: string }[];
}

/** 管理员用户视图（后端 UserView）：学号/工号已脱敏。 */
/** 管理端审计日志条目（只读）。 */
export interface AuditEntry {
  id: number;
  createdAt: string;
  action: string;
  actorId: number | null;
  actorName: string | null;
  targetType: string | null;
  targetId: string | null;
  detail: string | null;
}

export interface AdminUser {
  id: number;
  maskedUsername: string;
  displayName: string;
  role: Role;
  verified: boolean;
  status: 'ACTIVE' | 'DISABLED';
  college?: string | null;
  className?: string | null;
  createdAt: string;
}

export interface QuestionSummary {
  id: number;
  title: string;
  excerpt: string;
  tags: string[];
  courseId?: number;
  author: Author;
  score: number;
  answerCount: number;
  viewCount: number;
  accepted: boolean;
  createdAt: string;
}

export interface Comment {
  id: number;
  author: Author;
  parentId?: number;
  body: string;
  createdAt: string;
}

export interface Answer {
  id: number;
  body: string;
  bodyHtml: string;
  author: Author;
  score: number;
  accepted: boolean;
  endorsedBy?: Author;
  myVote: number;
  canEdit: boolean;
  /** AI 助教生成的回答：展示标识，且不接受采纳/认证。 */
  aiGenerated?: boolean;
  createdAt: string;
  comments: Comment[];
}

export interface QuestionDetail {
  id: number;
  title: string;
  body: string;
  bodyHtml: string;
  tags: string[];
  course?: { id: number; code: string; name: string };
  author: Author;
  score: number;
  answerCount: number;
  viewCount: number;
  acceptedAnswerId?: number;
  myVote: number;
  createdAt: string;
  permissions: { canEdit: boolean; canDelete: boolean; canAccept: boolean; canManage: boolean };
  comments: Comment[];
  answers: Answer[];
}

/**
 * 搜索结果。搜索页不展示浏览数，后端 SearchResultView 也不需要 viewCount；
 * 保留可选字段以兼容未来后端补字段，渲染处始终按“有值才显示”处理。
 */
export interface SearchResult extends Omit<QuestionSummary, 'viewCount'> {
  bountyOpen: boolean;
  viewCount?: number;
}
export interface LeaderboardEntry {
  rank: number;
  userId: number;
  displayName: string;
  verified: boolean;
  score: number;
}
export interface Notification {
  id: number;
  type: string;
  title: string;
  link: string;
  read: boolean;
  createdAt: string;
}
export interface ReputationProfile {
  userId: number;
  displayName: string;
  reputation: number;
  /** 积分字段仅本人可见，他人查看时为 null（后端 ReputationProfileView 约定） */
  availablePoints?: number | null;
  frozenPoints?: number | null;
  badges: { code: string; name: string; description: string; awardedAt: string }[];
}

/** 声誉流水的一条（LedgerEntryView） */
export interface LedgerEntry {
  id: number;
  reason: string;
  reasonLabel: string;
  delta: number;
  refType: string;
  refId: number;
  createdAt: string;
}

/** 悬赏（BountyView）；status: OPEN / AWARDED / EXPIRED（后端不产生 CLOSED） */
export interface Bounty {
  id: number;
  questionId: number;
  sponsorId: number;
  sponsorName: string;
  points: number;
  status: string;
  createdAt: string;
  expiresAt: string;
  winnerId?: number | null;
  answerId?: number | null;
}

export type ReportTargetType = 'QUESTION' | 'ANSWER' | 'COMMENT';
export type ReportReason = 'SPAM' | 'ABUSE' | 'OFF_TOPIC' | 'OTHER';
export type ReportStatus = 'PENDING' | 'RESOLVED' | 'DISMISSED';
export type AiAdviceStatus = 'PENDING' | 'READY' | 'FAILED' | 'SKIPPED';
export type AiRiskLevel = 'LOW' | 'MEDIUM' | 'HIGH';
export type AiAdviceFeedback = 'NONE' | 'ACCEPTED' | 'OVERRIDDEN';
export type GuidanceStatus = 'NONE' | 'DRAFT' | 'APPROVED' | 'SENT' | 'INTERNAL';
export type AppealStatus = 'NONE' | 'PENDING' | 'UPHELD' | 'OVERTURNED';

export interface GuidanceView {
  status: GuidanceStatus;
  text: string | null;
  source: string | null;
  model: string | null;
  promptVersion: string | null;
  generatedAt: string | null;
  approvedBy: number | null;
  approvedByName: string | null;
  approvedAt: string | null;
  sentAt: string | null;
}

export interface AppealView {
  status: AppealStatus;
  reason: string | null;
  requestedAt: string | null;
  decidedBy: number | null;
  decidedByName: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
}

export interface AppealContextView {
  reportId: number;
  targetType: ReportTargetType;
  targetId: number;
  questionId: number;
  questionTitle: string;
  status: ReportStatus;
  reason: ReportReason;
  resolution: string | null;
  handledAt: string | null;
  contentExcerpt: string;
  contentChanged: boolean;
  currentContentExcerpt: string | null;
  guidance: GuidanceView | null;
  appeal: AppealView;
}

/** AI 建议只读视图，仅作管理员参考；不包含任何自动处理动作。 */
export interface AiAdviceView {
  status: AiAdviceStatus;
  suggestedReason: ReportReason | null;
  riskLevel: AiRiskLevel | null;
  confidence: number | null;
  summary: string | null;
  evidence: string | null;
  model: string | null;
  promptVersion: string | null;
  generatedAt: string | null;
  feedback: AiAdviceFeedback;
  feedbackBy: number | null;
  feedbackByName: string | null;
  feedbackAt: string | null;
  feedbackNote: string | null;
}

/** 管理端举报队列视图（后端 ReportView） */
export interface ReportPrecheck {
  alreadyPending: boolean;
  sameTargetPendingCount: number;
}

export interface ReportSelfCheck {
  available: boolean;
  cached: boolean;
  suggestedReason: ReportReason | null;
  riskLevel: AiRiskLevel | null;
  confidence: number | null;
  summary: string | null;
  evidence: string | null;
  model: string | null;
  promptVersion: string | null;
}

export interface ReportTopTarget {
  questionId: number;
  questionTitle: string;
  reportCount: number;
}

export interface ReportReasonStat {
  reason: string;
  total: number;
  resolved: number;
  dismissed: number;
}

export interface CourseReportReasonTrend {
  reason: ReportReason;
  total: number;
  pending: number;
  resolved: number;
  dismissed: number;
}

export interface CourseReportTrend {
  days: number;
  total: number;
  pending: number;
  resolved: number;
  dismissed: number;
  reasons: CourseReportReasonTrend[];
  topQuestions: { questionId: number; questionTitle: string; reportCount: number }[];
}

export interface CourseReportDraft {
  text: string;
  source: string;
  model: string;
}

export interface ReportCluster {
  reportCount: number;
  reportIds: number[];
  questionTitles: string[];
  reasons: ReportReason[];
  riskLevel: AiRiskLevel;
  keywords: string[];
}

export interface ReportStatsView {
  days: number;
  total: number;
  pending: number;
  resolved: number;
  dismissed: number;
  byReason: Record<string, number>;
  reasonStats: ReportReasonStat[];
  avgHandlingMinutes: number | null;
  aiReady: number;
  aiFailed: number;
  aiAccepted: number;
  aiOverridden: number;
  topTargets: ReportTopTarget[];
}

/** 管理员周报汇总（只读文本，管理员自行复制发布）。 */
export interface ReportWeeklyReport {
  days: number;
  text: string;
  source: string;
}

export interface ReportView {
  id: number;
  targetType: ReportTargetType;
  targetId: number;
  questionId: number;
  questionTitle: string;
  reporterId: number;
  reporterName: string;
  targetAuthorId: number;
  targetAuthorName: string;
  reason: ReportReason;
  detail: string | null;
  status: ReportStatus;
  createdAt: string;
  handledBy: number | null;
  handledByName: string | null;
  handledAt: string | null;
  resolution: string | null;
  contentExcerpt?: string | null;
  contentChanged?: boolean;
  currentContentExcerpt?: string | null;
  priorityScore?: number;
  sameTargetPendingCount?: number;
  recentReportCount?: number;
  riskSignals?: string[];
  aiAdvice?: AiAdviceView | null;
  guidance?: GuidanceView | null;
  appeal?: AppealView | null;
}

/** 管理端对账结果：声誉账户值 vs 账本求和（后端 ReconciliationService.Mismatch） */
export interface ReconcileMismatch {
  userId: number;
  accountReputation: number;
  ledgerSum: number;
}

/** 管理端对账结果：冻结积分 vs 未结悬赏总额（后端 ReconciliationService.PointsMismatch） */
export interface PointsMismatch {
  userId: number;
  frozenPoints: number;
  openBountyPoints: number;
}
