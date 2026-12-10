import { useCallback, useEffect, useState } from 'react';
import { api } from '../api';
import { errorMessage } from '../errors';
import type { AuditEntry, Page } from '../types';

const RECENT_SIZE = 20;

function timeLabel(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN');
}

function actorLabel(entry: AuditEntry): string {
  if (entry.actorName && entry.actorId != null) return `${entry.actorName}（${entry.actorId}）`;
  if (entry.actorName) return entry.actorName;
  if (entry.actorId != null) return String(entry.actorId);
  return '—';
}

function targetLabel(entry: AuditEntry): string {
  if (!entry.targetType && !entry.targetId) return '—';
  return `${entry.targetType ?? '—'}${entry.targetId ? ` #${entry.targetId}` : ''}`;
}

/**
 * 管理员页的“最近审计”只读面板（方案 B/模块 1）。
 * 复用 GET /v1/admin/audit?page=1&size=20，后续完整审计页直接复用接口。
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
        <button onClick={load} disabled={loading}>
          刷新
        </button>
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
        <div className="table-wrap">
          <table className="board audit-table">
            <thead>
              <tr>
                <th>时间</th>
                <th>动作</th>
                <th>操作人</th>
                <th>目标</th>
                <th>详情</th>
              </tr>
            </thead>
            <tbody>
              {data.items.map((entry) => (
                <tr key={entry.id}>
                  <td>{timeLabel(entry.createdAt)}</td>
                  <td>
                    <code>{entry.action}</code>
                  </td>
                  <td>{actorLabel(entry)}</td>
                  <td>{targetLabel(entry)}</td>
                  <td>{entry.detail ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
