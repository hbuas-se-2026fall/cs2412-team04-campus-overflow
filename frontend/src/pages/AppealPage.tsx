import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api';
import { errorMessage } from '../errors';
import { REPORT_REASON_LABELS } from '../lib/reportLabels';
import type { AppealContextView, ReportTargetType } from '../types';

const TARGET_LABELS: Record<ReportTargetType, string> = {
  QUESTION: '问题',
  ANSWER: '回答',
  COMMENT: '评论',
};

function when(value: string | null): string {
  return value ? new Date(value).toLocaleString('zh-CN') : '—';
}

/** 被举报人整改/申诉页：只展示目标内容和处理结论，不展示举报人。 */
export function AppealPage() {
  const { reportId } = useParams();
  const id = Number(reportId);
  const [context, setContext] = useState<AppealContextView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState('');

  const load = () => {
    if (!Number.isFinite(id) || id <= 0) {
      setError('举报编号不合法');
      setLoading(false);
      return;
    }
    setLoading(true);
    setError('');
    api
      .appealContext(id)
      .then(setContext)
      .catch((e: unknown) => setError(errorMessage(e)))
      .finally(() => setLoading(false));
  };

  useEffect(load, [id]);

  const submit = async () => {
    if (!context) return;
    setBusy(true);
    setError('');
    try {
      await api.requestReportAppeal(context.reportId, reason);
      setNotice('申诉已提交，管理员会人工处理。');
      setReason('');
      load();
    } catch (e: unknown) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  if (loading) return <p className="muted">加载中…</p>;
  if (error && !context) {
    return (
      <div className="empty">
        <p className="error">{error}</p>
        <Link to="/">返回首页</Link>
      </div>
    );
  }
  if (!context) return null;

  const appeal = context.appeal;
  const canAppeal = context.status === 'RESOLVED' && appeal.status === 'NONE';

  return (
    <div className="admin-page">
      <div className="page-head">
        <h1>整改与申诉</h1>
        <Link to={`/questions/${context.questionId}`}>返回问题</Link>
      </div>

      <div className="admin-card">
        <h2>{context.questionTitle}</h2>
        <p className="muted">
          {TARGET_LABELS[context.targetType]} #{context.targetId} · 处理结论：{context.status} ·{' '}
          {when(context.handledAt)}
        </p>
        <p>举报原因：{REPORT_REASON_LABELS[context.reason]}</p>
        {context.resolution && <p>处理备注：{context.resolution}</p>}
        {context.contentChanged && (
          <p className="warn">你的内容在举报后发生过修改，管理员会结合当前内容复核。</p>
        )}
        {context.guidance && context.guidance.status === 'SENT' && (
          <section className="ai-advice-panel">
            <div className="ai-advice-head">
              <b>管理员整改建议</b>
              <span className="muted">请根据建议修改；如有异议可申诉</span>
            </div>
            <p>{context.guidance.text}</p>
            <p className="muted">
              {context.guidance.model || '人工建议'} · {when(context.guidance.sentAt)}
            </p>
          </section>
        )}
        {notice && <p className="ok">{notice}</p>}
        {error && <p className="error">{error}</p>}

        {canAppeal && (
          <section>
            <h3>我要申诉 / 修改后申请复核</h3>
            <p className="muted">请说明认为误判的理由；如果已修改内容，请一并说明。</p>
            <textarea
              aria-label="申诉理由"
              rows={5}
              maxLength={1000}
              value={reason}
              onChange={(event) => setReason(event.target.value)}
              placeholder="例如：已删除广告链接并补充了来源；或该内容属于正常课程讨论"
            />
            <div className="modal-actions">
              <button className="primary" onClick={() => void submit()} disabled={busy || !reason.trim()}>
                {busy ? '提交中…' : '提交申诉'}
              </button>
            </div>
          </section>
        )}

        {appeal.status === 'PENDING' && <p className="muted">申诉已提交，等待管理员处理。</p>}
        {appeal.status === 'UPHELD' && (
          <p className="warn">申诉已完成：维持原处理结论。{appeal.decisionNote}</p>
        )}
        {appeal.status === 'OVERTURNED' && (
          <p className="ok">申诉已完成：原处理结论已推翻。{appeal.decisionNote}</p>
        )}
      </div>
    </div>
  );
}
