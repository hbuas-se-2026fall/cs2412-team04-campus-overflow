import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CourseCard } from './CourseCard';
import { api } from '../../api';

// 课程卡片会用 useAuth 判断「是否管理员」，这里按用例切换角色
const authState: { role: string } = { role: 'STUDENT' };
vi.mock('../../auth-context', () => ({
  useAuth: () => ({ me: { id: 9, role: authState.role } }),
}));

vi.mock('../../api', () => {
  class ApiError extends Error {
    readonly status: number;
    readonly code: string;
    constructor(status: number, code: string, message: string) {
      super(message);
      this.status = status;
      this.code = code;
    }
  }
  return {
    ApiError,
    api: {
      joinCourse: vi.fn(),
      // 退出课程复用 removeCourseMember(courseId, userId)
      removeCourseMember: vi.fn(),
    },
  };
});

const baseCourse = {
  id: 1,
  code: 'CS2001',
  name: '数据结构',
  term: '2026-秋',
  teacherId: 2,
  teacherName: '王老师',
  myRole: null as string | null,
};

function renderCard(myRole: string | null) {
  return render(
    <MemoryRouter>
      <CourseCard
        course={{ ...baseCourse, myRole }}
        authenticated
        onJoined={() => undefined}
        onLeft={() => undefined}
      />
    </MemoryRouter>,
  );
}

describe('CourseCard 管理入口显隐', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    authState.role = 'STUDENT';
  });

  it('课程内教师看到「管理课程」入口', () => {
    renderCard('TEACHER');
    expect(screen.getByRole('button', { name: '管理课程' })).toBeInTheDocument();
  });

  it('课程内助教不显示入口（助教在管理页只读，避免「能进不能操作」）', () => {
    renderCard('TA');
    expect(screen.queryByRole('button', { name: '管理课程' })).not.toBeInTheDocument();
  });

  it('全局助教身份也不显示入口', () => {
    authState.role = 'TA';
    renderCard(null);
    expect(screen.queryByRole('button', { name: '管理课程' })).not.toBeInTheDocument();
  });

  it('全局管理员即使未加入课程（myRole 为空）也能看到入口', () => {
    authState.role = 'ADMIN';
    renderCard(null);
    expect(screen.getByRole('button', { name: '管理课程' })).toBeInTheDocument();
  });

  it('普通学生看不到管理入口', () => {
    renderCard(null);
    expect(screen.queryByRole('button', { name: '管理课程' })).not.toBeInTheDocument();
  });

  it('普通学生已加入课程后仍看不到管理入口', () => {
    renderCard('STUDENT');
    expect(screen.queryByRole('button', { name: '管理课程' })).not.toBeInTheDocument();
  });

  it('课程内教师不显示「退出课程」，学生可以退出', async () => {
    const { unmount } = renderCard('TEACHER');
    expect(screen.queryByRole('button', { name: /退出课程/ })).not.toBeInTheDocument();
    unmount();

    renderCard('STUDENT');
    const leave = screen.getByRole('button', { name: /退出课程/ });
    vi.mocked(api.removeCourseMember).mockResolvedValue(undefined);
    // 退出前会 confirmDestructive，jsdom 不实现 confirm，这里返回 true 放行
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    fireEvent.click(leave);
    await waitFor(() => expect(api.removeCourseMember).toHaveBeenCalledWith(1, 9));
  });
});
