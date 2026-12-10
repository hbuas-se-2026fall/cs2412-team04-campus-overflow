import { auditActionLabel } from '../lib/auditActions';
import type { AuditEntry } from '../types';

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

/** 审计表格：模块 1 的最近 20 条面板与模块 2 的完整审计页共用。 */
export function AuditTable({ items }: { items: AuditEntry[] }) {
  return (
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
          {items.map((entry) => (
            <tr key={entry.id}>
              <td>{timeLabel(entry.createdAt)}</td>
              <td title={entry.action}>{auditActionLabel(entry.action)}</td>
              <td>{actorLabel(entry)}</td>
              <td>{targetLabel(entry)}</td>
              <td>{entry.detail ?? '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
