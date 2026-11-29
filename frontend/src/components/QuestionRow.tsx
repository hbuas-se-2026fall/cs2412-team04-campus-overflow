import { Link } from 'react-router-dom';
import type { QuestionSummary, SearchResult } from '../types';

/**
 * 问题列表行（首页与搜索页共用）。
 *
 * 审计 P-53：这两个页面原先各自复制了一份渲染，导致「已采纳」有文字标签、另一个没有；
 * 「悬赏中」只有搜索页显示。抽到这里后两页行为一致。
 */
export function QuestionRow({ question }: { question: QuestionSummary | SearchResult }) {
  const bountyOpen = 'bountyOpen' in question ? question.bountyOpen : false;
  return (
    <div className="stats">
      <span>
        <b>{question.score}</b> 票
      </span>
      <span className={question.accepted ? 'accepted' : ''}>
        <b>{question.answerCount}</b> 回答
        {question.accepted && <em className="accepted-tag">已采纳</em>}
      </span>
      {typeof question.viewCount === 'number' && <span>{question.viewCount} 浏览</span>}
      {bountyOpen && <span className="bounty-tag">💰 悬赏中</span>}
    </div>
  );
}

/** 标题 + 摘要 + 标签行，同样两页共用。 */
export function QuestionMain({
  question,
  onTagClick,
}: {
  question: QuestionSummary | SearchResult;
  onTagClick: (tag: string) => void;
}) {
  return (
    <div className="qmain">
      <Link className="qtitle" to={`/questions/${question.id}`}>
        {question.title}
      </Link>
      <p className="excerpt">{question.excerpt}</p>
      <div className="tagrow">
        {question.tags.map((t) => (
          <button key={t} className="tag" onClick={() => onTagClick(t)}>
            {t}
          </button>
        ))}
        <span className="muted">
          {question.author.displayName} · {new Date(question.createdAt).toLocaleString('zh-CN')}
        </span>
      </div>
    </div>
  );
}
