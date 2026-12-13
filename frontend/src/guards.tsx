import { Link, Navigate } from 'react-router-dom';
import { useAuth } from './auth-context';

/**
 * 路由守卫（从 App.tsx 抽出，审计：三个守卫混在 App 里，职责不清）。
 */

/** 需要登录；冷启动 5xx 时给「状态未知 + 重试」，不直接跳登录。 */
export function RequireAuth({ children }: { children: JSX.Element }) {
  const { me, loading, authError, refresh } = useAuth();
  if (loading) return <p className="muted">加载中…</p>;
  if (!me && authError) {
    return (
      <div className="state-page">
        <h1>无法确认登录状态</h1>
        <p className="muted">服务器暂时无响应或网络异常，请重试。</p>
        <button className="primary" onClick={() => void refresh()}>
          重试
        </button>
      </div>
    );
  }
  return me ? children : <Navigate to="/login" replace />;
}

/** 只给 ADMIN；非管理员即使手输 URL 也只看到无权限页。 */
export function RequireAdmin({ children }: { children: JSX.Element }) {
  const { me, loading } = useAuth();
  if (loading) return <p className="muted">加载中…</p>;
  if (!me) return <Navigate to="/login" replace />;
  if (me.role !== 'ADMIN') {
    return (
      <div className="state-page">
        <h1>无权限访问</h1>
        <p className="muted">管理页仅管理员可用。</p>
        <Link to="/">返回首页</Link>
      </div>
    );
  }
  return children;
}

/** 徽章通知里的 `/me/reputation` 重定向到当前用户的声誉主页。 */
export function MyReputationRedirect() {
  const { me, loading } = useAuth();
  if (loading) return <p className="muted">加载中…</p>;
  if (!me) return <Navigate to="/login" replace />;
  return <Navigate to={`/users/${me.id}/reputation`} replace />;
}
