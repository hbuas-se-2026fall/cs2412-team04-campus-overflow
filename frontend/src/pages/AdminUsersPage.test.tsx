import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminUsersPage } from './AdminUsersPage';
import { api } from '../api';

vi.mock('../auth-context', () => ({
  useAuth: () => ({ me: { id: 99, role: 'ADMIN' } }),
}));

vi.mock('../api', () => {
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
      adminUsers: vi.fn(),
      verifyUser: vi.fn(),
      changeRole: vi.fn(),
      disableUser: vi.fn(),
      createStaff: vi.fn(),
      adminAudit: vi.fn(),
    },
  };
});

describe('AdminUsersPage 禁用账号', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.adminAudit).mockResolvedValue({ items: [], total: 0, page: 1, size: 20 });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('对已认证用户显示禁用按钮，确认后调用 disableUser 并提示会话失效', async () => {
    vi.mocked(api.adminUsers).mockResolvedValue({
      items: [
        {
          id: 1,
          maskedUsername: 'seed***26',
          displayName: 'SeedUser',
          role: 'STUDENT',
          verified: true,
          status: 'ACTIVE',
          college: '计算机工程学院',
          className: '计科2301',
          createdAt: '2026-11-27T00:00:00Z',
        },
      ],
      total: 1,
      page: 1,
      size: 20,
    });
    vi.mocked(api.disableUser).mockResolvedValue(undefined);
    vi.spyOn(window, 'confirm').mockReturnValue(true);

    render(
      <MemoryRouter>
        <AdminUsersPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText('SeedUser')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '永久封禁' }));

    await waitFor(() => expect(api.disableUser).toHaveBeenCalledWith(1));
    expect(await screen.findByText(/已永久封禁 SeedUser/)).toBeInTheDocument();
  });

  it('已禁用账号显示状态且不再提供操作按钮', async () => {
    vi.mocked(api.adminUsers).mockResolvedValue({
      items: [
        {
          id: 2,
          maskedUsername: 'test***nt',
          displayName: 'TestStudent',
          role: 'STUDENT',
          verified: false,
          status: 'DISABLED',
          college: '计算机工程学院',
          className: '计科2301',
          createdAt: '2026-11-27T00:00:00Z',
        },
      ],
      total: 1,
      page: 1,
      size: 20,
    });

    render(
      <MemoryRouter>
        <AdminUsersPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText('TestStudent')).toBeInTheDocument();
    expect(screen.getByText('已禁用')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '永久封禁' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '认证' })).not.toBeInTheDocument();
  });

  it('AI 系统账号只读，不提供改角色或封禁操作', async () => {
    vi.mocked(api.adminUsers).mockResolvedValue({
      items: [
        {
          id: -100,
          maskedUsername: 'ai***nt',
          displayName: 'AI助教',
          role: 'AI',
          verified: true,
          status: 'ACTIVE',
          college: null,
          className: null,
          createdAt: '2026-11-27T00:00:00Z',
        },
      ],
      total: 1,
      page: 1,
      size: 20,
    });

    render(
      <MemoryRouter>
        <AdminUsersPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText('系统账号')).toBeInTheDocument();
    expect(screen.getAllByText('AI助教').length).toBeGreaterThan(0);
    expect(screen.queryByLabelText('AI助教 的角色')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '永久封禁' })).not.toBeInTheDocument();
  });

  it('认证待认证用户时调用 verifyUser 并提示成功', async () => {
    vi.mocked(api.adminUsers).mockResolvedValue({
      items: [
        {
          id: 3,
          maskedUsername: 'pend***er',
          displayName: 'PendingUser',
          role: 'STUDENT',
          verified: false,
          status: 'ACTIVE',
          college: '计算机工程学院',
          className: '计科2301',
          createdAt: '2026-11-27T00:00:00Z',
        },
      ],
      total: 1,
      page: 1,
      size: 20,
    });
    vi.mocked(api.verifyUser).mockResolvedValue(undefined);

    render(
      <MemoryRouter>
        <AdminUsersPage />
      </MemoryRouter>,
    );
    fireEvent.click(await screen.findByRole('button', { name: '认证' }));

    await waitFor(() => expect(api.verifyUser).toHaveBeenCalledWith(3));
    expect(await screen.findByText(/已认证 PendingUser/)).toBeInTheDocument();
  });

  it('改角色时调用 changeRole 并提示新角色', async () => {
    vi.mocked(api.adminUsers).mockResolvedValue({
      items: [
        {
          id: 4,
          maskedUsername: 'seed***26',
          displayName: 'SeedUser',
          role: 'STUDENT',
          verified: true,
          status: 'ACTIVE',
          college: '计算机工程学院',
          className: '计科2301',
          createdAt: '2026-11-27T00:00:00Z',
        },
      ],
      total: 1,
      page: 1,
      size: 20,
    });
    vi.mocked(api.changeRole).mockResolvedValue(undefined);

    render(
      <MemoryRouter>
        <AdminUsersPage />
      </MemoryRouter>,
    );
    const select = await screen.findByLabelText('SeedUser 的角色');
    fireEvent.change(select, { target: { value: 'TA' } });
    fireEvent.click(screen.getByRole('button', { name: '改角色' }));

    await waitFor(() => expect(api.changeRole).toHaveBeenCalledWith(4, 'TA'));
    expect(await screen.findByText(/已将 SeedUser 的角色改为助教/)).toBeInTheDocument();
  });

  it('创建教职工时提交完整字段并提示成功', async () => {
    vi.mocked(api.adminUsers).mockResolvedValue({ items: [], total: 0, page: 1, size: 20 });
    vi.mocked(api.createStaff).mockResolvedValue({ id: 9 });

    render(
      <MemoryRouter>
        <AdminUsersPage />
      </MemoryRouter>,
    );
    fireEvent.change(await screen.findByLabelText('工号'), { target: { value: 'T9001' } });
    fireEvent.change(screen.getByLabelText('姓名'), { target: { value: '测试教师' } });
    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 't9001@campus.edu.cn' } });
    fireEvent.change(screen.getByLabelText('初始密码'), { target: { value: 'abcd1234' } });
    fireEvent.change(screen.getByLabelText('学院（可选）'), { target: { value: '计算机工程学院' } });
    fireEvent.click(screen.getByRole('button', { name: '创建账号' }));

    await waitFor(() =>
      expect(api.createStaff).toHaveBeenCalledWith({
        username: 'T9001',
        displayName: '测试教师',
        email: 't9001@campus.edu.cn',
        password: 'abcd1234',
        role: 'TEACHER',
        college: '计算机工程学院',
      }),
    );
    expect(await screen.findByText('教职工账号已创建')).toBeInTheDocument();
  });
});
