import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminAuditPage } from './AdminAuditPage';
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

function entry(id: number) {
  return {
    id,
    createdAt: '2026-12-10T09:31:58Z',
    action: `ACTION_${id}`,
    actorId: 1,
    actorName: '系统管理员',
    targetType: 'COURSE',
    targetId: String(id),
    detail: `detail-${id}`,
  };
}

function pageOf(page: number, total = 40) {
  const start = (page - 1) * 20 + 1;
  const length = page * 20 <= total ? 20 : Math.max(0, total - (page - 1) * 20);
  return {
    items: Array.from({ length }, (_, i) => entry(start + i)),
    total,
    page,
    size: 20,
  };
}

const renderPage = (path = '/admin/audit') =>
  render(
    <MemoryRouter initialEntries={[path]}>
      <AdminAuditPage />
    </MemoryRouter>,
  );

describe('AdminAuditPage 完整审计页', () => {
  beforeEach(() => vi.clearAllMocks());

  it('加载第一页并展示分页信息', async () => {
    vi.mocked(api.adminAudit).mockResolvedValue(pageOf(1));
    renderPage();

    expect(await screen.findByText('ACTION_1')).toBeInTheDocument();
    expect(screen.getByText(/共 40 条/)).toBeInTheDocument();
    expect(screen.getAllByText(/第 1 \/ 2 页/).length).toBeGreaterThan(0);
    expect(screen.getByRole('link', { name: '返回用户管理' })).toHaveAttribute('href', '/admin');
    expect(api.adminAudit).toHaveBeenCalledWith(1, 20);
  });

  it('点下一页请求第二页', async () => {
    vi.mocked(api.adminAudit).mockImplementation((page = 1) => Promise.resolve(pageOf(page)));
    renderPage();
    await screen.findByText('ACTION_1');

    fireEvent.click(screen.getByRole('button', { name: '下一页' }));

    await waitFor(() => expect(api.adminAudit).toHaveBeenCalledWith(2, 20));
    expect(await screen.findByText('ACTION_21')).toBeInTheDocument();
    expect(screen.getAllByText(/第 2 \/ 2 页/).length).toBeGreaterThan(0);
  });

  it('空数据显示空态', async () => {
    vi.mocked(api.adminAudit).mockResolvedValue({ items: [], total: 0, page: 1, size: 20 });
    renderPage();

    expect(await screen.findByText('暂无审计记录。')).toBeInTheDocument();
  });

  it('加载失败显示错误，重试后恢复', async () => {
    vi.mocked(api.adminAudit).mockRejectedValueOnce(new Error('boom')).mockResolvedValueOnce(pageOf(1));
    renderPage();

    expect(await screen.findByText(/审计加载失败/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '重试' }));

    expect(await screen.findByText('ACTION_1')).toBeInTheDocument();
    expect(api.adminAudit).toHaveBeenCalledTimes(2);
  });

  it('URL 页码越界时收敛到最后一页', async () => {
    vi.mocked(api.adminAudit).mockImplementation((page = 1) => Promise.resolve(pageOf(page)));
    renderPage('/admin/audit?page=9');

    await waitFor(() => expect(api.adminAudit).toHaveBeenCalledWith(2, 20));
    expect(await screen.findByText('ACTION_21')).toBeInTheDocument();
  });

  it('输入页码跳转，越界时收敛到最后一页', async () => {
    vi.mocked(api.adminAudit).mockImplementation((page = 1) => Promise.resolve(pageOf(page)));
    renderPage();
    await screen.findByText('ACTION_1');

    const jumpInput = screen.getByLabelText('跳转页码');
    fireEvent.change(jumpInput, { target: { value: '99' } });
    fireEvent.submit(jumpInput.closest('form') as HTMLFormElement);

    await waitFor(() => expect(api.adminAudit).toHaveBeenCalledWith(2, 20));
    expect(await screen.findByText('ACTION_21')).toBeInTheDocument();
    expect(screen.getAllByText(/第 2 \/ 2 页/).length).toBeGreaterThan(0);
  });

  it('动作列显示中文名，title 保留原始动作码', async () => {
    vi.mocked(api.adminAudit).mockResolvedValue({
      items: [{ ...entry(1), action: 'COURSE_TEACHER_TRANSFERRED' }],
      total: 1,
      page: 1,
      size: 20,
    });
    renderPage();

    const table = await screen.findByRole('table');
    expect(within(table).getByText('课程教师改派')).toHaveAttribute('title', 'COURSE_TEACHER_TRANSFERRED');
  });

  it('按动作/操作人/时间筛选并回到第一页', async () => {
    vi.mocked(api.adminAudit).mockImplementation((page = 1) => Promise.resolve(pageOf(page)));
    renderPage('/admin/audit?page=2');
    await screen.findByText('ACTION_21');

    fireEvent.change(screen.getByLabelText('动作筛选'), { target: { value: 'LOGIN_SUCCESS' } });
    fireEvent.change(screen.getByLabelText('操作人筛选'), { target: { value: '系统管理员' } });
    fireEvent.change(screen.getByLabelText('开始时间'), { target: { value: '2026-12-10T09:00' } });
    fireEvent.change(screen.getByLabelText('结束时间'), { target: { value: '2026-12-10T10:00' } });
    fireEvent.submit(screen.getByLabelText('动作筛选').closest('form') as HTMLFormElement);

    await waitFor(() =>
      expect(api.adminAudit).toHaveBeenCalledWith(1, 20, {
        action: 'LOGIN_SUCCESS',
        actor: '系统管理员',
        from: new Date('2026-12-10T09:00').toISOString(),
        to: new Date('2026-12-10T10:00').toISOString(),
      }),
    );
  });

  it('筛选无结果时显示筛选空态', async () => {
    vi.mocked(api.adminAudit).mockResolvedValue({ items: [], total: 0, page: 1, size: 20 });
    renderPage('/admin/audit?action=LOGIN_SUCCESS');

    expect(await screen.findByText('没有符合条件的审计记录。')).toBeInTheDocument();
  });

  it('重置筛选后请求回到无筛选第一页', async () => {
    vi.mocked(api.adminAudit).mockImplementation((page = 1) => Promise.resolve(pageOf(page)));
    renderPage('/admin/audit?action=LOGIN_SUCCESS&actor=%E7%B3%BB%E7%BB%9F%E7%AE%A1%E7%90%86%E5%91%98');
    await screen.findByText('ACTION_1');

    fireEvent.click(screen.getByRole('button', { name: '重置' }));

    await waitFor(() => expect(api.adminAudit).toHaveBeenLastCalledWith(1, 20));
  });
});
