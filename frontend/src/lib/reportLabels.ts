import type { ReportReason } from '../types';

export const REPORT_REASON_LABELS: Record<ReportReason, string> = {
  SPAM: '垃圾广告',
  ABUSE: '辱骂攻击',
  OFF_TOPIC: '离题内容',
  OTHER: '其他',
};
