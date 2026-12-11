import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { errorMessage } from '../errors';
import { REPORT_REASON_LABELS } from '../lib/reportLabels';
import type {
  AiAdviceFeedback,
  AiAdviceView,
  Page,
  ReportStatus,
  ReportTargetType,
  ReportView,
} from '../types';

const PAGE_SIZE = 20;

const STATUS_LABELS: Record<ReportStatus, string> = {
  PENDING: '待处理',
  RESOLVED: '已处理',
  DISMISSED: '已驳回',
};

const TARGET_LABELS: Record<ReportTargetType, string> = {
  QUESTION: '问题',
  ANSWER: '回答',
  COMMENT: '评论',
};

const RISK_LABELS = {
  LOW: '低风险',
  MEDIUM: '中风险',
  HIGH: '高风险',
} as const;

const AI_STATUS_LABELS = {
  PENDING: 'AI 建议生成中…',
  FAILED: 'AI 建议暂不可用',
  SKIPPED: '无 AI 建议',
  READY: 'AI 建议（仅供参考）',
} as const;

const AI_FEEDBACK_LABELS = {
  NONE: '',
  ACCEPTED: '已采纳 AI 建议',
  OVERRIDDEN: '已推翻 AI 建议',
} as const;

type StatusFilter = ReportStatus | '';

const FILTERS: { value: StatusFilter; label: string }[] = [
  { value: 'PENDING', label: '待处理' },
  { value: 'RESOLVED', label: '已处理' },
  { value: 'DISMISSED', label: '已驳回' },
  { value: '', label: '全部' },
];

function when(value: string | null): string {
  return value ? new Date(value).toLocaleString('zh-CN') : '—';
}

/**
 * 管理端举报审核队列（举报审核中心第 2 批）。
 * 只展示后端审核结论；AI 初审建议留第 3 批，且只作为建议、不自动处理。
 */
