import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminAuditPanel } from './AdminAuditPanel';
import { api } from '../api';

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
  return { ApiError, api: { adminAudit: vi.fn() } };
});

const entry = {
  id: 1,
  createdAt: '2026-12-10T09:31:58Z',
  action: 'COURSE_TEACHER_TRANSFERRED',
  actorId: 1,
  actorName: '系统管理员',
  targetType: 'COURSE',
  targetId: '1',
  detail: 'teacher 2 -> 3',
};

describe('AdminAuditPanel 最近审计', () => {
  beforeEach(() => vi.clearAllMocks());

  it('加载并展示最近审计', async () => {
    vi.mocked(api.adminAudit).mockResolvedValue({ items: [entry], total: 1, page: 1, size: 20 });
    render(
      <MemoryRouter>
        <AdminAuditPanel />
      </MemoryRouter>,
    );

    const actionCell = await screen.findByText('课程教师改派');
    expect(actionCell).toHaveAttribute('title', 'COURSE_TEACHER_TRANSFERRED');
    expect(screen.getByText('系统管理员（1）')).toBeInTheDocument();
    expect(screen.getByText('COURSE #1')).toBeInTheDocument();
    expect(screen.getByText('teacher 2 -> 3')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '查看全部' })).toHaveAttribute('href', '/admin/audit');
    expect(api.adminAudit).toHaveBeenCalledWith(1, 20);
  });

  it('空数据给出空态', async () => {
    vi.mocked(api.adminAudit).mockResolvedValue({ items: [], total: 0, page: 1, size: 20 });
    render(
      <MemoryRouter>
        <AdminAuditPanel />
      </MemoryRouter>,
    );

    expect(await screen.findByText('暂无审计记录。')).toBeInTheDocument();
  });

  it('加载失败显示重试，不静默空白', async () => {
    vi.mocked(api.adminAudit).mockRejectedValue(new Error('boom'));
    render(
      <MemoryRouter>
        <AdminAuditPanel />
      </MemoryRouter>,
    );

    expect(await screen.findByText(/审计加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    await waitFor(() => expect(api.adminAudit).toHaveBeenCalled());
  });
});
