import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api';
import { useAuth } from '../../auth-context';
import { errorMessage } from '../../errors';
import { confirmDestructive } from '../../lib/confirm';
import type { CourseMember, CourseRole } from '../../types';

/**
 * 课程成员管理（课程教师 / 管理员）：成员列表 + 任命改派。
 *
 * 后端契约：
 *   GET    /v1/courses/{id}/members          → [{ userId, displayName, role }]
 *   PUT    /v1/courses/{id}/members/{userId}  → 204（body: { role: STUDENT|TA|TEACHER }）
 *   DELETE /v1/courses/{id}/members/{userId}  → 204（本人退出 / 教师或管理员移除）
 *
 * 权限：课程教师（含全局 TA 被改派的课程教师）与 ADMIN 可编辑；课程 TA 只读。
 * 管理员把成员设为 TEACHER 时，后端会自动转交课程教师并降级旧教师；成功后整表重载。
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
  const [loadError, setLoadError] = useState('');
  const [actionError, setActionError] = useState('');
  const [notice, setNotice] = useState('');
  const [savingId, setSavingId] = useState<number | null>(null);
  const [removingId, setRemovingId] = useState<number | null>(null);

  const myMember = members?.find((m) => m.userId === me?.id) ?? null;
  const canManage = Boolean(me) && (me?.role === 'ADMIN' || myMember?.role === 'TEACHER');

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
    if (role === 'TEACHER') {
      const currentTeacher = members?.find((m) => m.role === 'TEACHER' && m.userId !== member.userId);
      const transferNote = currentTeacher
        ? `原教师 ${currentTeacher.displayName} 会自动转为助教（全局学生则转为学生）。`
        : '课程教师将转交给该成员。';
      if (!confirmDestructive(`确认将 ${member.displayName} 设为课程教师？${transferNote}`)) return;
    } else if (member.role === 'TEACHER') {
      if (!confirmDestructive(`确认将 ${member.displayName} 从课程教师改为${roleLabel(role)}？`)) return;
    }

    setSavingId(member.userId);
    setNotice('');
    setActionError('');
    try {
      await api.assignCourseRole(courseId, member.userId, role);
      setNotice(
        role === 'TEACHER'
          ? `已将 ${member.displayName} 设为课程教师，原教师已自动转交`
          : `已将 ${member.displayName} 设为${roleLabel(role)}`,
      );
      // 改派会同时影响旧教师行，必须重载；普通角色就地更新即可
      if (role === 'TEACHER' || member.role === 'TEACHER') {
        load();
      } else {
        setMembers((prev) => prev?.map((m) => (m.userId === member.userId ? { ...m, role } : m)) ?? prev);
      }
    } catch (e: unknown) {
      // 操作失败只显示在操作区，绝不能清空成员表（避免把 403 伪装成加载失败）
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
      {actionError && (
        <p className="error" role="alert">
          操作失败：{actionError}
        </p>
      )}

      {loadError && (
        <div>
          <p className="error">加载失败：{loadError}</p>
          <button onClick={load}>重试</button>
        </div>
      )}

      {!loadError && members !== null && !canManage && (
        <p className="muted">只读：只有课程教师或管理员可以调整成员角色。</p>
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
                canManage={canManage}
                canTransferTeacher={me?.role === 'ADMIN'}
                isSelf={m.userId === me?.id}
                saving={savingId === m.userId}
                removing={removingId === m.userId}
                onAssign={(role) => void assign(m, role)}
                onRemove={() => void remove(m)}
              />
            ))}
          </tbody>
        </table>
      )}

      <p className="muted">
        说明：管理员把成员设为课程教师时，系统会自动把原教师转为助教（全局学生则转为学生），并同步课程拥有者；
        课程 TA 只读，不能调整成员角色。改派不影响该成员已有的回答与评论。
      </p>
    </div>
  );
}

function MemberRow({
  member,
  canManage,
  canTransferTeacher,
  isSelf,
  saving,
  removing,
  onAssign,
  onRemove,
}: {
  member: CourseMember;
  canManage: boolean;
  canTransferTeacher: boolean;
  isSelf: boolean;
  saving: boolean;
  removing: boolean;
  onAssign: (role: CourseRole) => void;
  onRemove: () => void;
}) {
  const [role, setRole] = useState<CourseRole>(member.role);
  useEffect(() => setRole(member.role), [member.role]);

  const lockedTeacher = member.role === 'TEACHER' && (isSelf || !canTransferTeacher);
  const selectableRoles = canTransferTeacher ? ROLES : ROLES.filter((r) => r.value !== 'TEACHER');

  return (
    <tr>
      <td>{member.displayName}</td>
      <td>{roleLabel(member.role)}</td>
      <td>
        {!canManage ? (
          <span className="muted">只读</span>
        ) : lockedTeacher ? (
          <span className="muted">
            当前教师不可在此降级{canTransferTeacher ? '，请任命其他成员为新教师' : ''}
          </span>
        ) : (
          <div className="admin-actions">
            <select
              value={role}
              onChange={(e) => setRole(e.target.value as CourseRole)}
              disabled={saving}
              aria-label={`${member.displayName} 的课程角色`}
            >
              {selectableRoles.map((r) => (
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
            {member.role !== 'TEACHER' && (
              <button className="danger" disabled={saving || removing} onClick={onRemove}>
                {removing ? '移除中…' : '移除'}
              </button>
            )}
          </div>
        )}
      </td>
    </tr>
  );
}
