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
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [savingId, setSavingId] = useState<number | null>(null);
  const [removingId, setRemovingId] = useState<number | null>(null);
  const canRemove = me?.role === 'ADMIN' || me?.role === 'TEACHER';

  const load = useCallback(() => {
    if (!Number.isFinite(courseId)) {
      setError('课程不存在');
      return;
    }
    setMembers(null);
    setError('');
    api
      .courseMembers(courseId)
      .then(setMembers)
      .catch((e: unknown) => setError(errorMessage(e)));
  }, [courseId]);

  useEffect(() => {
    load();
  }, [load]);

  const assign = async (member: CourseMember, role: CourseRole) => {
    if (role === member.role) return;
    setSavingId(member.userId);
    setNotice('');
    setError('');
    try {
      await api.assignCourseRole(courseId, member.userId, role);
      setNotice(`已将 ${member.displayName} 设为${roleLabel(role)}`);
      // 就地更新，避免整表重载闪烁
      setMembers((prev) => prev?.map((m) => (m.userId === member.userId ? { ...m, role } : m)) ?? prev);
    } catch (e: unknown) {
      setError(errorMessage(e));
    } finally {
      setSavingId(null);
    }
  };

  const remove = async (member: CourseMember) => {
    if (!confirmDestructive(`确认将 ${member.displayName} 移出这门课程？`)) return;
    setRemovingId(member.userId);
    setNotice('');
    setError('');
    try {
      await api.removeCourseMember(courseId, member.userId);
      setNotice(`已将 ${member.displayName} 移出课程`);
      setMembers((prev) => prev?.filter((m) => m.userId !== member.userId) ?? prev);
    } catch (e: unknown) {
      setError(errorMessage(e));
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
      {error && (
        <div>
          <p className="error">加载失败：{error}</p>
          <button onClick={load}>重试</button>
        </div>
      )}

      {!error && members === null && <p className="muted">成员加载中…</p>}

      {!error && members !== null && members.length === 0 && (
        <div className="empty">
          <p className="muted">这门课程还没有成员。</p>
          <p className="muted">学生可自行在课程页加入；助教/教师需要在这里任命。</p>
        </div>
      )}

      {!error && members !== null && members.length > 0 && (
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
                canRemove={canRemove}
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
  canRemove,
  onAssign,
  onRemove,
}: {
  member: CourseMember;
  saving: boolean;
  removing: boolean;
  canRemove: boolean;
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
            disabled={saving}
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
            disabled={saving || removing || role === member.role}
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
        </div>
      </td>
    </tr>
  );
}
