import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, ApiError } from '../../api';
import { useAuth } from '../../auth-context';
import { errorMessage } from '../../errors';
import { confirmDestructive } from '../../lib/confirm';
import type { Course } from '../../types';

interface Props {
  course: Course;
  /** 未登录时点“加入”先引导登录，不在无权限状态下发请求。 */
  authenticated: boolean;
  onJoined: (courseId: number) => void;
  onLeft: (courseId: number) => void;
}

const ROLE_LABEL: Record<string, string> = {
  STUDENT: '学生',
  TA: '助教', // 与后端 CourseRole 枚举一致（FE-08；原写 TEACHING_ASSISTANT 会显示英文）
  TEACHER: '教师',
};

export function CourseCard({ course, authenticated, onJoined, onLeft }: Props) {
  const navigate = useNavigate();
  const { me } = useAuth();
  const [justJoined, setJustJoined] = useState(false);
  const [joining, setJoining] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const [message, setMessage] = useState('');
  const [failed, setFailed] = useState(false);

  const joined = Boolean(course.myRole) || justJoined;
  // 课程教师与管理员能进管理页；课程 TA 只读，不再展示一个点了会 403 的入口。
  const canManage = me !== null && (me.role === 'ADMIN' || course.myRole === 'TEACHER');

  const join = async () => {
    if (!authenticated) {
      navigate('/login');
      return;
    }
    setJoining(true);
    setMessage('');
    setFailed(false);
    try {
      await api.joinCourse(course.id);
      setJustJoined(true);
      setMessage(`已加入《${course.name}》`);
      onJoined(course.id);
    } catch (e) {
      // 失败时按钮必须恢复可点，不能一直转圈（角色卡点名的坑）
      const code = e instanceof ApiError ? e.code : '';
      if (code === 'ID-2005') {
        setJustJoined(true);
        setMessage('你已经加入过这门课程');
        onJoined(course.id);
      } else if (code === 'ID-4002') {
        setFailed(true);
        setMessage('课程不存在或已关闭，请刷新后重试');
      } else {
        setFailed(true);
        setMessage('加入失败，请稍后重试');
      }
    } finally {
      setJoining(false);
    }
  };

  const leave = async () => {
    if (!me) {
      navigate('/login');
      return;
    }
    if (!confirmDestructive(`确认退出《${course.name}》？退出后不能再查看课程内问题。`)) return;
    setLeaving(true);
    setMessage('');
    setFailed(false);
    try {
      await api.removeCourseMember(course.id, me.id);
      setJustJoined(false);
      setMessage(`已退出《${course.name}》`);
      onLeft(course.id);
    } catch (e) {
      setFailed(true);
      setMessage(errorMessage(e));
    } finally {
      setLeaving(false);
    }
  };

  return (
    <li className="course-card">
      <div className="course-head">
        <span className="tag">{course.code}</span>
        <b className="course-name">{course.name}</b>
        {joined && <span className="badge ok-badge">已加入</span>}
      </div>

      <p className="muted course-meta">
        {course.term} · 授课教师 {course.teacherName}
        {course.myRole ? ` · 我的角色：${ROLE_LABEL[course.myRole] ?? course.myRole}` : ''}
      </p>

      {message && <p className={failed ? 'error' : 'ok'}>{message}</p>}

      <div className="actions">
        {joined ? (
          <button disabled>已加入</button>
        ) : (
          <button className="primary" onClick={join} disabled={joining}>
            {joining ? '加入中…' : '加入课程'}
          </button>
        )}
        {joined ? (
          <button onClick={() => navigate(`/?courseId=${course.id}`)}>查看课程问题</button>
        ) : (
          <button disabled title="加入课程后才能查看课程内问题">
            加入后查看课程问题
          </button>
        )}
        {/* 课程教师/管理员才有成员管理入口；管理员即使未加入课程也要能看到 */}
        {canManage && (
          <button onClick={() => navigate(`/courses/${course.id}/manage`)}>
            {me?.role === 'ADMIN' ? '管理课程' : '管理成员'}
          </button>
        )}
        {/* 课程 TEACHER 行由后端 ID-1015 保护，必须先由管理员改派；这里不显示退出按钮 */}
        {joined && course.myRole !== 'TEACHER' && (
          <button className="danger" onClick={leave} disabled={leaving}>
            {leaving ? '退出中…' : '退出课程'}
          </button>
        )}
      </div>
    </li>
  );
}
