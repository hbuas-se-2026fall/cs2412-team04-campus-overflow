import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ReportButton } from './ReportButton';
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
  return { ApiError, api: { createReport: vi.fn(), precheckReport: vi.fn() } };
});

describe('ReportButton 举报入口', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.precheckReport).mockResolvedValue({ alreadyPending: false, sameTargetPendingCount: 1 });
  });

  it('提交原因与说明并显示已举报', async () => {
    vi.mocked(api.createReport).mockResolvedValue({ id: 1 });
    render(<ReportButton targetType="ANSWER" targetId={9} />);

    fireEvent.click(screen.getByRole('button', { name: '举报' }));
    fireEvent.change(screen.getByLabelText('举报原因'), { target: { value: 'ABUSE' } });
    fireEvent.change(screen.getByLabelText('举报说明'), { target: { value: '人身攻击' } });
    fireEvent.click(screen.getByRole('button', { name: '提交举报' }));

    await waitFor(() =>
      expect(api.createReport).toHaveBeenCalledWith({
        targetType: 'ANSWER',
        targetId: 9,
        reason: 'ABUSE',
        detail: '人身攻击',
      }),
    );
    expect(await screen.findByRole('button', { name: '已举报' })).toBeDisabled();
  });

  it('已有待处理举报时提示并禁止重复提交', async () => {
    vi.mocked(api.precheckReport).mockResolvedValue({ alreadyPending: true, sameTargetPendingCount: 2 });
    render(<ReportButton targetType="ANSWER" targetId={9} />);

    fireEvent.click(screen.getByRole('button', { name: '举报' }));

    expect(await screen.findByText(/已经举报过该内容/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '提交举报' })).toBeDisabled();
  });

  it('失败时保留弹窗并显示错误', async () => {
    vi.mocked(api.createReport).mockRejectedValue(new Error('boom'));
    render(<ReportButton targetType="QUESTION" targetId={7} />);

    fireEvent.click(screen.getByRole('button', { name: '举报' }));
    fireEvent.click(screen.getByRole('button', { name: '提交举报' }));

    expect(await screen.findByText(/举报失败/)).toBeInTheDocument();
    expect(screen.getByRole('dialog', { name: '举报内容' })).toBeInTheDocument();
  });
});
