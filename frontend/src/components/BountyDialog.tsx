import { useEffect, useRef, useState } from 'react';
import { api, ApiError } from '../api';
import { errorMessage } from '../errors';
import type { Bounty } from '../types';

/**
 * 悬赏对话框：替换原来的 prompt()。
 *
 * - 表单：积分 10–500、天数 1–14，前端先校验，后端 422 再兜底
 * - 已有悬赏时展示倒计时（剩余时间），过期显示「已结束」，剩 1 小时内标红
 * - 定时器在卸载时清理，避免切页面后泄漏
 */
export function BountyDialog({
  questionId,
  courseId,
  accepted,
  canOpen,
  onChanged,
}: {
  questionId: number;
  /** 问题所属课程；公开问题（未挂课程）为 undefined，后端会拒 REP-1007 */
  courseId?: number;
  /** 问题是否已采纳答案；已采纳后不可再发起悬赏（后端 REP-1001） */
  accepted: boolean;
  /** 后端 permissions.canManage 为 true 时才允许发起（教师在课程内才能悬赏） */
  canOpen: boolean;
  onChanged?: () => void;
}) {
  const [bounty, setBounty] = useState<Bounty | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [open, setOpen] = useState(false);
  const [points, setPoints] = useState('50');
  const [days, setDays] = useState('7');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [now, setNow] = useState(() => Date.now());
  const timer = useRef<number | null>(null);

  const load = () => {
    setLoading(true);
    setLoadError('');
    api
      .bountyOf(questionId)
      .then(setBounty)
      .catch((e: unknown) => {
        setBounty(null);
        setLoadError(errorMessage(e));
      })
      .finally(() => setLoading(false));
  };

  // FE-02：采纳后问题状态变化，悬赏会被结算/关闭；把 accepted 纳入依赖，采纳后重载悬赏状态。
  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [questionId, accepted]);

  // 每秒刷新一次「当前时间」，驱动倒计时重新计算
  useEffect(() => {
    if (!bounty || bounty.status !== 'OPEN') return;
    timer.current = window.setInterval(() => setNow(Date.now()), 1000);
    return () => {
      if (timer.current !== null) {
        window.clearInterval(timer.current);
        timer.current = null;
      }
    };
  }, [bounty]);

  const submit = async () => {
    const p = Number(points);
    const d = Number(days);
    // 前端先拦一道，减少无意义的 422
    if (!Number.isFinite(p) || p < 10 || p > 500) {
      setError('悬赏积分需在 10–500 之间');
      return;
    }
    if (!Number.isFinite(d) || d < 1 || d > 14) {
      setError('悬赏期限需在 1–14 天之间');
      return;
    }
    setBusy(true);
    setError('');
    try {
      await api.bounty(questionId, p, d);
      setOpen(false);
      setNow(Date.now());
      load();
      onChanged?.();
    } catch (e) {
      setError(errorMessage(e));
      // 审计 2-7：409（REP-2001 已结束 / REP-2002 已有进行中的悬赏）说明本地状态已过期，
      // 只报错不刷新会让用户反复提交同一个必败请求，这里同步重拉一次悬赏状态。
      if (e instanceof ApiError && e.status === 409) {
        load();
        onChanged?.();
      }
    } finally {
      setBusy(false);
    }
  };

  if (loading) {
    return <p className="muted">悬赏信息加载中…</p>;
  }

  return (
    <div className="bounty-box">
      {/* 审计 2-11：加载失败时不能显示「该问题还没有悬赏」——那会把「不知道」说成「没有」，
          并会因为 bounty 为 null 而误展示「发起悬赏」入口。失败只给失败态 + 重试。 */}
      {loadError ? (
        <p className="error">
          悬赏信息加载失败：{loadError}
          <button className="link" onClick={load}>
            重试
          </button>
        </p>
      ) : bounty ? (
        <BountyStatus bounty={bounty} now={now} />
      ) : (
        <p className="muted">该问题还没有悬赏。</p>
      )}

      {/* FE-02：门控 = 可管理 + 必须是课程问题 + 未采纳 + 无进行中悬赏 + 悬赏状态已知。
          公开问题（无 courseId）后端必拒 REP-1007，已采纳必拒 REP-1001，故这里不显示按钮。 */}
      {canOpen && !loadError && courseId != null && !accepted && !open && bounty?.status !== 'OPEN' && (
        <button
          onClick={() => {
            setOpen(true);
            setError('');
          }}
        >
          发起悬赏
        </button>
      )}

      {open && (
        <div className="inline-form">
          <label>
            积分（10–500）
            <input
              type="number"
              min={10}
              max={500}
              value={points}
              onChange={(e) => setPoints(e.target.value)}
            />
          </label>
          <label>
            有效天数（1–14）
            <input type="number" min={1} max={14} value={days} onChange={(e) => setDays(e.target.value)} />
          </label>
          <button className="primary" onClick={submit} disabled={busy}>
            {busy ? '提交中…' : '确定'}
          </button>
          <button onClick={() => setOpen(false)} disabled={busy}>
            取消
          </button>
        </div>
      )}

      {error && <p className="error">{error}</p>}
    </div>
  );
}

/** 悬赏状态行：状态 + 剩余时间倒计时 */
function BountyStatus({ bounty, now }: { bounty: Bounty; now: number }) {
  const expiresAt = new Date(bounty.expiresAt).getTime();
  const remain = expiresAt - now;
  const open = bounty.status === 'OPEN';

  let text: string;
  let cls = 'bounty-status';
  if (!open) {
    text = statusLabel(bounty.status);
    cls += ' is-closed';
  } else if (remain <= 0) {
    text = '已结束';
    cls += ' is-closed';
  } else {
    text = `剩余 ${formatRemain(remain)}`;
    // 剩 1 小时以内变红，提醒尽快结算
    if (remain <= 60 * 60 * 1000) cls += ' is-urgent';
  }

  return (
    <p className={cls}>
      💰 悬赏 <b>{bounty.points}</b> 分 · 发起人 {bounty.sponsorName} · {text}
    </p>
  );
}

function statusLabel(status: string): string {
  const map: Record<string, string> = {
    OPEN: '进行中',
    AWARDED: '已发放',
    // FE-09：后端只产生 OPEN / AWARDED / EXPIRED，CLOSED 不会出现，删掉避免死映射
    EXPIRED: '已过期（积分已退回）',
  };
  return map[status] ?? status;
}

/** 把毫秒差转成「3 天 5 小时」/「5 小时 12 分」/「12 分 30 秒」 */
function formatRemain(ms: number): string {
  const total = Math.floor(ms / 1000);
  const d = Math.floor(total / 86400);
  const h = Math.floor((total % 86400) / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  if (d > 0) return `${d} 天 ${h} 小时`;
  if (h > 0) return `${h} 小时 ${m} 分`;
  if (m > 0) return `${m} 分 ${s} 秒`;
  return `${s} 秒`;
}
