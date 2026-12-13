import { useCallback, useEffect, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { api } from '../api';
import { useAuth } from '../auth-context';
import { BountyDialog } from '../components/BountyDialog';
import { ReportButton } from '../components/ReportButton';
import { RichHtml } from '../components/RichHtml';
import { errorKind, errorMessage } from '../errors';
import { confirmDestructive } from '../lib/confirm';
import type { Answer, Comment, QuestionDetail } from '../types';

type PageState = 'loading' | 'ok' | 'notfound' | 'forbidden' | 'error';

const AI_POLL_INTERVAL_MS = 2500;
const AI_POLL_MAX_TICKS = 16;
const NEW_QUESTION_WINDOW_MS = 45_000;

export function QuestionDetailPage() {
  const { id } = useParams();
  // 审计：/questions/abc 会让 Number(id) 变 NaN，请求打成 /v1/questions/NaN，
  // 用户看到的是「加载失败」而不是「问题不存在」。非正整数一律当 404 处理。
  const parsedId = Number(id);
  const questionId = Number.isInteger(parsedId) && parsedId > 0 ? parsedId : Number.NaN;
  const navigate = useNavigate();
  const location = useLocation();
  const { me } = useAuth();
  const justAsked = Boolean((location.state as { justAsked?: boolean } | null)?.justAsked);

  const [q, setQ] = useState<QuestionDetail | null>(null);
  const [state, setState] = useState<PageState>('loading');
  const [aiPolling, setAiPolling] = useState(false);
  const [related, setRelated] = useState<
    { id: number; title: string; answerCount: number; accepted: boolean; similarity: number }[]
  >([]);
  // 审计 P-51：原实现 .catch(() => undefined) 把失败吞成「暂无相关问题」，用户看不出是加载失败
  const [relatedError, setRelatedError] = useState('');
  const [relatedReloadKey, setRelatedReloadKey] = useState(0);
  const [draft, setDraft] = useState('');
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(false);

  const load = useCallback(
    (countView = true) => {
      if (!Number.isFinite(questionId)) {
        setState('notfound');
        return;
      }
      setState('loading');
      api
        .question(questionId, countView)
        .then((data) => {
          setQ(data);
          setState('ok');
          setError('');
        })
        .catch((e: unknown) => {
          const kind = errorKind(e);
          setState(kind === 'notfound' ? 'notfound' : kind === 'forbidden' ? 'forbidden' : 'error');
          setError(errorMessage(e));
        });
    },
    [questionId],
  );

  useEffect(() => {
    load(true);
    setRelatedError('');
    api
      .related(questionId)
      .then((items) => {
        setRelated(items);
        setRelatedError('');
      })
      .catch((e: unknown) => setRelatedError(errorMessage(e)));
  }, [load, questionId, relatedReloadKey]);

  // 新发布的问题若尚未出现 AI 参考回答，在短窗口内静默轮询刷新（不计浏览、不闪烁加载骨架）。
  const hasAiAnswer = q?.answers.some((a) => a.aiGenerated) ?? false;
  const qCreatedAt = q?.createdAt;
  useEffect(() => {
    if (state !== 'ok' || !Number.isFinite(questionId) || !qCreatedAt || hasAiAnswer) {
      setAiPolling(false);
      return;
    }
    const ageMs = Date.now() - Date.parse(qCreatedAt);
    const shouldPoll = justAsked || (Number.isFinite(ageMs) && ageMs >= 0 && ageMs < NEW_QUESTION_WINDOW_MS);
    if (!shouldPoll) {
      setAiPolling(false);
      return;
    }
    let cancelled = false;
    let ticks = 0;
    setAiPolling(true);
    const timer = window.setInterval(() => {
      ticks += 1;
      api
        .question(questionId, false)
        .then((fresh) => {
          if (cancelled) return;
          setQ(fresh);
          if (fresh.answers.some((a) => a.aiGenerated) || ticks >= AI_POLL_MAX_TICKS) {
            window.clearInterval(timer);
            setAiPolling(false);
          }
        })
        .catch(() => {
          if (cancelled) return;
          if (ticks >= AI_POLL_MAX_TICKS) {
            window.clearInterval(timer);
            setAiPolling(false);
          }
        });
    }, AI_POLL_INTERVAL_MS);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [state, questionId, qCreatedAt, hasAiAnswer, justAsked]);

  /** 所有写操作统一走这里：失败时把业务码翻成中文，成功后默认重新拉一次详情（不计浏览）。 */
  const act = async (fn: () => Promise<unknown>, reloadAfter = true) => {
    setError('');
    try {
      await fn();
      if (reloadAfter) {
        load(false);
      }
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  // ---- 四种状态界面：加载中 / 404 / 无权限 / 出错 ----
  if (state === 'loading') {
    return (
      <div className="layout">
        <article>
          <div className="skeleton skeleton-title" />
          <div className="skeleton skeleton-line" />
          <div className="skeleton skeleton-line short" />
          <div className="skeleton skeleton-block" />
        </article>
      </div>
    );
  }

  if (state === 'notfound') {
    return (
      <div className="state-page">
        <h1>问题不存在</h1>
        <p className="muted">{error || '这个问题可能已被作者删除，或者链接有误。'}</p>
        <Link className="primary" to="/">
          返回问题列表
        </Link>
      </div>
    );
  }

  if (state === 'forbidden') {
    return (
      <div className="state-page">
        <h1>没有查看权限</h1>
        <p className="muted">{error || '这个问题仅对课程成员开放。'}</p>
        <div className="actions">
          <Link className="primary" to="/courses">
            去课程页加入
          </Link>
          <Link to="/">返回列表</Link>
        </div>
      </div>
    );
  }

  if (state === 'error' || !q) {
    return (
      <div className="state-page">
        <h1>加载失败</h1>
        <p className="error">{error}</p>
        <button className="primary" onClick={() => load(true)}>
          重试
        </button>
      </div>
    );
  }

  // ---- 权限全部来自后端 permissions，前端不写死角色 ----
  const { canEdit, canDelete, canAccept, canManage } = q.permissions;
  // 回答层次排序：已采纳答案始终置顶；其余人工回答优先于 AI 参考回答，保留后端同组顺序。
  const sortedAnswers = [...q.answers].sort((a, b) => {
    const aAcc = q.acceptedAnswerId === a.id || a.accepted ? 1 : 0;
    const bAcc = q.acceptedAnswerId === b.id || b.accepted ? 1 : 0;
    if (aAcc !== bAcc) return bAcc - aAcc;
    const aAi = a.aiGenerated ? 1 : 0;
    const bAi = b.aiGenerated ? 1 : 0;
    return aAi - bAi;
  });

  return (
    <div className="layout">
      <article>
        <h1>{q.title}</h1>
        <p className="muted">
          {q.author.displayName} · {new Date(q.createdAt).toLocaleString('zh-CN')} · {q.viewCount} 次浏览
          {q.course && <> · 课程 {q.course.name}</>}
        </p>

        {error && <p className="error">{error}</p>}

        {editing ? (
          <QuestionEditor
            question={q}
            onCancel={() => setEditing(false)}
            onSaved={() => {
              setEditing(false);
              load(false); // 写操作后重载不计浏览（审计 2-2）
            }}
            onError={setError}
          />
        ) : (
          <div className="post">
            <div className="votebox">
              <button
                disabled={!me}
                className={q.myVote === 1 ? 'active' : ''}
                title={me ? '赞成' : '登录后可投票'}
                onClick={() => act(() => api.vote('QUESTION', q.id, q.myVote === 1 ? 0 : 1))}
              >
                ▲
              </button>
              <b>{q.score}</b>
              <button
                disabled={!me}
                className={q.myVote === -1 ? 'active' : ''}
                title={me ? '反对' : '登录后可投票'}
                onClick={() => act(() => api.vote('QUESTION', q.id, q.myVote === -1 ? 0 : -1))}
              >
                ▼
              </button>
            </div>
            <div className="body">
              {/* 正文由后端渲染并经 commonmark + OWASP Sanitizer 双重净化 */}
              <RichHtml html={q.bodyHtml} />
              <div className="tagrow">
                {q.tags.map((t) => (
                  <span key={t} className="tag">
                    {t}
                  </span>
                ))}
              </div>

              {(canEdit || canDelete || me) && (
                <div className="actions">
                  {canEdit && <button onClick={() => setEditing(true)}>编辑问题</button>}
                  {canDelete && (
                    <button
                      className="danger"
                      onClick={() => {
                        if (!confirmDestructive('删除后不可恢复，确定删除这个问题吗？')) return;
                        void act(async () => {
                          await api.deleteQuestion(q.id);
                          navigate('/');
                        }, false);
                      }}
                    >
                      删除问题
                    </button>
                  )}
                  {me && <ReportButton targetType="QUESTION" targetId={q.id} />}
                </div>
              )}

              {/* 悬赏区放在操作按钮下方，避免 .actions flex 拉伸旁边的「编辑问题」按钮 */}
              <div className="question-bounty">
                {/* FE-06：后端 GET /questions/{id}/bounty 是公开的，user-guide 也说详情页显示悬赏，
                    因此组件对所有人渲染；"能否发起"由 canOpen(=canManage) 单独控制 */}
                <BountyDialog
                  questionId={q.id}
                  courseId={q.course?.id}
                  accepted={q.acceptedAnswerId != null}
                  canOpen={canManage}
                  onChanged={() => load(false)}
                />
              </div>

              <CommentList
                comments={q.comments}
                targetType="QUESTION"
                targetId={q.id}
                onDone={() => load(false)}
                canComment={!!me}
                currentUser={me}
              />
            </div>
          </div>
        )}

        <h2>{q.answerCount} 个回答</h2>
        {aiPolling && (
          <p className="ai-pending-notice" role="status">
            AI 助教正在生成参考解答，页面将自动刷新…
          </p>
        )}
        {q.answers.length === 0 && !aiPolling && (
          <p className="muted">还没有回答。第一个回答的人往往能拿到最高票。</p>
        )}
        {sortedAnswers.map((a) => (
          <AnswerBlock
            key={a.id}
            answer={a}
            question={q}
            canAccept={canAccept}
            canManage={canManage}
            canVote={!!me}
            onAct={act}
            onReload={() => load(false)}
            onError={setError}
            currentUser={me}
          />
        ))}

        {me ? (
          <section className="answer-form">
            <h3>写回答</h3>
            {/* 审计要求：问题已采纳后，再回答不会被采纳，必须提前告知，避免白写 */}
            {q.acceptedAnswerId != null && (
              <p className="muted notice">
                该问题已采纳答案，<b>新回答不再被采纳</b>；仍可补充说明或评论。
              </p>
            )}
            <textarea
              rows={8}
              value={draft}
              onChange={(e) => setDraft(e.target.value)}
              placeholder="支持 Markdown，代码请使用 ``` 包裹"
            />
            <button
              className="primary"
              onClick={() =>
                act(async () => {
                  await api.answer(q.id, draft);
                  setDraft('');
                })
              }
            >
              提交回答
            </button>
          </section>
        ) : (
          <p className="muted">
            <Link to="/login">登录</Link>后可以回答与投票。
          </p>
        )}
      </article>

      <aside>
        <h3>相关问题</h3>
        {relatedError ? (
          <div>
            <p className="error">相关问题加载失败：{relatedError}</p>
            <button onClick={() => setRelatedReloadKey((k) => k + 1)}>重试</button>
          </div>
        ) : (
          <ul className="plain">
            {related.map((r) => (
              <li key={r.id}>
                <Link to={`/questions/${r.id}`}>{r.title}</Link>
                {/* 验收标准 6.5.3：相关问题需展示相似度（后端 RelatedQuestionView.similarity） */}
                <span className="muted">
                  {' '}
                  · 相似度 {Math.round(r.similarity * 100)}% · {r.answerCount} 回答
                  {r.accepted ? ' · 已采纳' : ''}
                </span>
              </li>
            ))}
            {related.length === 0 && <li className="muted">暂无相关问题</li>}
          </ul>
        )}
      </aside>
    </div>
  );
}

/** 编辑问题：标题 / 正文 / 标签，保存后由父组件重新拉详情。 */
function QuestionEditor({
  question,
  onCancel,
  onSaved,
  onError,
}: {
  question: QuestionDetail;
  onCancel: () => void;
  onSaved: () => void;
  onError: (message: string) => void;
}) {
  const [title, setTitle] = useState(question.title);
  const [body, setBody] = useState(question.body);
  const [tags, setTags] = useState(question.tags.join(' '));
  const [saving, setSaving] = useState(false);

  const save = async () => {
    setSaving(true);
    try {
      await api.editQuestion(question.id, {
        title,
        body,
        tags: tags.split(/[,，\s]+/).filter(Boolean),
      });
      onSaved();
    } catch (e) {
      onError(errorMessage(e));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="answer-form">
      <h3>编辑问题</h3>
      <label>
        标题
        <input value={title} onChange={(e) => setTitle(e.target.value)} />
      </label>
      <label>
        正文
        <textarea rows={10} value={body} onChange={(e) => setBody(e.target.value)} />
      </label>
      <label>
        标签（1–5 个，空格或逗号分隔）
        <input value={tags} onChange={(e) => setTags(e.target.value)} />
      </label>
      <div className="actions">
        <button className="primary" onClick={save} disabled={saving}>
          {saving ? '保存中…' : '保存'}
        </button>
        <button onClick={onCancel} disabled={saving}>
          取消
        </button>
      </div>
    </div>
  );
}

function AnswerBlock({
  answer,
  question,
  canAccept,
  canManage,
  canVote,
  onAct,
  onReload,
  onError,
  currentUser,
}: {
  answer: Answer;
  question: QuestionDetail;
  canAccept: boolean;
  canManage: boolean;
  canVote: boolean;
  onAct: (fn: () => Promise<unknown>) => Promise<void>;
  onReload: () => void;
  onError: (message: string) => void;
  currentUser: { id: number; role: string } | null;
}) {
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState(answer.body);
  const accepted = question.acceptedAnswerId === answer.id;

  const save = async () => {
    try {
      await api.editAnswer(answer.id, text);
      setEditing(false);
      onReload();
    } catch (e) {
      onError(errorMessage(e));
    }
  };

  return (
    <div
      className={`post ${accepted ? 'is-accepted' : ''} ${answer.aiGenerated ? 'is-ai-answer' : ''}`}
      id={`answer-${answer.id}`}
    >
      <div className="votebox">
        <button
          disabled={!canVote || answer.aiGenerated}
          className={answer.myVote === 1 ? 'active' : ''}
          title={answer.aiGenerated ? 'AI 助教回答不参与投票' : canVote ? '赞成' : '登录后可投票'}
          onClick={() => onAct(() => api.vote('ANSWER', answer.id, answer.myVote === 1 ? 0 : 1))}
        >
          ▲
        </button>
        <b>{answer.score}</b>
        <button
          disabled={!canVote || answer.aiGenerated}
          className={answer.myVote === -1 ? 'active' : ''}
          title={answer.aiGenerated ? 'AI 助教回答不参与投票' : canVote ? '反对' : '登录后可投票'}
          onClick={() => onAct(() => api.vote('ANSWER', answer.id, answer.myVote === -1 ? 0 : -1))}
        >
          ▼
        </button>
        {accepted && (
          <span className="check-mark" title="已采纳">
            ✔
          </span>
        )}
      </div>
      <div className="body">
        {accepted && <div className="accepted-banner">✔ 已采纳 · 最佳答案</div>}
        {answer.aiGenerated && (
          <div className="ai-answer-banner">
            <strong>AI 参考回答</strong>
            <span>由内置智谱 GLM 助教自动生成，仅供参考，请以任课教师或同学验证为准。</span>
          </div>
        )}
        {editing ? (
          <>
            <textarea rows={8} value={text} onChange={(e) => setText(e.target.value)} />
            <div className="actions">
              <button className="primary" onClick={save}>
                保存
              </button>
              <button
                onClick={() => {
                  setEditing(false);
                  setText(answer.body);
                }}
              >
                取消
              </button>
            </div>
          </>
        ) : (
          <RichHtml html={answer.bodyHtml} />
        )}

        <p className="muted">
          {answer.author.displayName}
          {answer.aiGenerated && <span className="ai-generated">AI 助教</span>}
          {answer.endorsedBy && (
            <span className="endorsed">教师认证 · {answer.endorsedBy.displayName}</span>
          )}· {new Date(answer.createdAt).toLocaleString('zh-CN')}
        </p>

        <div className="actions">
          {canAccept && !question.acceptedAnswerId && !answer.aiGenerated && (
            <button className="btn-accept" onClick={() => onAct(() => api.accept(question.id, answer.id))}>
              采纳此回答
            </button>
          )}
          {canManage && !answer.endorsedBy && !answer.aiGenerated && (
            <button className="btn-endorse" onClick={() => onAct(() => api.endorse(answer.id))}>
              教师认证
            </button>
          )}
          {/* 回答的编辑/删除同样由后端 canEdit 决定，前端不比较角色 */}
          {answer.canEdit && !editing && <button onClick={() => setEditing(true)}>编辑回答</button>}
          {answer.canEdit && (
            <button
              className="danger"
              onClick={() => {
                if (!confirmDestructive('确定删除这条回答吗？')) return;
                void onAct(() => api.deleteAnswer(answer.id));
              }}
            >
              删除回答
            </button>
          )}
          {canVote && <ReportButton targetType="ANSWER" targetId={answer.id} />}
        </div>

        <CommentList
          comments={answer.comments}
          targetType="ANSWER"
          targetId={answer.id}
          onDone={onReload}
          canComment={canVote}
          currentUser={currentUser}
        />
      </div>
    </div>
  );
}

function CommentList({
  comments,
  targetType,
  targetId,
  onDone,
  canComment,
  currentUser,
}: {
  comments: Comment[];
  targetType: 'QUESTION' | 'ANSWER';
  targetId: number;
  onDone: () => void;
  canComment: boolean;
  /** 当前登录用户；用于按「作者或管理员」显隐删除按钮（后端仍会再校验） */
  currentUser: { id: number; role: string } | null;
}) {
  const canDelete = (authorId: number) =>
    Boolean(currentUser && (currentUser.id === authorId || currentUser.role === 'ADMIN'));
  const [text, setText] = useState('');
  const [open, setOpen] = useState(false);
  const [replyTo, setReplyTo] = useState<number | null>(null);
  const [replyText, setReplyText] = useState('');
  const [error, setError] = useState('');

  const submit = async (parentId?: number) => {
    try {
      const body = parentId === undefined ? text : replyText;
      await api.comment(targetType, targetId, body, parentId);
      if (parentId === undefined) {
        setText('');
        setOpen(false);
      } else {
        setReplyText('');
        setReplyTo(null);
      }
      setError('');
      onDone();
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  /**
   * 删除评论（后端 DELETE /v1/comments/{id}）：只允许作者或管理员，删顶层会级联删回复。
   * 权限由后端判；前端仅按同一规则显隐按钮，避免人人都点一次 403。
   */
  const remove = async (id: number, hasReplies: boolean) => {
    const tip = hasReplies ? '删除顶层评论会同时删除它下面的回复，确定吗？' : '确定删除这条评论吗？';
    if (!confirmDestructive(tip)) return;
    try {
      await api.deleteComment(id);
      setError('');
      onDone();
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  // FE-03：后端已支持 parentId，前端按 parentId 渲染一层缩进的二级回复。
  const top = comments.filter((c) => !c.parentId);
  const repliesOf = (parentId: number) => comments.filter((c) => c.parentId === parentId);

  return (
    <div className="comments">
      {top.map((c) => (
        <div key={c.id}>
          <div className="comment">
            <span>{highlightMentions(c.body)}</span>
            <span className="muted"> — {c.author.displayName}</span>
            {canComment && (
              <button className="link" onClick={() => setReplyTo(replyTo === c.id ? null : c.id)}>
                回复
              </button>
            )}
            {canDelete(c.author.id) && (
              <button className="link danger" onClick={() => void remove(c.id, repliesOf(c.id).length > 0)}>
                删除
              </button>
            )}
            {canComment && <ReportButton targetType="COMMENT" targetId={c.id} />}
          </div>
          {repliesOf(c.id).map((r) => (
            <div className="comment reply" key={r.id}>
              <span>{highlightMentions(r.body)}</span>
              <span className="muted"> — {r.author.displayName}</span>
              {canDelete(r.author.id) && (
                <button className="link danger" onClick={() => void remove(r.id, false)}>
                  删除
                </button>
              )}
              {canComment && <ReportButton targetType="COMMENT" targetId={r.id} />}
            </div>
          ))}
          {replyTo === c.id && (
            <div className="comment-form reply">
              <input
                value={replyText}
                onChange={(e) => setReplyText(e.target.value)}
                placeholder={`回复 ${c.author.displayName}`}
              />
              <button onClick={() => submit(c.id)}>回复</button>
              <button onClick={() => setReplyTo(null)}>取消</button>
            </div>
          )}
        </div>
      ))}
      {error && <p className="error">{error}</p>}
      {canComment &&
        (open ? (
          <div className="comment-form">
            <input
              value={text}
              onChange={(e) => setText(e.target.value)}
              placeholder="评论，可用 @昵称 提醒他人"
            />
            <button onClick={() => submit()}>发表</button>
            <button onClick={() => setOpen(false)}>取消</button>
          </div>
        ) : (
          <button className="link" onClick={() => setOpen(true)}>
            添加评论
          </button>
        ))}
    </div>
  );
}

/** 评论里的 @昵称 高亮，和后端 MentionParser 的规则保持一致（@ 后 2–20 个非空白字符）。 */
function highlightMentions(text: string) {
  const parts = text.split(/(@[^\s@，。,.!?！？:：;；、]{2,20})/g);
  return parts.map((part, index) =>
    part.startsWith('@') ? (
      <mark className="mention" key={index}>
        {part}
      </mark>
    ) : (
      <span key={index}>{part}</span>
    ),
  );
}
