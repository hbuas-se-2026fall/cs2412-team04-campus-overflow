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
 * 权限：课程教师（含全局 TA 被改派的课程教师）与 ADMIN 可写；课程 TA/学生只读。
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
  // 两类错误分开：loadError 才是「列表拿不到」，操作失败不该把成员表藏起来
  const [loadError, setLoadError] = useState('');
  const [actionError, setActionError] = useState('');
  const [notice, setNotice] = useState('');
  const [savingId, setSavingId] = useState<number | null>(null);
  const [removingId, setRemovingId] = useState<number | null>(null);

  const isAdmin = me?.role === 'ADMIN';
  const myMember = members?.find((m) => m.userId === me?.id) ?? null;
  // 权限按课程成员行判断：全局教师只对自己任课的课程可写；改派后的 TA 课程教师也可写。
  const canWrite = Boolean(me) && (isAdmin || myMember?.role === 'TEACHER');
  const lockedReason = (member: CourseMember) => {
    if (!canWrite) return '只读';
    if (member.role === 'TEACHER') {
      return isAdmin ? '请任命其他成员为新教师，不能直接降级当前教师' : '不能修改自己的课程角色';
    }
    if (member.globalRole === 'STUDENT') {
      return '全局学生不能任命为助教/教师，请先提升全局角色';
    }
    return '';
  };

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
        ? `原教师 ${currentTeacher.displayName} 会自动转为助教。`
        : '课程教师将转交给该成员。';
      if (!confirmDestructive(`确认将 ${member.displayName} 设为课程教师？${transferNote}`)) return;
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
      // 课程只允许一位教师：改派会同时影响旧教师行，必须整体重载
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
        <div className="actions">
          <Link to={`/courses/${courseId}/insights`}>举报趋势与 FAQ →</Link>
          <Link to="/courses">返回课程列表 →</Link>
        </div>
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
                canAssign={canWrite && m.role !== 'TEACHER' && m.globalRole !== 'STUDENT'}
                canRemove={canWrite && m.role !== 'TEACHER'}
                allowTeacherRole={isAdmin}
                lockedReason={lockedReason(m)}
                onAssign={(role) => void assign(m, role)}
                onRemove={() => void remove(m)}
              />
            ))}
          </tbody>
        </table>
      )}

      <p className="muted">
        说明：管理员把成员设为课程教师时，系统会自动把原教师转为助教，并同步课程拥有者； 课程 TA
        只读，不能调整成员角色。全局学生不能被任命为助教/教师，需先由管理员提升其全局角色。
        改派不影响该成员已有的回答与评论。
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
  allowTeacherRole,
  lockedReason,
  onAssign,
  onRemove,
}: {
  member: CourseMember;
  saving: boolean;
  removing: boolean;
  canAssign: boolean;
  canRemove: boolean;
  /** 只有 ADMIN 能把成员任命为课程 TEACHER（完整改派） */
  allowTeacherRole: boolean;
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
              <option
                key={r.value}
                value={r.value}
                disabled={
                  (r.value === 'TEACHER' && !allowTeacherRole) ||
                  (member.globalRole === 'STUDENT' && r.value !== 'STUDENT')
                }
              >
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
