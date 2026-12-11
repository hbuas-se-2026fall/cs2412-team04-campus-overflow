import { ApiError } from './api';

/**
 * 业务错误码 → 中文提示。
 *
 * 原则：前端只做「码 → 文案」的映射，不判断角色、不猜测原因；
 * 码由后端 Problem Details 的 code 字段给出（见 docs/错误码.md）。
 */
const BY_CODE: Record<string, string> = {
  // Q&A
  'QA-1001': '标题长度不合法（10–150 字）',
  'QA-1002': '正文内容不合法（至少 20 字）',
  'QA-1004': '标签不能为空或格式不正确',
  'QA-1005': '每个问题需要 1–5 个标签',
  'QA-1015': '不能给自己的内容投票',
  'QA-1020': '该问题或回答已删除，不能再进行操作',
  'QA-1021': '不能采纳或认证自己的回答',
  'QA-1022': 'AI 助教回答不能投票、采纳或教师认证',
  'QA-1019': '举报处理动作不合法',
  'QA-1023': '举报说明或处理备注不能超过 500 字',
  'QA-1024': '举报对象不合法',
  'QA-2002': '该问题已经采纳过答案，不能重复采纳',
  'QA-2004': '你已经举报过该内容，正在等待处理',
  'QA-2005': '该举报已处理',
  'QA-3001': '只有提问者或课程教师/助教可以采纳回答',
  'QA-3006': '没有权限查看该课程的问题',
  'QA-3007': '只有课程成员可以参与该课程',
  'QA-4001': '问题不存在或已被删除',

  // Identity
  'ID-1004': '密码需为 8–64 位且同时包含字母与数字',
  'ID-1008': '学院长度不能超过 50 个字符',
  'ID-1009': '班级长度不能超过 50 个字符',
  'ID-2001': '学号/工号、昵称或邮箱已被使用',
  'ID-2005': '你已经加入过这门课程',
  'ID-3001': '只有管理员可以执行该操作',
  'ID-3002': '只有教师或管理员可以创建课程',
  'ID-3003': '只有课程教师或管理员可以调整成员角色',
  'ID-1013': '不能修改课程教师的角色',
  'ID-1014': '目标用户全局角色为学生，不能授予课程管理角色',
  'ID-1015': '课程教师不能直接降级；请先把另一名成员任命为课程教师',
  'ID-1016': 'AI 助教为系统内置账号，不能手工创建、改角色或禁用',
  'ID-4002': '课程不存在或已关闭',
  'ID-4003': '该用户不是课程成员',

  // Reputation
  'REP-1001': '问题已关闭或已采纳，不能发起悬赏',
  'REP-1002': '可用悬赏积分不足',
  'REP-1003': '悬赏积分需在 10–500 之间',
  'REP-1004': '悬赏期限需在 1–14 天之间',
  'REP-1007': '公开问题不能发起悬赏，请选择所属课程的问题',
  'REP-1005': '不能把悬赏发给自己',
  'REP-2001': '该悬赏已结束，无需再操作',
  'REP-2002': '该问题已有进行中的悬赏',
  'REP-3001': '只有课程管理者（教师/助教/管理员）可以发起悬赏',
  'REP-3002': '只能查看自己的声誉流水',

  // Discovery
  'DIS-1001': '每个关键词至少 2 个字符',
  'DIS-3001': '只能标记自己的通知为已读',
  'DIS-3002': '没有权限查看该课程的问题',
  'DIS-4001': '通知不存在',

  // 认证与平台
  'AUTH-401': '登录已过期，请重新登录',
  'AUTH-403-CSRF': '安全校验失败，请刷新页面后重试',
  'AUTH-429': '操作太频繁，请稍后再试',
  'SYS-409-CONCURRENT': '内容刚刚被其他人修改，请刷新后重试',
  'SYS-409-DUPLICATE': '重复提交，请勿连点',
};

/** 后端没给 code（或 code 未收录）时，退回到按 HTTP 状态给一句人话。 */
const BY_STATUS: Record<number, string> = {
  400: '请求参数有误，请检查后重试',
  401: '登录已过期，请重新登录',
  403: '你没有权限执行这个操作',
  404: '内容不存在或已被删除',
  409: '操作冲突，请刷新后重试',
  422: '操作不符合业务规则',
  429: '操作太频繁，请稍后再试',
  500: '服务器开小差了，请稍后重试',
};

/** 后端 message 可能是英文（如网关 HTML 错误、Spring 默认文案），中文界面不能直接透出。 */
function hasCjk(text: string): boolean {
  return /[\u4e00-\u9fa5]/.test(text);
}

export function errorMessage(e: unknown): string {
  if (e instanceof ApiError) {
    const byCode = BY_CODE[e.code];
    if (byCode) {
      // AUTH-401 既用于会话失效，也用于登录失败（错误密码/禁用账号）。
      // 后端给了具体中文原因时优先透出，避免错误密码也显示“登录已过期”。
      if (e.code === 'AUTH-401' && e.message !== '请先登录' && hasCjk(e.message)) {
        return e.message;
      }
      return byCode;
    }
    // 业务码没收录、但后端给了中文说明时，优先用后端那句（比「请求参数有误」更具体）；
    // 英文/为空才退回按状态码兜底，避免把英文原文透到界面上。
    if (hasCjk(e.message)) return e.message;
    const byStatus = BY_STATUS[e.status];
    if (byStatus) return byStatus;
    return '请求失败，请稍后重试';
  }
  if (e instanceof Error) {
    const msg = e.message || '';
    // fetch 失败在各浏览器/环境下的英文文案：Failed to fetch / NetworkError / Load failed …
    if (!msg || !hasCjk(msg)) return '网络异常，请检查网络后重试';
    return msg;
  }
  return '未知错误，请稍后重试';
}

/** 页面级状态判定：区分「不存在」与「无权限」，好让界面给出不同出口。 */
export function errorKind(e: unknown): 'notfound' | 'forbidden' | 'other' {
  if (e instanceof ApiError) {
    if (e.status === 404) return 'notfound';
    if (e.status === 403) return 'forbidden';
  }
  return 'other';
}
