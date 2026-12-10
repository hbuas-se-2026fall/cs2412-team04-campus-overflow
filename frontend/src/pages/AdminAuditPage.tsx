import { useEffect, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../api';
import { errorMessage } from '../errors';
import { AUDIT_ACTIONS } from '../lib/auditActions';
import { PAGE_SIZE, safePage } from '../lib/paging';
import type { AuditEntry, Page } from '../types';
import { AuditTable } from './AuditTable';

type AuditFilters = { action?: string; actor?: string; from?: string; to?: string };

/** datetime-local 的值按本地时区理解，提交给后端前转成 ISO Instant。 */
function toIso(value: string): string | undefined {
  if (!value) return undefined;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString();
}

/**
 * 审计查看模块 2/3：完整审计页。
 * 页码与 action/actor/时间筛选同步到 URL；刷新/分享链接可复现。
 */
export function AdminAuditPage() {
  const [params, setParams] = useSearchParams();
  const page = safePage(params.get('page'));
  const action = params.get('action') ?? '';
  const actor = params.get('actor') ?? '';
  const from = params.get('from') ?? '';
  const to = params.get('to') ?? '';

  const [data, setData] = useState<Page<AuditEntry> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  // 重试计数器：错误后点「重试」时即使页码没变也要重新请求
  const [reloadKey, setReloadKey] = useState(0);
  // 页码跳转输入框；页码变化（上一页/下一页/URL）后同步回显
  const [jump, setJump] = useState(String(page));
  // 筛选草稿：点「筛选」后才写入 URL，避免每敲一个字都发请求
  const [draftAction, setDraftAction] = useState(action);
  const [draftActor, setDraftActor] = useState(actor);
  const [draftFrom, setDraftFrom] = useState(from);
  const [draftTo, setDraftTo] = useState(to);

  useEffect(() => {
    setDraftAction(action);
    setDraftActor(actor);
    setDraftFrom(from);
    setDraftTo(to);
  }, [action, actor, from, to]);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');

    const filters: AuditFilters = {};
    if (action) filters.action = action;
    if (actor) filters.actor = actor;
    const fromIso = toIso(from);
    const toIsoValue = toIso(to);
    if (fromIso) filters.from = fromIso;
    if (toIsoValue) filters.to = toIsoValue;

    const request = Object.keys(filters).length
      ? api.adminAudit(page, PAGE_SIZE, filters)
      : api.adminAudit(page, PAGE_SIZE);
    request
      .then((result) => {
        if (!active) return;
        const totalPages = Math.max(1, Math.ceil(result.total / result.size));
        // URL 里的页码越界时收敛到最后一页，避免只看到空白页
        if (page > totalPages) {
          const next = new URLSearchParams(params);
          if (totalPages <= 1) next.delete('page');
          else next.set('page', String(totalPages));
          setParams(next, { replace: true });
          return;
        }
        setData(result);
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
  }, [page, reloadKey, params, setParams, action, actor, from, to]);

  useEffect(() => {
    setJump(String(page));
  }, [page]);

  const goTo = (next: number) => {
    const nextParams = new URLSearchParams(params);
    if (next <= 1) nextParams.delete('page');
    else nextParams.set('page', String(next));
    setParams(nextParams);
  };

  const totalPages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  const hasFilters = Boolean(action || actor || from || to);

  const jumpTo = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!jump.trim()) {
      setJump(String(page));
      return;
    }
    const target = Number(jump);
    if (!Number.isFinite(target)) {
      setJump(String(page));
      return;
    }
    const bounded = Math.min(Math.max(Math.floor(target), 1), totalPages);
    setJump(String(bounded));
    if (bounded !== page) goTo(bounded);
  };

  const applyFilters = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const next = new URLSearchParams();
    if (draftAction) next.set('action', draftAction);
    if (draftActor.trim()) next.set('actor', draftActor.trim());
    if (draftFrom) next.set('from', draftFrom);
    if (draftTo) next.set('to', draftTo);
    // 换筛选条件后回到第一页
    setParams(next);
  };

  const resetFilters = () => {
    setDraftAction('');
    setDraftActor('');
    setDraftFrom('');
    setDraftTo('');
    setParams(new URLSearchParams());
  };

  return (
    <div className="admin-page">
      <div className="page-head">
        <h1>审计日志</h1>
        <span className="muted">管理员操作</span>
      </div>

      <div className="actions">
        <Link to="/admin">返回用户管理</Link>
        <button onClick={() => setReloadKey((key) => key + 1)} disabled={loading}>
          刷新
        </button>
      </div>

      <p className="muted">
        只读查看全部审计记录，支持动作、操作人、时间筛选，按时间倒序；每页 {PAGE_SIZE} 条。
      </p>

      <form className="audit-filters" onSubmit={applyFilters}>
        <label>
          动作
          <select
            aria-label="动作筛选"
            value={draftAction}
            onChange={(event) => setDraftAction(event.target.value)}
          >
            <option value="">全部动作</option>
            {AUDIT_ACTIONS.map(({ code, label }) => (
              <option key={code} value={code}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label>
          操作人
          <input
            aria-label="操作人筛选"
            value={draftActor}
            onChange={(event) => setDraftActor(event.target.value)}
            placeholder="昵称或学号"
          />
        </label>
        <label>
          从
          <input
            aria-label="开始时间"
            type="datetime-local"
            value={draftFrom}
            onChange={(event) => setDraftFrom(event.target.value)}
          />
        </label>
        <label>
          到
          <input
            aria-label="结束时间"
            type="datetime-local"
            value={draftTo}
            onChange={(event) => setDraftTo(event.target.value)}
          />
        </label>
        <button type="submit">筛选</button>
        <button type="button" onClick={resetFilters}>
          重置
        </button>
      </form>

      {error && (
        <div>
          <p className="error">审计加载失败：{error}</p>
          <button onClick={() => setReloadKey((key) => key + 1)}>重试</button>
        </div>
      )}

      {!error && loading && <p className="muted">审计加载中…</p>}

      {!error && !loading && data && data.items.length === 0 && (
        <div className="empty">
          <p className="muted">{hasFilters ? '没有符合条件的审计记录。' : '暂无审计记录。'}</p>
        </div>
      )}

      {!error && !loading && data && data.items.length > 0 && (
        <>
          <p className="muted">共 {data.total} 条</p>
          <AuditTable items={data.items} />
          {totalPages > 1 && (
            <div className="pager">
              <button disabled={page <= 1} onClick={() => goTo(page - 1)}>
                上一页
              </button>
              <span className="muted">
                第 {page} / {totalPages} 页
              </span>
              <button disabled={page >= totalPages} onClick={() => goTo(page + 1)}>
                下一页
              </button>
              <form className="pager-jump" onSubmit={jumpTo} noValidate>
                <label htmlFor="audit-jump">跳到</label>
                <input
                  id="audit-jump"
                  aria-label="跳转页码"
                  type="number"
                  min={1}
                  max={totalPages}
                  value={jump}
                  onChange={(event) => setJump(event.target.value)}
                />
                <span className="muted">页</span>
                <button type="submit">跳转</button>
              </form>
            </div>
          )}
        </>
      )}
    </div>
  );
}
