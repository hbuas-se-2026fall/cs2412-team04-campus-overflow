import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { errorMessage } from '../errors';
import type { AuditEntry, Page } from '../types';
import { AuditTable } from './AuditTable';

const RECENT_SIZE = 20;

/**
 * 管理员页的“最近审计”只读面板（模块 1）。
 * 复用 GET /v1/admin/audit?page=1&size=20；“查看全部”进入模块 2 的完整审计页。
 */
export function AdminAuditPanel() {
  const [data, setData] = useState<Page<AuditEntry> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api
      .adminAudit(1, RECENT_SIZE)
      .then(setData)
      .catch((e: unknown) => {
        setData(null);
        setError(errorMessage(e));
      })
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  return (
    <section className="admin-ops">
      <div className="page-head">
        <h3>最近审计</h3>
        <div className="audit-panel-actions">
          <Link to="/admin/audit">查看全部</Link>
          <button onClick={load} disabled={loading}>
            刷新
          </button>
        </div>
      </div>
      <p className="muted">只读展示最近 20 条审计记录，不修改任何数据。</p>

      {error && (
        <div>
          <p className="error">审计加载失败：{error}</p>
          <button onClick={load}>重试</button>
        </div>
      )}

      {!error && loading && <p className="muted">审计加载中…</p>}
      {!error && !loading && data?.items.length === 0 && <p className="muted">暂无审计记录。</p>}

      {!error && !loading && data && data.items.length > 0 && (
        <AuditTable items={data.items} />
      )}
    </section>
  );
}
