import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api';
import { useAuth } from '../../auth-context';
import { errorMessage } from '../../errors';
import { confirmDestructive } from '../../lib/confirm';
import type { CourseMember, CourseRole } from '../../types';

/**
 * 课程成员管理（教师 / 助教 / 管理员）：成员列表 + 任命改派。
 *
 * 后端契约：
 *   GET    /v1/courses/{id}/members          → [{ userId, displayName, role }]
 *   PUT    /v1/courses/{id}/members/{userId}  → 204（body: { role: STUDENT|TA|TEACHER }）
 *   DELETE /v1/courses/{id}/members/{userId}  → 204（本人退出 / 教师或管理员移除）
 * 权限由后端判定（非课程管理者返回 403），前端只做入口显隐。
 */

const ROLES: { value: CourseRole; label: string }[] = [
  { value: 'STUDENT', label: '学生' },
  { value: 'TA', label: '助教' },
  { value: 'TEACHER', label: '教师' },
];

const roleLabel = (role: CourseRole) => ROLES.find((r) => r.value === role)?.label ?? role;

export function CourseManagePage() {
  const { id } = useParams();
  const { me } = useAuth();
  const parsed = Number(id);
  const courseId = Number.isInteger(parsed) && parsed > 0 ? parsed : Number.NaN;

  const [members, setMembers] = useState<CourseMember[] | null>(null);
  // 两类错误分开：loadError 才是「列表拿不到」，操作失败不该把成员表藏起来
  const [loadError, setLoadError] = useState('');
  const [actionError, setActionError] = useState('');
  const [notice, setNotice] = useState('');
  const [savingId, setSavingId] = useState<number | null>(null);
  const [removingId, setRemovingId] = useState<number | null>(null);

  const isAdmin = me?.role === 'ADMIN';
  // 可写角色：管理员全课程可写；全局教师可写自己的课；助教只读（按评审意见）
  const canWrite = isAdmin || me?.role === 'TEACHER';
  const canRemove = canWrite;
  /** 当前登录者若就是这门课的教师，自己那一行不允许再改自己的角色 */
  const selfLocked = (member: CourseMember) => !isAdmin && me?.role === 'TEACHER' && member.userId === me.id;

  const load = useCallback(() => {
    if (!Number.isFinite(courseId)) {
      setLoadError('课程不存在');
      return;
    }
    setMembers(null);
    setLoadError('');
    setActionError('');
    api
      .courseMembers(courseId)
      .then(setMembers)
      .catch((e: unknown) => setLoadError(errorMessage(e)));
  }, [courseId]);

  useEffect(() => {
    load();
  }, [load]);

  const assign = async (member: CourseMember, role: CourseRole) => {
    if (role === member.role) return;
    setSavingId(member.userId);
    setNotice('');
    setActionError('');
    try {
      await api.assignCourseRole(courseId, member.userId, role);
      setNotice(`已将 ${member.displayName} 设为${roleLabel(role)}`);
      if (role === 'TEACHER') {
        // 课程只允许一位教师：后端若把原教师降级，就地更新会让本地出现两个「教师」，
        // 所以这条路径必须整体重载，保证「双教师不共存」的显示与后端一致。
        load();
      } else {
        // 其余角色就地更新，避免整表闪烁
        setMembers((prev) => prev?.map((m) => (m.userId === member.userId ? { ...m, role } : m)) ?? prev);
      }
    } catch (e: unknown) {
      setActionError(errorMessage(e));
    } finally {
      setSavingId(null);
    }
  };

  const remove = async (member: CourseMember) => {
    if (!confirmDestructive(`确认将 ${member.displayName} 移出这门课程？`)) return;
    setRemovingId(member.userId);
    setNotice('');
    setActionError('');
    try {
      await api.removeCourseMember(courseId, member.userId);
      setNotice(`已将 ${member.displayName} 移出课程`);
      setMembers((prev) => prev?.filter((m) => m.userId !== member.userId) ?? prev);
    } catch (e: unknown) {
      setActionError(errorMessage(e));
    } finally {
      setRemovingId(null);
    }
  };

  return (
    <div className="form-page">
      <div className="page-head">
        <h1>课程成员管理</h1>
        <Link to="/courses">返回课程列表 →</Link>
      </div>

      {notice && <p className="ok">{notice}</p>}
      {/* 操作失败只在顶部提示，成员表继续显示，用户可以就地重试 */}
      {actionError && <p className="error">操作失败：{actionError}</p>}
      {!canWrite && members !== null && (
        <p className="muted">当前账号为只读角色（助教/学生），只能查看成员，不能任命或移除。</p>
      )}
      {loadError && (
        <div>
          <p className="error">加载失败：{loadError}</p>
          <button onClick={load}>重试</button>
        </div>
      )}

      {!loadError && members === null && <p className="muted">成员加载中…</p>}

      {!loadError && members !== null && members.length === 0 && (
        <div className="empty">
          <p className="muted">这门课程还没有成员。</p>
          <p className="muted">学生可自行在课程页加入；助教/教师需要在这里任命。</p>
        </div>
      )}

      {!loadError && members !== null && members.length > 0 && (
        <table className="board">
          <thead>
            <tr>
              <th>成员</th>
              <th>当前角色</th>
              <th>任命 / 移除</th>
            </tr>
          </thead>
          <tbody>
            {members.map((m) => (
              <MemberRow
                key={m.userId}
                member={m}
                saving={savingId === m.userId}
                removing={removingId === m.userId}
                canAssign={canWrite && !selfLocked(m)}
                canRemove={canRemove && !selfLocked(m)}
                lockedReason={selfLocked(m) ? '不能修改自己的课程角色' : canWrite ? '' : '只读'}
                onAssign={(role) => void assign(m, role)}
                onRemove={() => void remove(m)}
              />
            ))}
          </tbody>
        </table>
      )}

      <p className="muted">
        说明：助教/教师可在课程内认证回答、发起悬赏；改派会立即生效，但不影响该成员已有的回答与评论。
      </p>
    </div>
  );
}

