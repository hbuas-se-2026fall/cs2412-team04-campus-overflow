import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { errorMessage } from '../errors';
import { REPORT_REASON_LABELS } from '../lib/reportLabels';
import type {
  AiAdviceFeedback,
  AiAdviceView,
  Page,
  ReportCluster,
  ReportStatsView,
  ReportStatus,
  ReportTargetType,
  ReportView,
  ReportWeeklyReport,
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

const GUIDANCE_LABELS = {
  NONE: '',
  DRAFT: '整改建议草稿',
  APPROVED: '整改建议待发送',
  SENT: '整改建议已发送',
  INTERNAL: 'AI 维护单',
} as const;

const APPEAL_LABELS = {
  NONE: '',
  PENDING: '申诉待处理',
  UPHELD: '申诉已维持原结论',
  OVERTURNED: '申诉已推翻原结论',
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
  const [sort, setSort] = useState<'time' | 'priority'>('time');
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
  const [guidanceTarget, setGuidanceTarget] = useState<ReportView | null>(null);
  const [guidanceText, setGuidanceText] = useState('');
  const [guidanceBusy, setGuidanceBusy] = useState(false);
  const [guidanceError, setGuidanceError] = useState('');
  const [appealTarget, setAppealTarget] = useState<ReportView | null>(null);
  const [appealNote, setAppealNote] = useState('');
  const [appealBusy, setAppealBusy] = useState(false);
  const [appealError, setAppealError] = useState('');
  const [statsDays, setStatsDays] = useState(7);
  const [stats, setStats] = useState<ReportStatsView | null>(null);
  const [statsError, setStatsError] = useState('');
  const [backfillBusy, setBackfillBusy] = useState(false);
  const [backfillNotice, setBackfillNotice] = useState('');
  const [backfillError, setBackfillError] = useState('');
  const [clusters, setClusters] = useState<ReportCluster[] | null>(null);
  const [clusterBusy, setClusterBusy] = useState(false);
  const [clusterError, setClusterError] = useState('');
  const [weekly, setWeekly] = useState<ReportWeeklyReport | null>(null);
  const [weeklyBusy, setWeeklyBusy] = useState(false);
  const [weeklyError, setWeeklyError] = useState('');

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    api
      .adminReports(page, PAGE_SIZE, status || undefined, sort)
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
  }, [page, status, sort, reloadKey]);

  useEffect(() => {
    let active = true;
    setStatsError('');
    api
      .adminReportStats(statsDays)
      .then((result) => {
        if (active) setStats(result);
      })
      .catch((e: unknown) => {
        if (active) setStatsError(errorMessage(e));
      });
    return () => {
      active = false;
    };
  }, [statsDays, reloadKey]);

  const backfill = async () => {
    setBackfillBusy(true);
    setBackfillNotice('');
    setBackfillError('');
    try {
      const result = await api.backfillReportAdvice(30, 20);
      setBackfillNotice(`已排队 ${result.queued} 条历史举报补建议`);
    } catch (e: unknown) {
      setBackfillError(errorMessage(e));
    } finally {
      setBackfillBusy(false);
    }
  };

  const loadWeekly = async () => {
    setWeeklyBusy(true);
    setWeeklyError('');
    try {
      setWeekly(await api.adminReportWeekly(statsDays));
    } catch (e: unknown) {
      setWeeklyError(errorMessage(e));
    } finally {
      setWeeklyBusy(false);
    }
  };

  const loadClusters = async () => {
    setClusterBusy(true);
    setClusterError('');
    try {
      setClusters(await api.adminReportClusters(100));
    } catch (e: unknown) {
      setClusterError(errorMessage(e));
    } finally {
      setClusterBusy(false);
    }
  };

  const switchStatus = (next: StatusFilter) => {
    setStatus(next);
    if (next !== 'PENDING') setSort('time');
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

  const openGuidance = (report: ReportView) => {
    setGuidanceTarget(report);
    setGuidanceText(report.guidance?.text ?? '');
    setGuidanceError('');
  };

  const refreshGuidance = async (reportId: number) => {
    const context = await api.appealContext(reportId);
    setGuidanceText(context.guidance?.text ?? '');
    setReloadKey((key) => key + 1);
  };

  const generateGuidance = async () => {
    if (!guidanceTarget) return;
    setGuidanceBusy(true);
    setGuidanceError('');
    try {
      await api.generateReportGuidance(guidanceTarget.id);
      await refreshGuidance(guidanceTarget.id);
      setNotice(`已生成举报 #${guidanceTarget.id} 的整改建议草稿`);
    } catch (e: unknown) {
      setGuidanceError(errorMessage(e));
    } finally {
      setGuidanceBusy(false);
    }
  };

  const saveGuidance = async () => {
    if (!guidanceTarget) return;
    setGuidanceBusy(true);
    setGuidanceError('');
    try {
      await api.updateReportGuidance(guidanceTarget.id, guidanceText);
      setNotice(`已保存举报 #${guidanceTarget.id} 的整改建议草稿`);
      setReloadKey((key) => key + 1);
    } catch (e: unknown) {
      setGuidanceError(errorMessage(e));
    } finally {
      setGuidanceBusy(false);
    }
  };

  const sendGuidance = async () => {
    if (!guidanceTarget) return;
    setGuidanceBusy(true);
    setGuidanceError('');
    try {
      await api.sendReportGuidance(guidanceTarget.id, guidanceText);
      setNotice(`整改建议已发送给举报 #${guidanceTarget.id} 的被举报人`);
      setGuidanceTarget(null);
      setReloadKey((key) => key + 1);
    } catch (e: unknown) {
      setGuidanceError(errorMessage(e));
    } finally {
      setGuidanceBusy(false);
    }
  };

  const openAppeal = (report: ReportView) => {
    setAppealTarget(report);
    setAppealNote('');
    setAppealError('');
  };

  const decideAppeal = async (decision: 'UPHELD' | 'OVERTURNED') => {
    if (!appealTarget) return;
    setAppealBusy(true);
    setAppealError('');
    try {
      await api.handleReportAppeal(appealTarget.id, decision, appealNote);
      setNotice(
        decision === 'OVERTURNED'
          ? `已推翻举报 #${appealTarget.id} 的原结论`
          : `已维持举报 #${appealTarget.id} 的原结论`,
      );
      setAppealTarget(null);
      setReloadKey((key) => key + 1);
    } catch (e: unknown) {
      setAppealError(errorMessage(e));
    } finally {
      setAppealBusy(false);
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

      <section className="report-stats">
        <div className="report-stats-head">
          <h2>审核统计</h2>
          <div className="actions">
            <button onClick={() => void loadWeekly()} disabled={weeklyBusy}>
              {weeklyBusy ? '生成中…' : '生成周报'}
            </button>
            <button onClick={() => void loadClusters()} disabled={clusterBusy}>
              {clusterBusy ? '聚类中…' : '相似举报聚类'}
            </button>
            <button onClick={() => void backfill()} disabled={backfillBusy}>
              {backfillBusy ? '排队中…' : '补历史建议'}
            </button>
            <button className={statsDays === 7 ? 'active' : ''} onClick={() => setStatsDays(7)}>
              近 7 天
            </button>
            <button className={statsDays === 30 ? 'active' : ''} onClick={() => setStatsDays(30)}>
              近 30 天
            </button>
          </div>
        </div>
        {backfillNotice && <p className="ok">{backfillNotice}</p>}
        {backfillError && <p className="error">补建议失败：{backfillError}</p>}
        {clusterError && <p className="error">聚类失败：{clusterError}</p>}
        {weeklyError && <p className="error">周报生成失败：{weeklyError}</p>}
        {weekly && (
          <details className="weekly-report" open>
            <summary>管理员周报（近 {weekly.days} 天，只读汇总）</summary>
            <pre>{weekly.text}</pre>
          </details>
        )}
        {clusters && (
          <details className="cluster-panel" open>
            <summary>相似举报聚类（{clusters.length} 组）</summary>
            {clusters.length === 0 ? (
              <p className="muted">当前待处理举报中没有发现明显的相似组。</p>
            ) : (
              <ul>
                {clusters.map((cluster) => (
                  <li key={cluster.reportIds.join('-')}>
                    <b>{cluster.reportCount} 条</b> · {cluster.riskLevel} ·{' '}
                    {cluster.reasons.map((reason) => REPORT_REASON_LABELS[reason]).join('、')}
                    <div className="muted">{cluster.questionTitles.slice(0, 3).join(' / ')}</div>
                    {cluster.keywords.length > 0 && (
                      <div className="muted">关键词：{cluster.keywords.join('、')}</div>
                    )}
                  </li>
                ))}
              </ul>
            )}
          </details>
        )}
        {statsError && <p className="muted">统计加载失败：{statsError}</p>}
        {stats && (
          <>
            <div className="stats-grid">
              <div className="stat-card">
                <b>{stats.total}</b>
                <span>举报总数</span>
              </div>
              <div className="stat-card">
                <b>{stats.pending}</b>
                <span>待处理</span>
              </div>
              <div className="stat-card">
                <b>{stats.resolved}</b>
                <span>已处理</span>
              </div>
              <div className="stat-card">
                <b>{stats.dismissed}</b>
                <span>已驳回</span>
              </div>
              <div className="stat-card">
                <b>{stats.avgHandlingMinutes == null ? '—' : stats.avgHandlingMinutes.toFixed(1)}</b>
                <span>平均处理分钟</span>
              </div>
            </div>
            <div className="stats-detail">
              <span>
                AI 建议：成功 {stats.aiReady} / 失败 {stats.aiFailed}
              </span>
              <span>
                采纳 {stats.aiAccepted} / 推翻 {stats.aiOverridden}
              </span>
              {stats.reasonStats.map((item) => (
                <span key={item.reason}>
                  {REPORT_REASON_LABELS[item.reason as keyof typeof REPORT_REASON_LABELS] ?? item.reason}{' '}
                  {item.total}（处理 {item.resolved} / 驳回 {item.dismissed}）
                </span>
              ))}
            </div>
            {stats.topTargets.length > 0 && (
              <details>
                <summary>被举报最多的内容</summary>
                <ul>
                  {stats.topTargets.map((target) => (
                    <li key={target.questionId}>
                      <Link to={`/questions/${target.questionId}`}>{target.questionTitle}</Link> ·{' '}
                      {target.reportCount} 条
                    </li>
                  ))}
                </ul>
              </details>
            )}
          </>
        )}
      </section>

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

      {status === 'PENDING' && (
        <div className="sort-toggle">
          <span className="muted">排序：</span>
          <button className={sort === 'time' ? 'active' : ''} onClick={() => setSort('time')}>
            时间
          </button>
          <button className={sort === 'priority' ? 'active' : ''} onClick={() => setSort('priority')}>
            优先级
          </button>
        </div>
      )}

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
                      {report.guidance?.status && report.guidance.status !== 'NONE' && (
                        <div className="muted">{GUIDANCE_LABELS[report.guidance.status]}</div>
                      )}
                      {report.appeal?.status && report.appeal.status !== 'NONE' && (
                        <div className="muted">{APPEAL_LABELS[report.appeal.status]}</div>
                      )}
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
                        <div className="admin-actions">
                          {report.status === 'RESOLVED' && (
                            <button onClick={() => openGuidance(report)}>
                              {report.guidance?.status === 'INTERNAL' ? 'AI 维护单' : '整改建议'}
                            </button>
                          )}
                          {report.appeal?.status === 'PENDING' && (
                            <button onClick={() => openAppeal(report)}>处理申诉</button>
                          )}
                          <span className="muted">已结束</span>
                        </div>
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

      {guidanceTarget && (
        <div
          className="modal-backdrop"
          role="presentation"
          onClick={() => !guidanceBusy && setGuidanceTarget(null)}
        >
          <div
            className="modal"
            role="dialog"
            aria-modal="true"
            aria-label="整改建议"
            onClick={(event) => event.stopPropagation()}
          >
            <h2>整改建议 #{guidanceTarget.id}</h2>
            <div className="report-target">
              <b>{guidanceTarget.questionTitle}</b>
              <div className="muted">
                {TARGET_LABELS[guidanceTarget.targetType]} #{guidanceTarget.targetId} · 被举报人{' '}
                {guidanceTarget.targetAuthorName}
              </div>
              {guidanceTarget.guidance?.status === 'INTERNAL' && (
                <p className="warn">这是 AI 回答维护单，不会发送给普通用户。</p>
              )}
              {guidanceTarget.guidance?.status === 'SENT' && <p className="ok">整改建议已发送给被举报人。</p>}
            </div>
            <label>
              建议内容
              <textarea
                aria-label="整改建议内容"
                rows={5}
                maxLength={1000}
                value={guidanceText}
                onChange={(event) => setGuidanceText(event.target.value)}
                placeholder="说明可能的问题和修改建议；只会在管理员确认后发送"
              />
            </label>
            {guidanceError && <p className="error">{guidanceError}</p>}
            <div className="modal-actions">
              <button type="button" onClick={() => setGuidanceTarget(null)} disabled={guidanceBusy}>
                关闭
              </button>
              {guidanceTarget.guidance?.status !== 'SENT' && (
                <>
                  <button type="button" onClick={() => void generateGuidance()} disabled={guidanceBusy}>
                    {guidanceBusy ? '处理中…' : '生成草稿'}
                  </button>
                  <button type="button" onClick={() => void saveGuidance()} disabled={guidanceBusy}>
                    保存草稿
                  </button>
                  {guidanceTarget.guidance?.status !== 'INTERNAL' &&
                    guidanceTarget.targetAuthorId !== -100 && (
                      <button
                        type="button"
                        className="primary"
                        onClick={() => void sendGuidance()}
                        disabled={guidanceBusy || !guidanceText.trim()}
                      >
                        发送给被举报人
                      </button>
                    )}
                </>
              )}
            </div>
          </div>
        </div>
      )}

      {appealTarget && (
        <div
          className="modal-backdrop"
          role="presentation"
          onClick={() => !appealBusy && setAppealTarget(null)}
        >
          <div
            className="modal"
            role="dialog"
            aria-modal="true"
            aria-label="处理申诉"
            onClick={(event) => event.stopPropagation()}
          >
            <h2>处理申诉 #{appealTarget.id}</h2>
            <div className="report-target">
              <b>{appealTarget.questionTitle}</b>
              <div className="muted">
                被举报人 {appealTarget.targetAuthorName} · 原处理：{STATUS_LABELS[appealTarget.status]}
              </div>
              <div>申诉理由：{appealTarget.appeal?.reason || '—'}</div>
              {appealTarget.contentChanged && (
                <div className="warn">内容在举报后已修改，可结合当前内容判断是否属于误判。</div>
              )}
            </div>
            <label>
              处理备注（可选）
              <textarea
                aria-label="申诉处理备注"
                rows={3}
                maxLength={500}
                value={appealNote}
                onChange={(event) => setAppealNote(event.target.value)}
              />
            </label>
            {appealError && <p className="error">{appealError}</p>}
            <div className="modal-actions">
              <button type="button" onClick={() => setAppealTarget(null)} disabled={appealBusy}>
                取消
              </button>
              <button type="button" onClick={() => void decideAppeal('UPHELD')} disabled={appealBusy}>
                维持原结论
              </button>
              <button
                type="button"
                className="primary"
                onClick={() => void decideAppeal('OVERTURNED')}
                disabled={appealBusy}
              >
                推翻原结论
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
