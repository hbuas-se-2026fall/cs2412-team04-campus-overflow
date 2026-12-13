import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ReputationPage } from './ReputationPage';
import { api, ApiError } from '../api';
import { useAuth } from '../auth-context';

vi.mock('../api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api')>();
  return {
    ...actual,
    api: {
      reputation: vi.fn(),
      ledger: vi.fn(),
      updateProfile: vi.fn(),
    },
  };
});

vi.mock('../auth-context', () => ({
  useAuth: vi.fn(),
}));

const sampleProfile = {
  userId: 2,
  displayName: '小明',
  reputation: 15,
  availablePoints: 0,
  frozenPoints: 0,
  badges: [],
};

const sampleMe = {
  id: 2,
  username: '2023001',
  displayName: '小明',
  email: 'ming@campus.edu.cn',
  role: 'STUDENT' as const,
  verified: true,
  college: '计算机学院',
  className: '计科2301',
  courses: [],
};

describe('ReputationPage 个人资料（PB-41）', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.reputation).mockResolvedValue(sampleProfile);
    vi.mocked(api.ledger).mockResolvedValue({ items: [], total: 0, page: 1, size: 20 });
  });

  it('本人主页展示学院与班级，并可修改保存', async () => {
    const refresh = vi.fn().mockResolvedValue(undefined);
    vi.mocked(useAuth).mockReturnValue({
      me: sampleMe,
      loading: false,
      authError: false,
      login: vi.fn(),
      logout: vi.fn(),
      refresh,
    });
    vi.mocked(api.updateProfile).mockResolvedValue({
      ...sampleMe,
      college: '软件学院',
      className: '软工2302',
    });

    render(
      <MemoryRouter initialEntries={['/users/2/reputation']}>
        <Routes>
          <Route path="/users/:id/reputation" element={<ReputationPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByText('学院：计算机学院 · 班级：计科2301')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '编辑资料' }));
    fireEvent.change(screen.getByLabelText('学院'), { target: { value: '软件学院' } });
    fireEvent.change(screen.getByLabelText('班级'), { target: { value: '软工2302' } });
    fireEvent.click(screen.getByRole('button', { name: '保存资料' }));

    await waitFor(() =>
      expect(api.updateProfile).toHaveBeenCalledWith({ college: '软件学院', className: '软工2302' }),
    );
    expect(refresh).toHaveBeenCalled();
    expect(await screen.findByText('个人资料已更新')).toBeInTheDocument();
  });

  it('非法输入返回错误码时在页面给出提示', async () => {
    vi.mocked(useAuth).mockReturnValue({
      me: sampleMe,
      loading: false,
      authError: false,
      login: vi.fn(),
      logout: vi.fn(),
      refresh: vi.fn(),
    });
    vi.mocked(api.updateProfile).mockRejectedValue(
      new ApiError(422, 'ID-1008', '学院长度不能超过 50 个字符'),
    );

    render(
      <MemoryRouter initialEntries={['/users/2/reputation']}>
        <Routes>
          <Route path="/users/:id/reputation" element={<ReputationPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByRole('button', { name: '编辑资料' })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '编辑资料' }));
    fireEvent.click(screen.getByRole('button', { name: '保存资料' }));

    expect(await screen.findByText('学院长度不能超过 50 个字符')).toBeInTheDocument();
  });

  it('查看他人主页时不显示个人资料编辑入口', async () => {
    vi.mocked(useAuth).mockReturnValue({
      me: { ...sampleMe, id: 99 },
      loading: false,
      authError: false,
      login: vi.fn(),
      logout: vi.fn(),
      refresh: vi.fn(),
    });

    render(
      <MemoryRouter initialEntries={['/users/2/reputation']}>
        <Routes>
          <Route path="/users/:id/reputation" element={<ReputationPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByText('小明')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '编辑资料' })).not.toBeInTheDocument();
  });
});
