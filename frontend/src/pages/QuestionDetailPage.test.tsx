import { act, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api';
import type { QuestionDetail } from '../types';
import { QuestionDetailPage } from './QuestionDetailPage';

vi.mock('../auth-context', () => ({
  useAuth: () => ({ me: { id: 10, role: 'TEACHER', displayName: '王老师' } }),
}));

vi.mock('../components/BountyDialog', () => ({
  BountyDialog: () => null,
}));

vi.mock('../api', () => ({
  api: {
    question: vi.fn(),
    related: vi.fn(),
    vote: vi.fn(),
    accept: vi.fn(),
    endorse: vi.fn(),
    answer: vi.fn(),
  },
}));

function buildQuestion(overrides: Partial<QuestionDetail> = {}): QuestionDetail {
  return {
    id: 42,
    course: { id: 1, code: 'CS2001', name: '数据结构' },
    title: '红黑树插入修复为什么需要两次旋转',
    body: '正文内容测试至少二十个字用于触发问题详情渲染。',
    bodyHtml: '<p>正文内容测试至少二十个字用于触发问题详情渲染。</p>',
    tags: ['java', 'algorithm'],
    author: { id: 10, displayName: '王老师', role: 'TEACHER', verified: true },
    score: 2,
    myVote: 0,
    viewCount: 5,
    answerCount: 0,
    createdAt: '2026-12-01T00:00:00Z',
    permissions: { canEdit: true, canDelete: true, canAccept: true, canManage: true },
    answers: [],
    comments: [],
    ...overrides,
  };
}

function renderDetail(initialEntry: string | { pathname: string; state?: unknown } = '/questions/42') {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <Routes>
        <Route path="/questions/:id" element={<QuestionDetailPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('QuestionDetailPage AI 参考回答展示与自动轮询', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.related).mockResolvedValue([]);
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('AI 回答展示专属参考横幅与标识，并禁用投票、采纳和教师认证按钮', async () => {
    vi.mocked(api.question).mockResolvedValue(
      buildQuestion({
        answerCount: 2,
        answers: [
          {
            id: 101,
            body: 'AI 给出的参考排查步骤内容。',
            bodyHtml: '<p>AI 给出的参考排查步骤内容。</p>',
            author: { id: -100, displayName: 'AI助教', role: 'AI', verified: true },
            score: 0,
            accepted: false,
            myVote: 0,
            canEdit: false,
            aiGenerated: true,
            createdAt: '2026-12-10T01:00:00Z',
            comments: [],
          },
          {
            id: 102,
            body: '同学补充的人工详细解答。',
            bodyHtml: '<p>同学补充的人工详细解答。</p>',
            author: { id: 2, displayName: '小明', role: 'STUDENT', verified: true },
            score: 3,
            accepted: false,
            myVote: 0,
            canEdit: false,
            aiGenerated: false,
            createdAt: '2026-12-10T01:05:00Z',
            comments: [],
          },
        ],
      }),
    );

    renderDetail();

    expect(await screen.findByText('AI 参考回答')).toBeInTheDocument();
    expect(screen.getByText(/智谱 GLM 助教自动生成/)).toBeInTheDocument();

    const aiCard = document.getElementById('answer-101') as HTMLElement;
    expect(aiCard.className).toContain('is-ai-answer');
    const aiButtons = Array.from(aiCard.querySelectorAll('button'));
    expect(aiButtons.find((b) => b.textContent === '▲')).toBeDisabled();
    expect(aiButtons.find((b) => b.textContent === '▼')).toBeDisabled();
    expect(aiCard.textContent).not.toContain('采纳此回答');
    expect(aiCard.textContent).not.toContain('教师认证');

    const humanCard = document.getElementById('answer-102') as HTMLElement;
    expect(humanCard.textContent).toContain('采纳此回答');
    expect(humanCard.textContent).toContain('教师认证');
  });

  it('刚提交的问题在短窗口内静默轮询刷新，AI 回答出现后自动展示并停止等待提示', async () => {
    vi.useFakeTimers();
    const initial = buildQuestion({ answerCount: 0, answers: [] });
    const withAi = buildQuestion({
      answerCount: 1,
      answers: [
        {
          id: 201,
          body: '异步生成完成的 AI 参考回答。',
          bodyHtml: '<p>异步生成完成的 AI 参考回答。</p>',
          author: { id: -100, displayName: 'AI助教', role: 'AI', verified: true },
          score: 0,
          accepted: false,
          myVote: 0,
          canEdit: false,
          aiGenerated: true,
          createdAt: '2026-12-10T02:00:02Z',
          comments: [],
        },
      ],
    });
    vi.mocked(api.question).mockResolvedValueOnce(initial).mockResolvedValueOnce(withAi);

    renderDetail({ pathname: '/questions/42', state: { justAsked: true } });

    await act(async () => {
      await Promise.resolve();
    });
    expect(screen.getByText(/AI 助教正在生成参考解答/)).toBeInTheDocument();

    await act(async () => {
      vi.advanceTimersByTime(3000);
      await Promise.resolve();
    });

    expect(screen.getByText('AI 参考回答')).toBeInTheDocument();
    expect(screen.queryByText(/AI 助教正在生成参考解答/)).not.toBeInTheDocument();
    expect(api.question).toHaveBeenCalledTimes(2);
    expect(api.question).toHaveBeenNthCalledWith(2, 42, false);
  });
});
