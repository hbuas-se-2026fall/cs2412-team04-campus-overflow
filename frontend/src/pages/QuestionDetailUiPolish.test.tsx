import { act, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api';
import { RichHtml } from '../components/RichHtml';
import type { QuestionDetail } from '../types';
import { QuestionDetailPage } from './QuestionDetailPage';

vi.mock('../auth-context', () => ({
  useAuth: () => ({ me: { id: 10, role: 'TEACHER', displayName: '王老师' } }),
}));

vi.mock('../components/BountyDialog', () => ({
  BountyDialog: () => <div data-testid="bounty-stub">该问题还没有悬赏。</div>,
}));

vi.mock('../api', () => ({
  api: {
    question: vi.fn(),
    related: vi.fn(),
    vote: vi.fn(),
    accept: vi.fn(),
    endorse: vi.fn(),
  },
}));

const detail: QuestionDetail = {
  id: 12,
  course: { id: 1, code: 'CS2001', name: '数据结构' },
  title: 'HashMap 容量为什么是 2 的幂',
  body: '```java\nint x = 1;\n```',
  bodyHtml: '<pre><code>int x = 1;</code></pre>',
  tags: ['java'],
  author: { id: 10, displayName: '王老师', role: 'TEACHER', verified: true },
  score: 4,
  myVote: 0,
  viewCount: 12,
  answerCount: 2,
  acceptedAnswerId: 202,
  createdAt: '2026-12-01T00:00:00Z',
  permissions: { canEdit: true, canDelete: true, canAccept: true, canManage: true },
  comments: [],
  answers: [
    {
      id: 201,
      body: 'AI 回答',
      bodyHtml: '<p>AI 参考内容</p>',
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
      id: 202,
      body: '人类最佳回答',
      bodyHtml: '<p>位运算等价取模</p>',
      author: { id: 2, displayName: '小红', role: 'STUDENT', verified: true },
      score: 5,
      accepted: true,
      myVote: 0,
      canEdit: false,
      aiGenerated: false,
      createdAt: '2026-12-10T01:02:00Z',
      comments: [],
    },
  ],
};

describe('详情页 UI 优化与代码块复制', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.related).mockResolvedValue([]);
  });

  it('悬赏面板独立于「编辑问题」按钮行，且已采纳回答置顶展示最佳答案徽标', async () => {
    vi.mocked(api.question).mockResolvedValue(detail);

    render(
      <MemoryRouter initialEntries={['/questions/12']}>
        <Routes>
          <Route path="/questions/:id" element={<QuestionDetailPage />} />
        </Routes>
      </MemoryRouter>,
    );

    const editBtn = await screen.findByRole('button', { name: '编辑问题' });
    const bounty = screen.getByTestId('bounty-stub');
    expect(editBtn.closest('.actions')).not.toContainElement(bounty);

    expect(screen.getByText('✔ 已采纳 · 最佳答案')).toBeInTheDocument();
    const answerEls = Array.from(document.querySelectorAll('[id^="answer-"]'));
    expect(answerEls.map((el) => el.id)).toEqual(['answer-202', 'answer-201']);
  });

  it('未采纳时「采纳此回答」「教师认证」拥有差异化样式类，代码块支持一键复制', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });
    const humanAns = detail.answers[1]!;
    vi.mocked(api.question).mockResolvedValue({
      ...detail,
      acceptedAnswerId: undefined,
      answers: [{ ...humanAns, accepted: false }],
    });

    render(
      <MemoryRouter initialEntries={['/questions/12']}>
        <Routes>
          <Route path="/questions/:id" element={<QuestionDetailPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByRole('button', { name: '采纳此回答' })).toHaveClass('btn-accept');
    expect(screen.getByRole('button', { name: '教师认证' })).toHaveClass('btn-endorse');

    const { container } = render(<RichHtml html="<pre><code>System.out.println(1);</code></pre>" />);
    const copyBtns = container.querySelectorAll('.copy-code-btn');
    expect(copyBtns).toHaveLength(1);
    const btn = copyBtns[0]!;
    await act(async () => {
      fireEvent.click(btn);
    });
    expect(writeText).toHaveBeenCalledWith('System.out.println(1);');
    expect(btn.textContent).toBe('已复制');
  });
});
