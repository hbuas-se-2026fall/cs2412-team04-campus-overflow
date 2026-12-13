import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../api';
import { useAuth } from '../auth-context';
import { errorMessage } from '../errors';
import type { Course, Page, QuestionSummary, SearchResult } from '../types';
import { QuestionMain, QuestionRow } from '../components/QuestionRow';
import { PAGE_SIZE, clampPage } from '../lib/paging';

const SORT_OPTIONS = [
  { value: 'newest', label: '最新' },
  { value: 'active', label: '最近活跃' },
  { value: 'hot', label: '得分最高' },
  { value: 'relevance', label: '相关度' },
] as const;

export function QuestionListPage() {
  const { me } = useAuth();
  const [data, setData] = useState<Page<QuestionSummary | SearchResult> | null>(null);
  const [tags, setTags] = useState<{ name: string; questionCount: number }[]>([]);
  const [courseCatalog, setCourseCatalog] = useState<Course[]>([]);
  // 审计：热门标签失败被静默吞掉，侧栏空白与「没有标签」无法区分
  const [tagsError, setTagsError] = useState(false);
  const [tagsReloadKey, setTagsReloadKey] = useState(0);
  const [keyword, setKeyword] = useState('');
  const [activeTag, setActiveTag] = useState<string | undefined>();
  const [sort, setSort] = useState('newest');
  const [unanswered, setUnanswered] = useState(false);
  const [page, setPage] = useState(1);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  // 重试计数器：state 变化才会重新触发下面的 effect（FE-05：setPage(p => p) 不会触发）
  const [reloadKey, setReloadKey] = useState(0);
  // 从 URL 读取 courseId：CourseCard 的「查看课程问题」会带 ?courseId=xx 跳转（FE-02）
  const [searchParams] = useSearchParams();
  const courseIdParam = searchParams.get('courseId');
  // 审计：?courseId=abc 会变成 courseId=NaN 发给后端，这里只接受正整数
  const parsedCourse = courseIdParam === null ? Number.NaN : Number(courseIdParam);
  const courseId = Number.isInteger(parsedCourse) && parsedCourse > 0 ? parsedCourse : undefined;

  useEffect(() => {
    api
      .popularTags()
      .then((list) => {
        setTags(list);
        setTagsError(false);
      })
      .catch(() => setTagsError(true));
  }, [tagsReloadKey]);

  // 带有 ?courseId= 时解析可读课程名，避免只展示「课程 #1」
  useEffect(() => {
    if (courseId === undefined) return;
    if (me?.courses?.some((c) => c.id === courseId)) return;
    if (courseCatalog.some((c) => c.id === courseId)) return;
    api
      .courses()
      .then(setCourseCatalog)
      .catch(() => undefined);
  }, [courseId, me, courseCatalog]);

  const activeCourse =
    courseId === undefined
      ? undefined
      : (me?.courses?.find((c) => c.id === courseId) ?? courseCatalog.find((c) => c.id === courseId));

  // 筛选条件变化时回到第 1 页，避免停在越界页码上看到空白
  useEffect(() => {
    setPage(1);
  }, [keyword, activeTag, sort, unanswered]);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError('');
    const searching = keyword.trim() !== '' || activeTag || unanswered || sort !== 'newest';
    const promise = searching
      ? api.search(keyword.trim(), { tag: activeTag, sort, unanswered, page, courseId })
      : api.questions(page, courseId, PAGE_SIZE);
    promise
      .then((r) => {
        if (!cancelled) {
          setData(r);
          setLoading(false);
        }
      })
      .catch((e: unknown) => {
        if (!cancelled) {
          setError(errorMessage(e));
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [keyword, activeTag, sort, unanswered, page, courseId, reloadKey]);

  const totalPages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  // 审计：数据变少后停在越界页只看到空列表；收敛到最后一页
  const boundedPage = data ? clampPage(page, data.total, data.size) : page;
  const busy = loading || (keyword.trim() !== '' && data === null);

  return (
    <div className="layout">
      <section>
        <div className="toolbar">
          <input
            placeholder="搜索问题（支持中文全文检索）"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
          />
          {me && (
            <Link className="primary" to="/ask">
              我要提问
            </Link>
          )}
        </div>

        <div className="filter-bar">
          <div className="sort-tabs" role="tablist" aria-label="排序方式">
            {SORT_OPTIONS.map((opt) => (
              <button
                key={opt.value}
                type="button"
                role="tab"
                aria-selected={sort === opt.value}
                className={`sort-tab ${sort === opt.value ? 'active' : ''}`}
                onClick={() => setSort(opt.value)}
              >
                {opt.label}
              </button>
            ))}
          </div>
          <label className="check">
            <input type="checkbox" checked={unanswered} onChange={(e) => setUnanswered(e.target.checked)} />
            仅看未回答
          </label>
        </div>

        {/* 审计 P-52：显示可读课程名，支持一键清除 */}
        {courseId !== undefined && (
          <div className="active-filters">
            <span className="filter-chip">
              课程：{activeCourse ? `${activeCourse.code} ${activeCourse.name}` : `课程 #${courseId}`}
              <Link to="/" aria-label="清除课程筛选">
                ×
              </Link>
            </span>
          </div>
        )}

        {activeTag && (
          <div className="active-filters">
            <span className="filter-chip">
              标签：{activeTag}
              <button type="button" onClick={() => setActiveTag(undefined)} aria-label="清除标签筛选">
                ×
              </button>
            </span>
          </div>
        )}

        {error && (
          <div>
            <p className="error">列表加载失败：{error}</p>
            <button onClick={() => setReloadKey((k) => k + 1)}>重试</button>
          </div>
        )}

        {/* 加载中：骨架屏，避免白屏 */}
        {busy && !error && (
          <ul className="qlist" aria-busy="true">
            {[0, 1, 2].map((i) => (
              <li key={i} className="skeleton-row">
                <div className="skeleton skeleton-line short" />
                <div className="skeleton skeleton-line" />
              </li>
            ))}
          </ul>
        )}

        {!busy && !error && data && data.items.length > 0 && (
          <ul className="qlist">
            {data.items.map((q) => (
              <li key={q.id}>
                <QuestionRow question={q} />
                <QuestionMain question={q} onTagClick={setActiveTag} />
              </li>
            ))}
          </ul>
        )}

        {/* 空态：区分“还没有问题”和“筛不到结果” */}
        {!busy && !error && data && data.items.length === 0 && (
          <div className="empty">
            {keyword.trim() || activeTag || unanswered ? (
              <>
                <p className="muted">没有匹配的问题，换个关键词或清除筛选试试。</p>
                <button
                  onClick={() => {
                    setKeyword('');
                    setActiveTag(undefined);
                    setUnanswered(false);
                    setSort('newest');
                  }}
                >
                  清除全部筛选
                </button>
              </>
            ) : (
              <>
                <p className="muted">还没有人提问，来做第一个吧。</p>
                {me ? (
                  <Link className="primary" to="/ask">
                    我要提问
                  </Link>
                ) : (
                  <Link to="/login">登录后提问</Link>
                )}
              </>
            )}
          </div>
        )}

        {/* 分页 */}
        {!busy && !error && data && data.total > data.size && (
          <div className="pager">
            <button disabled={boundedPage <= 1} onClick={() => setPage(Math.max(1, boundedPage - 1))}>
              上一页
            </button>
            <span className="muted">
              第 {data.page} / {totalPages} 页 · 共 {data.total} 条
            </span>
            <button disabled={boundedPage >= totalPages} onClick={() => setPage(boundedPage + 1)}>
              下一页
            </button>
          </div>
        )}
      </section>

      <aside>
        <h3>热门标签</h3>
        {tagsError ? (
          <p className="muted">
            热门标签加载失败
            <button className="link" onClick={() => setTagsReloadKey((k) => k + 1)}>
              重试
            </button>
          </p>
        ) : (
          <div className="tagrow">
            {tags.map((t) => (
              <button key={t.name} className="tag" onClick={() => setActiveTag(t.name)}>
                {t.name}
                <span className="count">{t.questionCount}</span>
              </button>
            ))}
            {tags.length === 0 && <p className="muted">暂无标签</p>}
          </div>
        )}
        {me && me.courses && me.courses.length > 0 && (
          <div className="aside-section">
            <h3>我的课程</h3>
            <div className="course-pills">
              {me.courses.map((c) => (
                <Link
                  key={c.id}
                  to={`/?courseId=${c.id}`}
                  className={`course-pill ${courseId === c.id ? 'active' : ''}`}
                >
                  <span className="course-pill-code">{c.code}</span>
                  <span>{c.name}</span>
                </Link>
              ))}
            </div>
          </div>
        )}
      </aside>
    </div>
  );
}
