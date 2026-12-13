import { useState } from 'react';
import { api } from '../api';
import { errorMessage } from '../errors';
import { confirmDestructive } from '../lib/confirm';
import type { PointsMismatch, ReconcileMismatch } from '../types';

/**
 * 运维面板：声誉对账 / 积分对账 / 排行榜重建。
 *
 * 三个接口后端都已存在（分工清单第 2 条：只缺前端入口）：
 *   GET  /v1/admin/reputation/reconciliation         → [{ userId, accountReputation, ledgerSum }]
 *   GET  /v1/admin/reputation/reconciliation/points  → [{ userId, frozenPoints, openBountyPoints }]
 *   POST /v1/admin/leaderboard/rebuild?days=200      → { replayed, days }
 * 访问控制由 SecurityConfig 的 `/api/v1/admin/**`（ADMIN）负责。
 */
export function AdminOpsPanel() {
  const [busy, setBusy] = useState<'' | 'rep' | 'points' | 'rebuild'>('');
  const [notice, setNotice] = useState('');
  const [error, setError] = useState('');
  const [repMismatch, setRepMismatch] = useState<ReconcileMismatch[] | null>(null);
  const [pointMismatch, setPointMismatch] = useState<PointsMismatch[] | null>(null);
  const [days, setDays] = useState('200');

  const run = async (kind: 'rep' | 'points' | 'rebuild') => {
    if (busy) return;
    setBusy(kind);
    setNotice('');
    setError('');
    try {
      if (kind === 'rep') {
        const list = await api.adminReconcile();
        setRepMismatch(list);
        setNotice(
          list.length === 0 ? '声誉对账通过：账户值与账本一致' : `声誉对账发现 ${list.length} 个不一致账户`,
        );
      } else if (kind === 'points') {
        const list = await api.adminReconcilePoints();
        setPointMismatch(list);
        setNotice(
          list.length === 0
            ? '积分对账通过：冻结积分与未结悬赏一致'
            : `积分对账发现 ${list.length} 个不一致账户`,
        );
      } else {
        // 评审 P2：`Number('') === 0`，输入框清空时会被当成「全量重建」静默执行。
        // 这里要求非空、非负整数；0（全量）必须显式二次确认。
        const raw = days.trim();
        if (raw === '') {
          setError('请填写重放天数（0 表示全量历史）');
          return;
        }
        const n = Number(raw);
        if (!Number.isInteger(n) || n < 0) {
          setError('重放天数需为 0 或正整数（0 表示全量历史）');
          return;
        }
        if (
          n === 0 &&
          !confirmDestructive('重放全量历史会清空并重建所有周期的排行榜，可能较慢，确定继续吗？')
        ) {
          return;
        }
        const r = await api.adminRebuildLeaderboard(n);
        setNotice(
          `排行榜已重建：重放 ${r.replayed} 条流水（窗口 ${r.days === 0 ? '全量' : r.days + ' 天'}）`,
        );
      }
    } catch (e: unknown) {
      setError(errorMessage(e));
    } finally {
      setBusy('');
    }
  };

  return (
    <section className="admin-ops">
      <h3>运维操作</h3>
      <p className="muted">
        对账只读、不改数据；重建会<b>先清空</b>对应周期的排行榜 key，再按声誉账本重放，属可恢复操作。
      </p>

      <div className="admin-actions">
        <button disabled={busy !== ''} onClick={() => void run('rep')}>
          {busy === 'rep' ? '对账中…' : '立即声誉对账'}
        </button>
        <button disabled={busy !== ''} onClick={() => void run('points')}>
          {busy === 'points' ? '对账中…' : '立即积分对账'}
        </button>
        <label className="inline-label">
          重放天数
          <input
            type="number"
            min={0}
            value={days}
            onChange={(e) => setDays(e.target.value)}
            style={{ width: 80 }}
          />
        </label>
        <button className="primary" disabled={busy !== ''} onClick={() => void run('rebuild')}>
          {busy === 'rebuild' ? '重建中…' : '重建排行榜'}
        </button>
      </div>

      {notice && <p className="ok">{notice}</p>}
      {error && <p className="error">{error}</p>}

      {repMismatch !== null && repMismatch.length > 0 && (
        <table className="board">
          <thead>
            <tr>
              <th>用户 ID</th>
              <th>账户声誉</th>
              <th>账本求和</th>
            </tr>
          </thead>
          <tbody>
            {repMismatch.map((m) => (
              <tr key={m.userId}>
                <td>{m.userId}</td>
                <td className="delta-down">{m.accountReputation}</td>
                <td>{m.ledgerSum}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {pointMismatch !== null && pointMismatch.length > 0 && (
        <table className="board">
          <thead>
            <tr>
              <th>用户 ID</th>
              <th>冻结积分</th>
              <th>未结悬赏总额</th>
            </tr>
          </thead>
          <tbody>
            {pointMismatch.map((m) => (
              <tr key={m.userId}>
                <td>{m.userId}</td>
                <td className="delta-down">{m.frozenPoints}</td>
                <td>{m.openBountyPoints}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
