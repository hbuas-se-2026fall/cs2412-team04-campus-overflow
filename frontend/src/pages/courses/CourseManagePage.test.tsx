import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CourseManagePage } from './CourseManagePage';
import { api } from '../../api';

// 角色按用例切换：权限收敛逻辑要分别验证教师（可写但锁自己行）与助教（只读）
const authState: { id: number; role: string } = { id: 2, role: 'TEACHER' };
vi.mock('../../auth-context', () => ({
  useAuth: () => ({ me: { id: authState.id, role: authState.role } }),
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

const members = [
  { userId: 1, displayName: '小明', role: 'STUDENT' as const },
  { userId: 2, displayName: '李老师', role: 'TEACHER' as const },
  { userId: 3, displayName: '李助教', role: 'TA' as const },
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
    authState.id = 2;
    authState.role = 'TEACHER';
  });

  it('加载并展示成员列表与当前角色', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(members);

    renderAt('1');

    expect(await screen.findByText('小明')).toBeInTheDocument();
    expect(screen.getByText('李助教')).toBeInTheDocument();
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

  it('任命失败时展示操作错误，成员表仍然可见', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(members);
    const { ApiError } = await import('../../api');
    vi.mocked(api.assignCourseRole).mockRejectedValue(new ApiError(403, 'ID-3003', 'forbidden'));

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: 'TA' } });
    fireEvent.click(within(row).getByRole('button', { name: '任命' }));

    expect(await screen.findByText(/操作失败/)).toBeInTheDocument();
    expect(screen.getByText('李老师')).toBeInTheDocument();
    expect(screen.queryByText(/加载失败/)).not.toBeInTheDocument();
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
  const teacherMembers = [
    { userId: 1, displayName: '小明', role: 'STUDENT' as const },
    { userId: 2, displayName: '李老师', role: 'TEACHER' as const },
    { userId: 9, displayName: '王老师', role: 'TEACHER' as const },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
    authState.id = 2;
    authState.role = 'TEACHER';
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

describe('CourseManagePage 权限与只读（教师页交互修复）', () => {
  const rows = [
    { userId: 1, displayName: '小明', role: 'STUDENT' as const },
    { userId: 2, displayName: '李老师', role: 'TEACHER' as const },
    { userId: 3, displayName: '王助教', role: 'TA' as const },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
    authState.id = 2;
    authState.role = 'TEACHER';
    vi.spyOn(window, 'confirm').mockReturnValue(true);
  });

  it('教师不能修改自己那一行的角色（禁用并说明原因），其他成员仍可操作', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(rows);

    renderAt('1');
    await screen.findByText('李老师');

    const selfRow = screen.getByText('李老师').closest('tr') as HTMLElement;
    expect(within(selfRow).getByRole('combobox')).toBeDisabled();
    expect(within(selfRow).getByRole('button', { name: '任命' })).toBeDisabled();
    expect(within(selfRow).getByText('不能修改自己的课程角色')).toBeInTheDocument();

    const otherRow = screen.getByText('小明').closest('tr') as HTMLElement;
    expect(within(otherRow).getByRole('combobox')).not.toBeDisabled();
  });

  it('全局学生不能任命为助教/教师：控件禁用并提前说明', async () => {
    const studentRows = [
      { userId: 1, displayName: '小明', role: 'STUDENT' as const, globalRole: 'STUDENT' as const },
      { userId: 2, displayName: '李老师', role: 'TEACHER' as const, globalRole: 'TEACHER' as const },
    ];
    vi.mocked(api.courseMembers).mockResolvedValue(studentRows);

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    expect(within(row).getByRole('combobox')).toBeDisabled();
    expect(within(row).getByRole('button', { name: '任命' })).toBeDisabled();
    expect(within(row).getByText(/全局学生不能任命/)).toBeInTheDocument();
  });

  it('操作失败只在顶部提示，成员表仍然可见（不被隐藏）', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(rows);
    const { ApiError } = await import('../../api');
    vi.mocked(api.assignCourseRole).mockRejectedValue(new ApiError(409, 'ID-1015', 'conflict'));

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: 'TA' } });
    fireEvent.click(within(row).getByRole('button', { name: '任命' }));

    expect(await screen.findByText(/操作失败/)).toBeInTheDocument();
    expect(screen.getByText('李老师')).toBeInTheDocument();
    expect(screen.queryByText(/加载失败/)).not.toBeInTheDocument();
  });

  it('管理员改派为教师后整体重载成员，保证不出现两个教师', async () => {
    authState.id = 99;
    authState.role = 'ADMIN';
    vi.mocked(api.courseMembers).mockResolvedValue(rows);
    vi.mocked(api.assignCourseRole).mockResolvedValue(undefined);

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: 'TEACHER' } });
    fireEvent.click(within(row).getByRole('button', { name: '任命' }));

    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('设为课程教师'));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('自动转为助教'));
    await waitFor(() => expect(api.assignCourseRole).toHaveBeenCalledWith(1, 1, 'TEACHER'));
    await waitFor(() => expect(vi.mocked(api.courseMembers).mock.calls.length).toBeGreaterThanOrEqual(2));
  });
});

describe('CourseManagePage 助教只读（BUG-009）', () => {
  const rows = [
    { userId: 1, displayName: '小明', role: 'STUDENT' as const },
    { userId: 2, displayName: '李老师', role: 'TEACHER' as const },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
    authState.id = 9;
    authState.role = 'TA';
    vi.spyOn(window, 'confirm').mockReturnValue(true);
  });

  it('助教看到只读说明，且所有行的下拉、任命、移除都禁用', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(rows);

    renderAt('1');
    await screen.findByText('小明');

    expect(screen.getByText(/只读角色/)).toBeInTheDocument();

    const studentRow = screen.getByText('小明').closest('tr') as HTMLElement;
    expect(within(studentRow).getByRole('combobox')).toBeDisabled();
    expect(within(studentRow).getByRole('button', { name: '任命' })).toBeDisabled();
    expect(within(studentRow).queryByRole('button', { name: '移除' })).not.toBeInTheDocument();

    const teacherRow = screen.getByText('李老师').closest('tr') as HTMLElement;
    expect(within(teacherRow).getByRole('combobox')).toBeDisabled();
  });

  it('助教即使点不动按钮，也不会发出改派请求', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(rows);

    renderAt('1');
    await screen.findByText('小明');
    expect(api.assignCourseRole).not.toHaveBeenCalled();
  });
});