export function AdminReportsPage() {
  const [status, setStatus] = useState<StatusFilter>('PENDING');
  const [page, setPage] = useState(1);
  const [data, setData] = useState<Page<ReportView> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [reloadKey, setReloadKey] = useState(0);
  const [selected, setSelected] = useState<ReportView | null>(null);
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState('');
  const [adviceBusy, setAdviceBusy] = useState(false);
  const [adviceError, setAdviceError] = useState('');

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    api
      .adminReports(page, PAGE_SIZE, status || undefined)
      .then((result) => {
        if (active) setData(result);
      })
      .catch((e: unknown) => {
        if (active) {
          setData(null);
          setError(errorMessage(e));
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [page, status, reloadKey]);

  const switchStatus = (next: StatusFilter) => {
    setStatus(next);
    setPage(1);
    setNotice('');
  };

  const handle = async (decision: 'RESOLVE' | 'DISMISS') => {
    if (!selected) return;
    setBusy(true);
    setActionError('');
    try {
      await api.handleReport(selected.id, decision, note);
      setNotice(
        decision === 'RESOLVE'
          ? `已处理举报 #${selected.id}，举报人会收到通知`
          : `已驳回举报 #${selected.id}`,
      );
      setSelected(null);
      setNote('');
      setReloadKey((key) => key + 1);
    } catch (e: unknown) {
      setActionError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const feedbackAdvice = async (feedback: AiAdviceFeedback) => {
    if (!selected?.aiAdvice) return;
    setAdviceBusy(true);
    setAdviceError('');
    try {
      await api.feedbackReportAdvice(selected.id, feedback);
      setNotice(feedback === 'ACCEPTED' ? '已采纳 AI 建议' : '已推翻 AI 建议');
      setSelected({
        ...selected,
        aiAdvice: {
          ...selected.aiAdvice,
          feedback,
          feedbackByName: '管理员',
          feedbackAt: new Date().toISOString(),
        },
      });
      setReloadKey((key) => key + 1);
    } catch (e: unknown) {
      setAdviceError(errorMessage(e));
    } finally {
      setAdviceBusy(false);
    }
  };

  const totalPages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;

  return (
    <div className="admin-page">
      <div className="page-head">
        <h1>举报审核</h1>
        <div className="actions">
          <Link to="/admin">返回用户管理</Link>
          <button onClick={() => setReloadKey((key) => key + 1)} disabled={loading}>
            刷新
          </button>
        </div>
      </div>

      <div className="tabs">
        {FILTERS.map((filter) => (
          <button
            key={filter.value || 'ALL'}
            className={status === filter.value ? 'active' : ''}
            onClick={() => switchStatus(filter.value)}
          >
            {filter.label}
          </button>
        ))}
      </div>

      {notice && <p className="ok">{notice}</p>}
      {actionError && <p className="error">操作失败：{actionError}</p>}

      {error && (
        <div>
          <p className="error">举报加载失败：{error}</p>
          <button onClick={() => setReloadKey((key) => key + 1)}>重试</button>
        </div>
      )}

      {!error && loading && <p className="muted">举报加载中…</p>}

      {!error && !loading && data && data.items.length === 0 && (
        <div className="empty">
          <p className="muted">{status === 'PENDING' ? '没有待处理举报。' : '没有符合条件的举报。'}</p>
        </div>
      )}

      {!error && !loading && data && data.items.length > 0 && (
        <>
          <div className="table-wrap">
            <table className="board admin-table report-table">
              <thead>
                <tr>
                  <th>时间</th>
                  <th>目标</th>
                  <th>举报人</th>
                  <th>被举报人</th>
                  <th>原因 / 说明</th>
                  <th>状态</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((report) => (
                  <tr key={report.id}>
                    <td>{when(report.createdAt)}</td>
                    <td>
                      <Link to={`/questions/${report.questionId}`}>{report.questionTitle}</Link>
                      <div className="muted">
                        {TARGET_LABELS[report.targetType]} #{report.targetId}
                      </div>
                      {report.aiAdvice && (
                        <div className={`ai-advice-mini ai-${report.aiAdvice.status.toLowerCase()}`}>
                          {report.aiAdvice.status === 'READY' &&
                          report.aiAdvice.suggestedReason &&
                          report.aiAdvice.riskLevel
                            ? `AI：${REPORT_REASON_LABELS[report.aiAdvice.suggestedReason]} · ${
                                RISK_LABELS[report.aiAdvice.riskLevel]
                              }`
                            : AI_STATUS_LABELS[report.aiAdvice.status]}
                        </div>
                      )}
                      {report.contentChanged && <div className="warn">被举报内容在举报后已修改</div>}
                      {(report.riskSignals?.length ?? 0) > 0 && (
                        <div className="risk-signals">
                          {report.riskSignals?.map((signal) => (
                            <span className="risk-signal" key={signal}>
                              {signal}
                            </span>
                          ))}
                        </div>
                      )}
                      {(report.priorityScore ?? 0) > 0 && (
                        <div className="muted">优先级 {report.priorityScore}</div>
                      )}
                    </td>
                    <td>{report.reporterName}</td>
                    <td>{report.targetAuthorName}</td>
                    <td>
                      {REPORT_REASON_LABELS[report.reason]}
                      {report.detail && <div className="muted report-detail">{report.detail}</div>}
                    </td>
                    <td>
                      {STATUS_LABELS[report.status]}
                      {report.handledByName && (
                        <div className="muted">
                          {report.handledByName} · {when(report.handledAt)}
                        </div>
                      )}
                      {report.resolution && <div className="muted">备注：{report.resolution}</div>}
                    </td>
                    <td>
                      {report.status === 'PENDING' ? (
                        <button
                          className="primary"
                          onClick={() => {
                            setSelected(report);
                            setNote('');
                            setActionError('');
                            setAdviceError('');
                          }}
                        >
                          处理
                        </button>
                      ) : (
                        <span className="muted">已结束</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="pager">
            <button disabled={page <= 1} onClick={() => setPage((p) => Math.max(1, p - 1))}>
              上一页
            </button>
            <span className="muted">
              第 {data.page} / {totalPages} 页，共 {data.total} 条
            </span>
            <button disabled={page >= totalPages} onClick={() => setPage((p) => p + 1)}>
              下一页
            </button>
          </div>
        </>
      )}

      {selected && (
        <div className="modal-backdrop" role="presentation" onClick={() => !busy && setSelected(null)}>
          <div
            className="modal"
            role="dialog"
            aria-modal="true"
            aria-label="处理举报"
            onClick={(event) => event.stopPropagation()}
          >
            <h2>处理举报 #{selected.id}</h2>
            <div className="report-target">
              <b>{selected.questionTitle}</b>
              <div className="muted">
                {TARGET_LABELS[selected.targetType]} #{selected.targetId} · 举报人 {selected.reporterName} ·
                被举报人 {selected.targetAuthorName}
              </div>
              <div>原因：{REPORT_REASON_LABELS[selected.reason]}</div>
              {selected.detail && <div>说明：{selected.detail}</div>}
              {selected.contentChanged && <div className="warn">被举报内容在举报后发生过修改。</div>}
              {selected.contentExcerpt && (
                <details className="report-snapshot">
                  <summary>举报时内容快照</summary>
                  <pre>{selected.contentExcerpt}</pre>
                </details>
              )}
              {selected.contentChanged && selected.currentContentExcerpt && (
                <details className="report-snapshot" open>
                  <summary>当前内容（举报后已修改）</summary>
                  <pre>{selected.currentContentExcerpt}</pre>
                </details>
              )}
            </div>
            <AiAdvicePanel
              advice={selected.aiAdvice}
              busy={adviceBusy}
              error={adviceError}
              onFeedback={(feedback) => void feedbackAdvice(feedback)}
            />
            <label>
              处理备注（可选，最多 500 字）
              <textarea
                aria-label="处理备注"
                rows={3}
                maxLength={500}
                value={note}
                onChange={(event) => setNote(event.target.value)}
                placeholder="例如：已核实为广告，已处理 / 不构成违规"
              />
            </label>
            {actionError && <p className="error">{actionError}</p>}
            <div className="modal-actions">
              <button type="button" onClick={() => setSelected(null)} disabled={busy}>
                取消
              </button>
              <button type="button" className="danger" onClick={() => void handle('DISMISS')} disabled={busy}>
                {busy ? '提交中…' : '驳回举报'}
              </button>
              <button
                type="button"
                className="primary"
                onClick={() => void handle('RESOLVE')}
                disabled={busy}
              >
                {busy ? '提交中…' : '标记已处理'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function AiAdvicePanel({
  advice,
  busy,
  error,
  onFeedback,
}: {
  advice: AiAdviceView | null | undefined;
  busy: boolean;
  error: string;
  onFeedback: (feedback: AiAdviceFeedback) => void;
}) {
  if (!advice) return null;
  return (
    <section className="ai-advice-panel">
      <div className="ai-advice-head">
        <b>AI 建议</b>
        <span className="muted">仅供参考，不会自动处理</span>
      </div>
      <p className={advice.status === 'READY' ? 'muted' : 'warn'}>{AI_STATUS_LABELS[advice.status]}</p>
      {advice.status === 'READY' && (
        <>
          <div className="ai-advice-meta">
            {advice.suggestedReason && <span>建议原因：{REPORT_REASON_LABELS[advice.suggestedReason]}</span>}
            {advice.riskLevel && (
              <span className={`risk risk-${advice.riskLevel.toLowerCase()}`}>
                {RISK_LABELS[advice.riskLevel]}
              </span>
            )}
            {advice.confidence != null && <span>置信度：{Math.round(advice.confidence * 100)}%</span>}
          </div>
          {advice.summary && <p className="ai-advice-summary">{advice.summary}</p>}
          {advice.evidence && <pre className="ai-advice-evidence">{advice.evidence}</pre>}
          <div className="muted ai-advice-model">
            {advice.model || '未知模型'}
            {advice.promptVersion ? ` · ${advice.promptVersion}` : ''}
          </div>
          {advice.feedback !== 'NONE' && <p className="ok">{AI_FEEDBACK_LABELS[advice.feedback]}</p>}
          <div className="modal-actions ai-advice-actions">
            <button type="button" onClick={() => onFeedback('OVERRIDDEN')} disabled={busy}>
              推翻建议
            </button>
            <button type="button" className="primary" onClick={() => onFeedback('ACCEPTED')} disabled={busy}>
              {busy ? '记录中…' : '采纳建议'}
            </button>
          </div>
        </>
      )}
      {error && <p className="error">AI 建议反馈失败：{error}</p>}
    </section>
  );
}