function MemberRow({
  member,
  saving,
  removing,
  canAssign,
  canRemove,
  lockedReason,
  onAssign,
  onRemove,
}: {
  member: CourseMember;
  saving: boolean;
  removing: boolean;
  canAssign: boolean;
  canRemove: boolean;
  /** 非空时该行只读，并显示原因（自己 / 助教只读） */
  lockedReason: string;
  onAssign: (role: CourseRole) => void;
  onRemove: () => void;
}) {
  const [role, setRole] = useState<CourseRole>(member.role);
  useEffect(() => setRole(member.role), [member.role]);

  return (
    <tr>
      <td>{member.displayName}</td>
      <td>{roleLabel(member.role)}</td>
      <td>
        <div className="admin-actions">
          <select
            value={role}
            onChange={(e) => setRole(e.target.value as CourseRole)}
            disabled={saving || !canAssign}
            aria-label={`${member.displayName} 的课程角色`}
          >
            {ROLES.map((r) => (
              <option key={r.value} value={r.value}>
                {r.label}
              </option>
            ))}
          </select>
          <button
            className="primary"
            disabled={saving || removing || !canAssign || role === member.role}
            onClick={() => onAssign(role)}
          >
            {saving ? '保存中…' : '任命'}
          </button>
          {/* 课程 TEACHER 行由后端 ID-1015 保护，必须先由管理员改派 */}
          {canRemove && member.role !== 'TEACHER' && (
            <button className="danger" disabled={saving || removing} onClick={onRemove}>
              {removing ? '移除中…' : '移除'}
            </button>
          )}
          {lockedReason && <span className="muted">{lockedReason}</span>}
        </div>
      </td>
    </tr>
  );
}
