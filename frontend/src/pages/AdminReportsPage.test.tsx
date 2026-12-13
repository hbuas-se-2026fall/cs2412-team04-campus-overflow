import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminReportsPage } from './AdminReportsPage';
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
  return {
    ApiError,
    api: {
      adminReports: vi.fn(),
      adminReportStats: vi.fn(),
      handleReport: vi.fn(),
      feedbackReportAdvice: vi.fn(),
    },
  };
});

const report = {
  id: 1,
  targetType: 'QUESTION' as const,
  targetId: 7,
  questionId: 7,
  questionTitle: '举报烟测问题标题足够长',
  reporterId: 4,
  reporterName: '小明',
  targetAuthorId: 2,
  targetAuthorName: '王老师',
  reason: 'SPAM' as const,
  detail: '垃圾广告',
  status: 'PENDING' as const,
  createdAt: '2026-12-10T06:19:21Z',
  handledBy: null,
  handledByName: null,
  handledAt: null,
  resolution: null,
};

const renderPage = () =>
  render(
    <MemoryRouter>
      <AdminReportsPage />
    </MemoryRouter>,
  );

describe('AdminReportsPage 举报审核台', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.adminReportStats).mockResolvedValue({
      days: 7,
      total: 0,
      pending: 0,
      resolved: 0,
      dismissed: 0,
      byReason: {},
      reasonStats: [],
      avgHandlingMinutes: null,
      aiReady: 0,
      aiFailed: 0,
      aiAccepted: 0,
      aiOverridden: 0,
      topTargets: [],
    });
  });

  it('展示待处理举报并可处理', async () => {
    vi.mocked(api.adminReports).mockResolvedValue({ items: [report], total: 1, page: 1, size: 20 });
    vi.mocked(api.handleReport).mockResolvedValue(undefined);
    renderPage();

    expect(await screen.findByText('举报烟测问题标题足够长')).toBeInTheDocument();
    expect(screen.getByText('小明')).toBeInTheDocument();
    expect(screen.getByText('王老师')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: '处理' }));
    fireEvent.change(screen.getByLabelText('处理备注'), { target: { value: '已核实' } });
    fireEvent.click(screen.getByRole('button', { name: '标记已处理' }));

    await waitFor(() => expect(api.handleReport).toHaveBeenCalledWith(1, 'RESOLVE', '已核实'));
    expect(await screen.findByText(/已处理举报 #1/)).toBeInTheDocument();
  });

  it('展示 AI 建议并允许管理员采纳/推翻反馈', async () => {
    const withAdvice = {
      ...report,
      contentExcerpt: '举报时保存的内容快照',
      contentChanged: true,
      currentContentExcerpt: '举报后修改过的当前内容快照',
      aiAdvice: {
        status: 'READY' as const,
        suggestedReason: 'SPAM' as const,
        riskLevel: 'HIGH' as const,
        confidence: 0.78,
        summary: '疑似广告链接，建议人工核实',
        evidence: '内容包含短链接',
        model: 'RULE_V1',
        promptVersion: 'moderation-rule-v1',
        generatedAt: '2026-12-10T06:20:00Z',
        feedback: 'NONE' as const,
        feedbackBy: null,
        feedbackByName: null,
        feedbackAt: null,
        feedbackNote: null,
      },
    };
    vi.mocked(api.adminReports).mockResolvedValue({
      items: [withAdvice],
      total: 1,
      page: 1,
      size: 20,
    });
    vi.mocked(api.feedbackReportAdvice).mockResolvedValue(undefined);
    renderPage();

    expect(await screen.findByText(/AI：垃圾广告/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '处理' }));

    expect(await screen.findByText('AI 建议（仅供参考）')).toBeInTheDocument();
    expect(screen.getByText('疑似广告链接，建议人工核实')).toBeInTheDocument();
    expect(screen.getByText(/内容在举报后发生过修改/)).toBeInTheDocument();
    expect(screen.getByText('举报后修改过的当前内容快照')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '采纳建议' }));

    await waitFor(() => expect(api.feedbackReportAdvice).toHaveBeenCalledWith(1, 'ACCEPTED'));
    expect((await screen.findAllByText('已采纳 AI 建议')).length).toBeGreaterThan(0);
  });

  it('可以切换到已处理筛选', async () => {
    vi.mocked(api.adminReports).mockResolvedValue({ items: [], total: 0, page: 1, size: 20 });
    renderPage();
    await screen.findByText('没有待处理举报。');

    fireEvent.click(screen.getByRole('button', { name: '已处理' }));

    await waitFor(() => expect(api.adminReports).toHaveBeenCalledWith(1, 20, 'RESOLVED', 'time'));
  });

  it('加载失败显示重试', async () => {
    vi.mocked(api.adminReports).mockRejectedValue(new Error('boom'));
    renderPage();

    expect(await screen.findByText(/举报加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
  });
});
