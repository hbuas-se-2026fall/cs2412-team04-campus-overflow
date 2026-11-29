import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NotificationsPage } from './NotificationsPage';
import { api } from '../api';

vi.mock('../api', () => ({
  api: {
    notifications: vi.fn(),
    unreadCount: vi.fn(),
    readOne: vi.fn(),
    readAll: vi.fn(),
  },
}));

const unreadNotification = {
  id: 1,
  type: 'ANSWER_RECEIVED',
  title: '有人回答了你的问题',
  link: '/questions/1',
  read: false,
  createdAt: '2026-11-29T00:00:00Z',
};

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
