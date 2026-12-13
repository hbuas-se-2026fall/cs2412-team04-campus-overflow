import { useState } from 'react';
import { api } from '../api';
import { errorMessage } from '../errors';
import { REPORT_REASON_LABELS } from '../lib/reportLabels';
import type { ReportPrecheck, ReportReason, ReportSelfCheck, ReportTargetType } from '../types';

const RISK_LABELS = { LOW: '低风险', MEDIUM: '中风险', HIGH: '高风险' } as const;

/**
 * 通用举报入口：问题/回答/评论复用。
 * 只负责提交举报；是否展示由调用方按登录状态控制。
 */
export function ReportButton({
  targetType,
  targetId,
  className = 'link',
  onSubmitted,
}: {
  targetType: ReportTargetType;
  targetId: number;
  className?: string;
  onSubmitted?: () => void;
}) {
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState<ReportReason>('SPAM');
  const [detail, setDetail] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const [precheck, setPrecheck] = useState<ReportPrecheck | null>(null);
  const [precheckBusy, setPrecheckBusy] = useState(false);
  const [precheckError, setPrecheckError] = useState('');
  const [selfCheck, setSelfCheck] = useState<ReportSelfCheck | null>(null);
  const [selfCheckBusy, setSelfCheckBusy] = useState(false);
  const [selfCheckError, setSelfCheckError] = useState('');

  const openDialog = () => {
    setReason('SPAM');
    setDetail('');
    setError('');
    setPrecheck(null);
    setPrecheckError('');
    setSelfCheck(null);
    setSelfCheckError('');
    setOpen(true);
    setPrecheckBusy(true);
    api
      .precheckReport(targetType, targetId)
      .then(setPrecheck)
      .catch((e: unknown) => setPrecheckError(errorMessage(e)))
      .finally(() => setPrecheckBusy(false));
  };

  const runSelfCheck = async () => {
    setSelfCheckBusy(true);
    setSelfCheckError('');
    try {
      setSelfCheck(await api.selfCheckReport(targetType, targetId));
    } catch (e: unknown) {
      setSelfCheckError(errorMessage(e));
    } finally {
      setSelfCheckBusy(false);
    }
  };

  const submit = async () => {
    setBusy(true);
    setError('');
    try {
      await api.createReport({
        targetType,
        targetId,
        reason,
        detail: detail.trim() || undefined,
      });
      setSubmitted(true);
      setOpen(false);
      onSubmitted?.();
    } catch (e: unknown) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <button
        type="button"
        className={className}
        onClick={openDialog}
        disabled={submitted}
        title={submitted ? '已提交举报' : '举报该内容'}
      >
        {submitted ? '已举报' : '举报'}
      </button>
      {open && (
        <div className="modal-backdrop" role="presentation" onClick={() => !busy && setOpen(false)}>
          <div
            className="modal"
            role="dialog"
            aria-modal="true"
            aria-label="举报内容"
            onClick={(event) => event.stopPropagation()}
          >
            <h2>举报内容</h2>
            <p className="muted">请选择原因并补充说明；管理员会人工审核，处理结果会通知你。</p>
            {precheckBusy && <p className="muted">正在检查重复举报…</p>}
            {precheck?.alreadyPending && <p className="warn">你已经举报过该内容，正在等待处理。</p>}
            {!precheck?.alreadyPending && (precheck?.sameTargetPendingCount ?? 0) > 1 && (
              <p className="muted">该内容还有其他 {precheck!.sameTargetPendingCount - 1} 条待处理举报。</p>
            )}
            {precheckError && <p className="muted">重复检查失败：{precheckError}</p>}
            <div className="inline-label">
              <button type="button" onClick={() => void runSelfCheck()} disabled={selfCheckBusy}>
                {selfCheckBusy ? 'AI 自检中…' : 'AI 自检（可选）'}
              </button>
              <span className="muted">只给参考，不会影响举报提交</span>
            </div>
            {selfCheckError && <p className="muted">自检失败：{selfCheckError}</p>}
            {selfCheck?.available && (
              <p className="muted">
                AI 参考：
                {selfCheck.suggestedReason ? REPORT_REASON_LABELS[selfCheck.suggestedReason] : '待判断'}
                {selfCheck.riskLevel ? ` · ${RISK_LABELS[selfCheck.riskLevel]}` : ''}
                {selfCheck.summary ? `；${selfCheck.summary}` : ''}
                {selfCheck.cached ? '（缓存）' : ''}
              </p>
            )}
            <label>
              原因
              <select
                aria-label="举报原因"
                value={reason}
                onChange={(event) => setReason(event.target.value as ReportReason)}
              >
                {(Object.keys(REPORT_REASON_LABELS) as ReportReason[]).map((value) => (
                  <option key={value} value={value}>
                    {REPORT_REASON_LABELS[value]}
                  </option>
                ))}
              </select>
            </label>
            <label>
              补充说明（可选，最多 500 字）
              <textarea
                aria-label="举报说明"
                rows={4}
                maxLength={500}
                value={detail}
                onChange={(event) => setDetail(event.target.value)}
                placeholder="例如：包含广告链接 / 人身攻击 / 与课程无关"
              />
            </label>
            {detail.trim().length > 0 && detail.trim().length < 10 && (
              <p className="muted">建议补充具体段落、链接或截图，方便管理员核实。</p>
            )}
            {error && <p className="error">举报失败：{error}</p>}
            <div className="modal-actions">
              <button type="button" onClick={() => setOpen(false)} disabled={busy}>
                取消
              </button>
              <button
                type="button"
                className="primary"
                onClick={() => void submit()}
                disabled={busy || precheck?.alreadyPending}
              >
                {busy ? '提交中…' : '提交举报'}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
