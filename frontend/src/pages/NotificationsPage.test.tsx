import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NotificationsPage } from './NotificationsPage';
import { api } from '../api';

// errors.ts 的 errorMessage 会做 `e instanceof ApiError`，mock 必须带上 ApiError，
// 否则错误路径抛 TypeError、组件树被卸载（表现为找不到错误文案）。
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
      notifications: vi.fn(),
      unreadCount: vi.fn(),
      readOne: vi.fn(),
      readAll: vi.fn(),
    },
  };
});

const unreadNotification = {
  id: 1,
  type: 'ANSWER_RECEIVED',
  title: '有人回答了你的问题',
  link: '/questions/1',
  read: false,
  createdAt: '2026-11-29T00:00:00Z',
};

describe('NotificationsPage 分页与失败态', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('还有下一页时显示「加载更多」，追加后按 id 去重', async () => {
    vi.mocked(api.unreadCount).mockResolvedValue({ count: 2 });
    vi.mocked(api.notifications)
      .mockResolvedValueOnce({ items: [unreadNotification], total: 2, page: 1, size: 20 })
      // 第二页返回同一条 + 一条新的，模拟 offset 分页重叠
      .mockResolvedValueOnce({
        items: [unreadNotification, { ...unreadNotification, id: 2, title: '第二条通知' }],
        total: 2,
        page: 2,
        size: 20,
      });

    render(
      <MemoryRouter>
        <NotificationsPage />
      </MemoryRouter>,
    );

    const more = await screen.findByRole('button', { name: /加载更多/ });
    fireEvent.click(more);

    expect(await screen.findByText('第二条通知')).toBeInTheDocument();
    // 重复的 id=1 只保留一条
    expect(screen.getAllByText('有人回答了你的问题')).toHaveLength(1);
  });

  it('列表加载失败时展示错误，而不是空白页', async () => {
    vi.mocked(api.unreadCount).mockResolvedValue({ count: 0 });
    vi.mocked(api.notifications).mockRejectedValue(new Error('boom'));

    render(
      <MemoryRouter>
        <NotificationsPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText(/加载失败/)).toBeInTheDocument();
  });

  it('标记已读失败时提示重试，且不把该条本地标成已读', async () => {
    vi.mocked(api.unreadCount).mockResolvedValue({ count: 1 });
    vi.mocked(api.notifications).mockResolvedValue({
      items: [unreadNotification],
      total: 1,
      page: 1,
      size: 20,
    });
    vi.mocked(api.readOne).mockRejectedValue(new Error('boom'));

    render(
      <MemoryRouter>
        <NotificationsPage />
      </MemoryRouter>,
    );

    fireEvent.click(await screen.findByRole('button', { name: '标为已读' }));
    expect(await screen.findByText(/标记已读失败，请重试/)).toBeInTheDocument();
    // 仍然是未读状态（按钮还在）
    expect(screen.getByRole('button', { name: '标为已读' })).toBeInTheDocument();
  });
});

describe('NotificationsPage 未读与已读', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('未读数取服务端 unread-count，单条已读后立即减一', async () => {
    vi.mocked(api.notifications).mockResolvedValue({
      items: [unreadNotification],
      total: 1,
      page: 1,
      size: 20,
    });
    vi.mocked(api.unreadCount).mockResolvedValueOnce({ count: 2 }).mockResolvedValue({ count: 1 });
    vi.mocked(api.readOne).mockResolvedValue();

    render(
      <MemoryRouter>
        <NotificationsPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText('2 条未读')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '标为已读' }));

    await waitFor(() => expect(api.readOne).toHaveBeenCalledWith(1));
    expect(await screen.findByText('1 条未读')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '标为已读' })).not.toBeInTheDocument();
  });

  it('全部标记为已读后刷新列表并把角标归零', async () => {
    vi.mocked(api.notifications)
      .mockResolvedValueOnce({ items: [unreadNotification], total: 1, page: 1, size: 20 })
      .mockResolvedValueOnce({
        items: [{ ...unreadNotification, read: true }],
        total: 1,
        page: 1,
        size: 20,
      });
    vi.mocked(api.unreadCount).mockResolvedValueOnce({ count: 1 }).mockResolvedValue({ count: 0 });
    vi.mocked(api.readAll).mockResolvedValue({ updated: 1 });

    render(
      <MemoryRouter>
        <NotificationsPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText('1 条未读')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '全部标记为已读' }));

    await waitFor(() => expect(api.readAll).toHaveBeenCalled());
    expect(await screen.findByText('全部已读')).toBeInTheDocument();
  });
});
