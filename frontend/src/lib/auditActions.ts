/** 审计动作码 → 中文名。新增后端 audit.record(...) 时同步补这里。 */
export const AUDIT_ACTIONS = [
  { code: 'LOGIN_SUCCESS', label: '登录成功' },
  { code: 'LOGIN_FAILURE', label: '登录失败' },
  { code: 'USER_REGISTERED', label: '用户注册' },
  { code: 'USER_VERIFIED', label: '用户认证' },
  { code: 'STAFF_CREATED', label: '创建教职工' },
  { code: 'ROLE_CHANGED', label: '修改全局角色' },
  { code: 'DISABLE_USER', label: '禁用账号' },
  { code: 'REPORT_CREATED', label: '提交举报' },
  { code: 'REPORT_RESOLVED', label: '处理举报' },
  { code: 'REPORT_DISMISSED', label: '驳回举报' },
  { code: 'AI_ADVICE_GENERATED', label: '生成 AI 建议' },
  { code: 'AI_ADVICE_FAILED', label: 'AI 建议失败' },
  { code: 'AI_ADVICE_ACCEPTED', label: '采纳 AI 建议' },
  { code: 'AI_ADVICE_OVERRIDDEN', label: '推翻 AI 建议' },
  { code: 'AI_ADVICE_BACKFILL_QUEUED', label: '排队补 AI 建议' },
  { code: 'GUIDANCE_GENERATED', label: '生成整改建议' },
  { code: 'GUIDANCE_DRAFTED', label: '编辑整改建议' },
  { code: 'GUIDANCE_SENT', label: '发送整改建议' },
  { code: 'REPORT_APPEALED', label: '提交举报申诉' },
  { code: 'APPEAL_UPHELD', label: '维持申诉原结论' },
  { code: 'APPEAL_OVERTURNED', label: '推翻申诉原结论' },
  { code: 'COURSE_ROLE_ASSIGNED', label: '课程角色任命' },
  { code: 'COURSE_TEACHER_TRANSFERRED', label: '课程教师改派' },
  { code: 'COURSE_MEMBER_REMOVED', label: '移除课程成员' },
  { code: 'QUESTION_POSTED', label: '发布问题' },
  { code: 'QUESTION_EDITED', label: '编辑问题' },
  { code: 'QUESTION_DELETED', label: '删除问题' },
  { code: 'ANSWER_ACCEPTED', label: '采纳回答' },
  { code: 'ANSWER_DELETED', label: '删除回答' },
  { code: 'BOUNTY_OPEN', label: '发起悬赏' },
  { code: 'BOUNTY_AWARD', label: '悬赏结算' },
  { code: 'BOUNTY_CLOSE', label: '关闭悬赏' },
] as const;

const LABELS: Record<string, string> = Object.fromEntries(
  AUDIT_ACTIONS.map(({ code, label }) => [code, label]),
);

/** 未知动作保留原始码，避免新动作在界面上变成空白。 */
export function auditActionLabel(code: string): string {
  return LABELS[code] ?? code;
}
