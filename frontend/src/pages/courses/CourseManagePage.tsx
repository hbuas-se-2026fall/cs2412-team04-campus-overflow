import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api';
import { errorMessage } from '../../errors';
import { confirmDestructive } from '../../lib/confirm';
import { useAuth } from '../../auth';
import type { Course, CourseMember, CourseRole } from '../../types';

const ROLE_LABEL: Record<CourseRole, string> = {
  STUDENT: '学生',
  TA: '助教',
  TEACHER: '教师',
};

const ALL_ROLES: CourseRole[] = ['STUDENT', 'TA', 'TEACHER'];

/** 教师/管理员课程管理：成员列表、角色调整、移除成员、管理员改派教师。 */
export function CourseManagePage() {
  const { courseId: rawCourseId } = useParams();
  const courseId = Number(rawCourseId);
  const { me } = useAuth();
  const [course, setCourse] = useState<Course | null>(null);
  const [members, setMembers] = useState<CourseMember[] | null>(null);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [transferId, setTransferId] = useState('');
  const [reloadKey, setReloadKey] = useState(0);

  const reload = useCallback(() => setReloadKey((key) => key + 1), []);

  useEffect(() => {
    if (!Number.isFinite(courseId)) {
      setError('课程编号不合法');
      return;
    }
    let active = true;
    setCourse(null);
    setMembers(null);
    setError('');
    Promise.all([api.courses(), api.courseMembers(courseId)])
      .then(([allCourses, memberList]) => {
        if (!active) return;
        const found = allCourses.find((item) => item.id === courseId) ?? null;
        if (!found) {
          setError('课程不存在或已被删除');
          return;
        }
        setCourse(found);
        setMembers(memberList);
      })
      .catch((e: unknown) => {
        if (active) setError(errorMessage(e));
      });
    return () => {
      active = false;
    };
  }, [courseId, reloadKey]);

  const isAdmin = me?.role === 'ADMIN';
  const canManage = isAdmin || (me?.role === 'TEACHER' && course?.myRole === 'TEACHER');

  const changeRole = async (member: CourseMember, role: CourseRole) => {
    setNotice('');
    setError('');
    try {
      await api.assignCourseRole(courseId, member.userId, role);
      setNotice(`已将 ${member.displayName} 的课程角色改为${ROLE_LABEL[role]}`);
      reload();
    } catch (e: unknown) {
      setError(errorMessage(e));
    }
  };

  const removeMember = async (member: CourseMember) => {
    if (!confirmDestructive(`确认将 ${member.displayName} 移出课程？`)) return;
    setNotice('');
    setError('');
    try {
      await api.removeCourseMember(courseId, member.userId);
      setNotice(`已移除 ${member.displayName}`);
      reload();
    } catch (e: unknown) {
      setError(errorMessage(e));
    }
  };

  const transferTeacher = async () => {
    const userId = Number(transferId);
    if (!Number.isFinite(userId) || userId <= 0) {
      setError('请选择要改派为教师的成员');
      return;
    }
    if (!confirmDestructive('确认改派课程教师？原教师会被降为课程学生。')) return;
    setNotice('');
    setError('');
    try {
      await api.transferCourseTeacher(courseId, userId);
      setNotice('课程教师已改派');
      setTransferId('');
      reload();
    } catch (e: unknown) {
      setError(errorMessage(e));
    }
  };

  return (
    <div className="form-page">
      <div className="page-head">
        <h1>管理课程</h1>
        <Link to="/courses/mine">返回我的课程 →</Link>
      </div>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}
      {!error && (!course || !members) && <p className="muted">加载中…</p>}

      {course && members && (
        <>
          <p className="muted">
            {course.code} {course.name} · {course.term} · 当前教师 {course.teacherName}
          </p>

          {!canManage && (
            <div className="empty">
              <p className="muted">只有课程教师或管理员可以管理课程成员。</p>
            </div>
          )}

          {canManage && (
            <>
              {isAdmin && (
                <div className="card" style={{ marginBottom: '1rem' }}>
                  <h2>改派课程教师</h2>
                  <p className="muted">
                    目标必须是已加入课程的全局 TEACHER/ADMIN；改派后原教师会降为课程学生。
                  </p>
                  <select value={transferId} onChange={(e) => setTransferId(e.target.value)}>
                    <option value="">选择成员</option>
                    {members
                      .filter((member) => member.userId !== course.teacherId)
                      .map((member) => (
                        <option key={member.userId} value={member.userId}>
                          {member.displayName}（{ROLE_LABEL[member.role]}）
                        </option>
                      ))}
                  </select>
                  <button className="primary" onClick={transferTeacher} disabled={!transferId}>
                    改派教师
                  </button>
                </div>
              )}

              <div className="table-wrap">
                <table className="board admin-table">
                  <thead>
                    <tr>
                      <th>姓名</th>
                      <th>课程角色</th>
                      <th>操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    {members.map((member) => {
                      const isCurrentTeacher = member.userId === course.teacherId;
                      return (
                        <MemberRow
                          key={member.userId}
                          member={member}
                          isCurrentTeacher={isCurrentTeacher}
                          onChangeRole={changeRole}
                          onRemove={removeMember}
                        />
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </>
      )}
    </div>
  );
}

function MemberRow({
  member,
  isCurrentTeacher,
  onChangeRole,
  onRemove,
}: {
  member: CourseMember;
  isCurrentTeacher: boolean;
  onChangeRole: (member: CourseMember, role: CourseRole) => Promise<void>;
  onRemove: (member: CourseMember) => Promise<void>;
}) {
  const [role, setRole] = useState<CourseRole>(member.role);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    setRole(member.role);
  }, [member.role]);

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    try {
      await action();
    } finally {
      setBusy(false);
    }
  };

  return (
    <tr>
      <td>
        {member.displayName}
        {isCurrentTeacher && <span className="muted">（当前教师）</span>}
      </td>
      <td>
        {isCurrentTeacher ? (
          <span>{ROLE_LABEL[member.role]}</span>
        ) : (
          <select
            value={role}
            onChange={(e) => setRole(e.target.value as CourseRole)}
            disabled={busy}
            aria-label={`${member.displayName} 的课程角色`}
          >
            {ALL_ROLES.map((item) => (
              <option key={item} value={item}>
                {ROLE_LABEL[item]}
              </option>
            ))}
          </select>
        )}
      </td>
      <td>
        {!isCurrentTeacher && (
          <>
            <button
              disabled={busy || role === member.role}
              onClick={() => void run(() => onChangeRole(member, role))}
            >
              改角色
            </button>
            <button className="danger" disabled={busy} onClick={() => void run(() => onRemove(member))}>
              移除
            </button>
          </>
        )}
      </td>
    </tr>
  );
}
