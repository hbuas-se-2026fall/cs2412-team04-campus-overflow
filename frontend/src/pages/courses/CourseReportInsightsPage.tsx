import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api';
import { errorMessage } from '../../errors';
import { REPORT_REASON_LABELS } from '../../lib/reportLabels';
import type { CourseReportDraft, CourseReportTrend } from '../../types';

/** 课程教师/助教匿名举报趋势与 FAQ/公告草稿；不展示举报人或举报原文。 */
export function CourseReportInsightsPage() {
  const { id } = useParams();
  const courseId = Number(id);
  const [days, setDays] = useState(30);
  const [trend, setTrend] = useState<CourseReportTrend | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [draft, setDraft] = useState<CourseReportDraft | null>(null);
  const [draftBusy, setDraftBusy] = useState(false);
  const [draftError, setDraftError] = useState('');

  useEffect(() => {
    if (!Number.isFinite(courseId) || courseId <= 0) {
      setError('课程编号不合法');
      setLoading(false);
      return;
    }
    let active = true;
    setLoading(true);
    setError('');
    api
      .courseReportTrends(courseId, days)
      .then((value) => {
        if (active) setTrend(value);
      })
      .catch((e: unknown) => {
        if (active) setError(errorMessage(e));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [courseId, days]);

  const generateDraft = async () => {
    setDraftBusy(true);
    setDraftError('');
    try {
      setDraft(await api.courseReportFaqDraft(courseId, days));
    } catch (e: unknown) {
      setDraftError(errorMessage(e));
    } finally {
      setDraftBusy(false);
    }
  };

  return (
    <div className="admin-page">
      <div className="page-head">
        <h1>课程举报趋势</h1>
        <div className="actions">
          <Link to={`/courses/${courseId}/manage`}>返回成员管理</Link>
          <Link to="/courses">课程列表</Link>
        </div>
      </div>

      <div className="sort-toggle">
        <span className="muted">统计窗口：</span>
        <button className={days === 7 ? 'active' : ''} onClick={() => setDays(7)}>
          近 7 天
        </button>
        <button className={days === 30 ? 'active' : ''} onClick={() => setDays(30)}>
          近 30 天
        </button>
      </div>

      {loading && <p className="muted">加载中…</p>}
      {error && <p className="error">{error}</p>}

      {trend && !loading && (
        <>
          <div className="stats-grid">
            <div className="stat-card">
              <b>{trend.total}</b>
              <span>举报总数</span>
            </div>
            <div className="stat-card">
              <b>{trend.pending}</b>
              <span>待处理</span>
            </div>
            <div className="stat-card">
              <b>{trend.resolved}</b>
              <span>已处理</span>
            </div>
            <div className="stat-card">
              <b>{trend.dismissed}</b>
              <span>已驳回</span>
            </div>
          </div>

          <section className="admin-card">
            <h2>按原因</h2>
            {trend.reasons.length === 0 ? (
              <p className="muted">这段时间没有举报。</p>
            ) : (
              <ul>
                {trend.reasons.map((item) => (
                  <li key={item.reason}>
                    {REPORT_REASON_LABELS[item.reason]}：{item.total} 条（待处理 {item.pending} / 处理{' '}
                    {item.resolved} / 驳回 {item.dismissed}）
                  </li>
                ))}
              </ul>
            )}
          </section>

          {trend.topQuestions.length > 0 && (
            <section className="admin-card">
              <h2>被举报最多的问题</h2>
              <ul>
                {trend.topQuestions.map((item) => (
                  <li key={item.questionId}>
                    <Link to={`/questions/${item.questionId}`}>{item.questionTitle}</Link> ·{' '}
                    {item.reportCount} 条
                  </li>
                ))}
              </ul>
            </section>
          )}

          <section className="admin-card">
            <h2>FAQ / 公告草稿</h2>
            <p className="muted">
              只根据匿名统计生成，不包含举报人信息或举报原文；发布前请教师自行修改确认。
            </p>
            <button className="primary" onClick={() => void generateDraft()} disabled={draftBusy}>
              {draftBusy ? '生成中…' : '生成草稿'}
            </button>
            {draftError && <p className="error">{draftError}</p>}
            {draft && (
              <div className="ai-advice-panel">
                <div className="ai-advice-head">
                  <b>草稿</b>
                  <span className="muted">
                    {draft.source}
                    {draft.model ? ` · ${draft.model}` : ''}
                  </span>
                </div>
                <textarea aria-label="FAQ 公告草稿" rows={7} value={draft.text} readOnly />
              </div>
            )}
          </section>
        </>
      )}
    </div>
  );
}
