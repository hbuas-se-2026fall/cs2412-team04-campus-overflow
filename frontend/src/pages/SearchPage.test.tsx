import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { SearchPage } from './SearchPage';
import { api } from '../api';

// errors.ts 里用了 `e instanceof ApiError`，mock 必须把 ApiError 一起导出，
// 否则错误路径会抛 TypeError，整个组件树直接卸载（表现为「找不到错误文案」）。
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
      search: vi.fn(),
      popularTags: vi.fn(),
    },
  };
});

const hit = {
  id: 7,
  title: '红黑树插入后为什么必须旋转？',
  excerpt: '课上讲到红黑树插入后要做变色和旋转',
  tags: ['数据结构', '红黑树'],
  courseId: 1,
  author: { id: 1, displayName: '小明', role: 'STUDENT', verified: true },
  score: 3,
  answerCount: 2,
  accepted: true,
  bountyOpen: true,
  createdAt: '2026-11-29T00:00:00Z',
};

const page1 = { items: [hit], total: 1, page: 1, size: 20 };

function renderAt(url: string) {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <SearchPage />
    </MemoryRouter>,
  );
}

describe('SearchPage 搜索 / 筛选 / 排序', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.popularTags).mockResolvedValue([{ name: 'java', questionCount: 3 }]);
  });

  it('按 URL 关键词调用搜索并渲染结果（含已采纳与悬赏标识）', async () => {
    vi.mocked(api.search).mockResolvedValue(page1);

    renderAt('/search?q=红黑树');

    expect((await screen.findAllByText('红黑树插入后为什么必须旋转？')).length).toBeGreaterThan(0);
    expect(screen.getByText('已采纳')).toBeInTheDocument();
    expect(screen.getByText('💰 悬赏中')).toBeInTheDocument();
    expect(api.search).toHaveBeenCalledWith('红黑树', expect.objectContaining({ page: 1, size: 20 }));
  });

  it('勾选「仅看未回答」后带上 unanswered=true 重新搜索', async () => {
    vi.mocked(api.search).mockResolvedValue(page1);

    renderAt('/search?q=红黑树');
    await screen.findAllByText('红黑树插入后为什么必须旋转？');

    fireEvent.click(screen.getByLabelText('仅看未回答'));

    await waitFor(() =>
      expect(api.search).toHaveBeenLastCalledWith('红黑树', expect.objectContaining({ unanswered: true })),
    );
    // 已选筛选以 chip 形式回显（勾选框 label 与 chip 都会出现该文案）
    expect((await screen.findAllByText('仅看未回答')).length).toBeGreaterThan(1);
  });

  it('切换排序会把 sort 参数传给后端', async () => {
    vi.mocked(api.search).mockResolvedValue(page1);

    renderAt('/search?q=红黑树');
    await screen.findAllByText('红黑树插入后为什么必须旋转？');

    fireEvent.change(screen.getByRole('combobox'), { target: { value: 'hot' } });

    await waitFor(() =>
      expect(api.search).toHaveBeenLastCalledWith('红黑树', expect.objectContaining({ sort: 'hot' })),
    );
  });

  it('URL 里 page 非法（page=abc）时按第 1 页请求，而不是发 NaN', async () => {
    vi.mocked(api.search).mockResolvedValue(page1);

    renderAt('/search?q=红黑树&page=abc');
    await screen.findAllByText('红黑树插入后为什么必须旋转？');

    expect(api.search).toHaveBeenLastCalledWith('红黑树', expect.objectContaining({ page: 1 }));
  });

  it('搜索失败显示错误与重试；重试会再次请求', async () => {
    // 先全失败（避免首次请求被第二次覆盖），点重试前再切成成功
    vi.mocked(api.search).mockRejectedValue(new Error('boom'));

    renderAt('/search?q=红黑树');

    expect(await screen.findByText(/搜索失败/)).toBeInTheDocument();
    vi.mocked(api.search).mockResolvedValue(page1);
    fireEvent.click(screen.getByRole('button', { name: '重试' }));

    expect((await screen.findAllByText('红黑树插入后为什么必须旋转？')).length).toBeGreaterThan(0);
  });

  it('有筛选但无结果时，空态提示「清除筛选条件」而不是「输入关键词开始搜索」', async () => {
    vi.mocked(api.search).mockResolvedValue({ items: [], total: 0, page: 1, size: 20 });

    renderAt('/search?q=不存在的词');

    expect(await screen.findByText('没有找到匹配的问题。')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '清除筛选条件' })).toBeInTheDocument();
  });

  it('热门标签加载失败时给失败态与重试，而不是静默空白', async () => {
    vi.mocked(api.search).mockResolvedValue(page1);
    vi.mocked(api.popularTags).mockRejectedValueOnce(new Error('tags down'));

    renderAt('/search?q=红黑树');

    expect(await screen.findByText('热门标签加载失败')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
  });

  it('侧栏「回答最多」不再被误叫「相关问题」', async () => {
    vi.mocked(api.search).mockResolvedValue(page1);

    renderAt('/search?q=红黑树');
    await screen.findAllByText('红黑树插入后为什么必须旋转？');

    expect(screen.getByText('回答最多')).toBeInTheDocument();
    expect(screen.queryByText('相关问题')).not.toBeInTheDocument();
  });
});
