import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CourseManagePage } from './CourseManagePage';
import { api } from '../../api';
import type { CourseMember } from '../../types';

const auth = vi.hoisted(() => ({
  me: { id: 2, role: 'TEACHER' } as { id: number; role: string },
}));

vi.mock('../../auth-context', () => ({
  useAuth: () => ({ me: auth.me }),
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
      courseMembers: vi.fn(),
      assignCourseRole: vi.fn(),
      removeCourseMember: vi.fn(),
    },
  };
});

const members: CourseMember[] = [
  { userId: 1, displayName: '小明', role: 'STUDENT' },
  { userId: 2, displayName: '李老师', role: 'TEACHER' },
  { userId: 3, displayName: '李助教', role: 'TA' },
];

function renderAt(courseId: string) {
  return render(
    <MemoryRouter initialEntries={[`/courses/${courseId}/manage`]}>
      <Routes>
        <Route path="/courses/:id/manage" element={<CourseManagePage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('CourseManagePage 成员与任命', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    auth.me = { id: 2, role: 'TEACHER' };
  });

  it('加载并展示成员列表与当前角色', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(members);

    renderAt('1');

    expect(await screen.findByText('小明')).toBeInTheDocument();
    expect(screen.getByText('李助教')).toBeInTheDocument();
    expect(screen.getByText('李老师')).toBeInTheDocument();
    expect(api.courseMembers).toHaveBeenCalledWith(1);
    const taRow = screen.getByText('李助教').closest('tr') as HTMLElement;
    expect(within(taRow).getAllByText('助教').length).toBeGreaterThan(0);
  });

  it('任命助教：调用 assignCourseRole 并就地更新该行角色', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(members);
    vi.mocked(api.assignCourseRole).mockResolvedValue(undefined);

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: 'TA' } });
    fireEvent.click(within(row).getByRole('button', { name: '任命' }));

    await waitFor(() => expect(api.assignCourseRole).toHaveBeenCalledWith(1, 1, 'TA'));
    expect(await screen.findByText('已将 小明 设为助教')).toBeInTheDocument();
    const updated = screen.getByText('小明').closest('tr') as HTMLElement;
    expect(within(updated).getAllByText('助教').length).toBeGreaterThan(0);
  });

  it('操作失败时显示错误但保留成员表，不退化成加载失败', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(members);
    const { ApiError } = await import('../../api');
    vi.mocked(api.assignCourseRole).mockRejectedValue(new ApiError(403, 'ID-3003', 'forbidden'));

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: 'TA' } });
    fireEvent.click(within(row).getByRole('button', { name: '任命' }));

    expect(await screen.findByText(/只有课程教师或管理员可以调整成员角色/)).toBeInTheDocument();
    expect(screen.getByText('小明')).toBeInTheDocument();
    expect(screen.queryByText(/加载失败/)).not.toBeInTheDocument();
  });

  it('当前课程教师自己的行禁止降级（没有下拉和任命按钮）', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(members);

    renderAt('1');
    await screen.findByText('李老师');

    const row = screen.getByText('李老师').closest('tr') as HTMLElement;
    expect(within(row).queryByRole('combobox')).not.toBeInTheDocument();
    expect(within(row).queryByRole('button', { name: '任命' })).not.toBeInTheDocument();
    expect(within(row).getByText(/当前教师不可在此降级/)).toBeInTheDocument();
  });

  it('课程 TA 访问管理页只读：隐藏任命入口', async () => {
    auth.me = { id: 3, role: 'TA' };
    vi.mocked(api.courseMembers).mockResolvedValue(members);

    renderAt('1');
    await screen.findByText('小明');

    expect(screen.getByText(/只读：只有课程教师或管理员/)).toBeInTheDocument();
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '任命' })).not.toBeInTheDocument();
  });

  it('管理员可把成员设为课程教师并触发转交确认', async () => {
    auth.me = { id: 99, role: 'ADMIN' };
    const adminMembers: CourseMember[] = [
      { userId: 1, displayName: '小明', role: 'STUDENT' },
      { userId: 9, displayName: '王老师', role: 'TEACHER' },
    ];
    vi.mocked(api.courseMembers).mockResolvedValue(adminMembers);
    vi.mocked(api.assignCourseRole).mockResolvedValue(undefined);
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: 'TEACHER' } });
    fireEvent.click(within(row).getByRole('button', { name: '任命' }));

    expect(confirmSpy).toHaveBeenCalledWith(expect.stringContaining('设为课程教师'));
    await waitFor(() => expect(api.assignCourseRole).toHaveBeenCalledWith(1, 1, 'TEACHER'));
    expect(await screen.findByText(/已将 小明 设为课程教师/)).toBeInTheDocument();
  });

  it('没有成员时给出空态说明', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue([]);

    renderAt('1');

    expect(await screen.findByText('这门课程还没有成员。')).toBeInTheDocument();
  });

  it('非法课程 id 不再请求 /NaN，直接提示课程不存在', async () => {
    renderAt('abc');

    expect(await screen.findByText(/课程不存在/)).toBeInTheDocument();
    expect(api.courseMembers).not.toHaveBeenCalled();
  });
});

describe('CourseManagePage 移除成员（#279 入口）', () => {
  const teacherMembers: CourseMember[] = [
    { userId: 1, displayName: '小明', role: 'STUDENT' },
    { userId: 2, displayName: '李老师', role: 'TEACHER' },
    { userId: 9, displayName: '王老师', role: 'TEACHER' },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
    auth.me = { id: 2, role: 'TEACHER' };
    vi.spyOn(window, 'confirm').mockReturnValue(true);
  });

  it('教师可以移除学生：确认后调用 removeCourseMember 并重载', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(teacherMembers);
    vi.mocked(api.removeCourseMember).mockResolvedValue(undefined);

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.click(within(row).getByRole('button', { name: '移除' }));

    await waitFor(() => expect(api.removeCourseMember).toHaveBeenCalledWith(1, 1));
    expect(await screen.findByText('已将 小明 移出课程')).toBeInTheDocument();
  });

  it('课程 TEACHER 行不显示「移除」按钮（须先由管理员改派，后端 ID-1015 保护）', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(teacherMembers);

    renderAt('1');
    await screen.findByText('王老师');

    const row = screen.getByText('王老师').closest('tr') as HTMLElement;
    expect(within(row).queryByRole('button', { name: '移除' })).not.toBeInTheDocument();
  });

  it('移除失败时展示操作错误且保留成员表', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(teacherMembers);
    const { ApiError } = await import('../../api');
    vi.mocked(api.removeCourseMember).mockRejectedValue(new ApiError(409, 'ID-1015', 'conflict'));

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.click(within(row).getByRole('button', { name: '移除' }));

    expect(await screen.findByText(/操作失败/)).toBeInTheDocument();
    expect(screen.getByText('小明')).toBeInTheDocument();
  });
});
