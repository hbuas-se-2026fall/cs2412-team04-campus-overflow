import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CourseManagePage } from './CourseManagePage';
import { api } from '../../api';

vi.mock('../../auth-context', () => ({
  // develop 的课程页已按角色控制「移出课程」入口，这里以教师身份渲染
  useAuth: () => ({ me: { id: 2, role: 'TEACHER' } }),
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
  { userId: 2, displayName: '李助教', role: 'TA' as const },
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
  });

  it('加载并展示成员列表与当前角色', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(members);

    renderAt('1');

    expect(await screen.findByText('小明')).toBeInTheDocument();
    expect(screen.getByText('李助教')).toBeInTheDocument();
    expect(api.courseMembers).toHaveBeenCalledWith(1);
    // 角色以中文展示（后端枚举是 STUDENT/TA/TEACHER）
    // 行内既有「当前角色」单元格，也有下拉里的同名选项，用 getAllByText 断言存在即可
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

  it('任命失败时展示后端业务码对应的中文提示', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(members);
    const { ApiError } = await import('../../api');
    vi.mocked(api.assignCourseRole).mockRejectedValue(new ApiError(403, 'ID-1014', 'forbidden'));

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: 'TEACHER' } });
    fireEvent.click(within(row).getByRole('button', { name: '任命' }));

    expect(await screen.findByText(/ID-1014|失败/)).toBeInTheDocument();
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
    { userId: 9, displayName: '王老师', role: 'TEACHER' as const },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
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

  it('移除失败（403/409）时展示后端中文错误，不静默吞掉', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(teacherMembers);
    const { ApiError } = await import('../../api');
    vi.mocked(api.removeCourseMember).mockRejectedValue(new ApiError(409, 'ID-1015', 'conflict'));

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.click(within(row).getByRole('button', { name: '移除' }));

    expect(await screen.findByText(/ID-1015|失败|冲突/)).toBeInTheDocument();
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
    vi.spyOn(window, 'confirm').mockReturnValue(true);
  });

  it('教师不能修改自己那一行的角色（下拉与任命都禁用，并说明原因）', async () => {
    // useAuth 默认 mock 的登录者是 id=2 的教师
    vi.mocked(api.courseMembers).mockResolvedValue(rows);

    renderAt('1');
    await screen.findByText('李老师');

    const selfRow = screen.getByText('李老师').closest('tr') as HTMLElement;
    expect(within(selfRow).getByRole('combobox')).toBeDisabled();
    expect(within(selfRow).getByRole('button', { name: '任命' })).toBeDisabled();
    expect(within(selfRow).getByText('不能修改自己的课程角色')).toBeInTheDocument();

    // 其他成员仍可操作
    const otherRow = screen.getByText('小明').closest('tr') as HTMLElement;
    expect(within(otherRow).getByRole('combobox')).not.toBeDisabled();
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
    // 关键：表格没有被「加载失败」覆盖，成员仍在
    expect(screen.getByText('李老师')).toBeInTheDocument();
    expect(screen.queryByText(/加载失败/)).not.toBeInTheDocument();
  });

  it('改派为教师后整体重载成员，保证不出现两个教师', async () => {
    vi.mocked(api.courseMembers).mockResolvedValue(rows);
    vi.mocked(api.assignCourseRole).mockResolvedValue(undefined);

    renderAt('1');
    await screen.findByText('小明');

    const row = screen.getByText('小明').closest('tr') as HTMLElement;
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: 'TEACHER' } });
    fireEvent.click(within(row).getByRole('button', { name: '任命' }));

    await waitFor(() => expect(api.assignCourseRole).toHaveBeenCalledWith(1, 1, 'TEACHER'));
    // 改为教师走重载路径：courseMembers 至少被调用两次（首载 + 改派后）
    await waitFor(() => expect(vi.mocked(api.courseMembers).mock.calls.length).toBeGreaterThanOrEqual(2));
  });
});
