import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api';
import { QuestionListPage } from './QuestionListPage';

vi.mock('../auth-context', () => ({
  useAuth: () => ({
    me: {
      id: 1,
      role: 'STUDENT',
      displayName: '小明',
      courses: [{ id: 1, code: 'CS2001', name: '数据结构', term: '2026秋', teacherName: '王老师' }],
    },
  }),
}));

vi.mock('../api', () => ({
  api: {
    questions: vi.fn(),
    search: vi.fn(),
    popularTags: vi.fn(),
    courses: vi.fn(),
  },
}));

const samplePage = {
  items: [
    {
      id: 7,
      title: '红黑树插入修复思路',
      excerpt: '插入双红冲突时的变色与左旋右旋判断。',
      tags: ['java', '红黑树'],
      courseId: 1,
      author: { id: 1, displayName: '小明', role: 'STUDENT', verified: true },
      score: 3,
      answerCount: 1,
      viewCount: 10,
      accepted: true,
      bountyOpen: false,
      createdAt: '2026-12-06T10:00:00Z',
    },
  ],
  total: 1,
  page: 1,
  size: 20,
};

describe('QuestionListPage 分段排序与课程快捷筛选', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.popularTags).mockResolvedValue([{ name: 'java', questionCount: 3 }]);
    vi.mocked(api.questions).mockResolvedValue(samplePage);
    vi.mocked(api.search).mockResolvedValue(samplePage);
    vi.mocked(api.courses).mockResolvedValue([]);
  });

  it('点击分段排序标签「得分最高」直接按 hot 检索，并在右侧展示「我的课程」入口', async () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <QuestionListPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText('红黑树插入修复思路')).toBeInTheDocument();
    expect(screen.getByText('我的课程')).toBeInTheDocument();
    expect(screen.getByText('CS2001')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('tab', { name: '得分最高' }));

    await waitFor(() =>
      expect(api.search).toHaveBeenLastCalledWith('', expect.objectContaining({ sort: 'hot', page: 1 })),
    );
  });

  it('带有 ?courseId=1 时展示可读课程名而不是裸数字编号', async () => {
    render(
      <MemoryRouter initialEntries={['/?courseId=1']}>
        <QuestionListPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText(/课程：CS2001 数据结构/)).toBeInTheDocument();
    expect(screen.queryByText(/课程 #1/)).not.toBeInTheDocument();
  });
});
