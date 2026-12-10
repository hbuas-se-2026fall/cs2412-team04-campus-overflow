import { useEffect, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../api';
import { errorMessage } from '../errors';
import { PAGE_SIZE, safePage } from '../lib/paging';
import type { AuditEntry, Page } from '../types';
import { AuditTable } from './AuditTable';

/**
 * 审计查看模块 2：完整审计页。
 * 页码同步到 URL（?page=N），刷新/分享链接可复现；提供上一页/下一页、空态、错误重试与返回入口。
 */
export function AdminAuditPage() {
  const [params, setParams] = useSearchParams();
  const page = safePage(params.get('page'));
  const [data, setData] = useState<Page<AuditEntry> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  // 重试计数器：错误后点「重试」时即使页码没变也要重新请求
  const [reloadKey, setReloadKey] = useState(0);
  // 页码跳转输入框；页码变化（上一页/下一页/URL）后同步回显
  const [jump, setJump] = useState(String(page));

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    api
      .adminAudit(page, PAGE_SIZE)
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
  }, [page, reloadKey, params, setParams]);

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

      <p className="muted">只读查看全部审计记录，按时间倒序；每页 {PAGE_SIZE} 条。</p>

      {error && (
        <div>
          <p className="error">审计加载失败：{error}</p>
          <button onClick={() => setReloadKey((key) => key + 1)}>重试</button>
        </div>
      )}

      {!error && loading && <p className="muted">审计加载中…</p>}

      {!error && !loading && data && data.items.length === 0 && (
        <div className="empty">
          <p className="muted">暂无审计记录。</p>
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
