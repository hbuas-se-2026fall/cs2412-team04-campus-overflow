import { useEffect, useState } from 'react';
import { BrowserRouter, Link, Route, Routes, useNavigate } from 'react-router-dom';
import { useAuth } from './auth-context';
import { AuthProvider } from './auth';
import { MyReputationRedirect, RequireAdmin, RequireAuth } from './guards';
import { api } from './api';
import { errorMessage } from './errors';
import { QuestionListPage } from './pages/QuestionListPage';
import { QuestionDetailPage } from './pages/QuestionDetailPage';
import { AskPage } from './pages/AskPage';
import { LoginPage } from './pages/LoginPage';
import { LeaderboardPage } from './pages/LeaderboardPage';
import { ReputationPage } from './pages/ReputationPage';
import { NotificationsPage } from './pages/NotificationsPage';
import { SearchPage } from './pages/SearchPage';
import { CourseListPage } from './pages/courses/CourseListPage';
import { MyCoursesPage } from './pages/courses/MyCoursesPage';
import { CourseManagePage } from './pages/courses/CourseManagePage';
import { CourseReportInsightsPage } from './pages/courses/CourseReportInsightsPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { AdminUsersPage } from './pages/AdminUsersPage';
import { AdminAuditPage } from './pages/AdminAuditPage';
import { AdminReportsPage } from './pages/AdminReportsPage';
import { AppealPage } from './pages/AppealPage';

function Header() {
  const { me, logout } = useAuth();
  const navigate = useNavigate();
  const [unread, setUnread] = useState(0);
  const [unreadKnown, setUnreadKnown] = useState(true);
  const [logoutError, setLogoutError] = useState('');

  useEffect(() => {
    if (!me) return;
    // 角标是非关键信息：失败时保持原值不打断页面（审计已记录为有意静默），
    // 但通过 unreadKnown 让「通知」标题能说明状态，避免用户以为是 0 条。
    const load = () =>
      api
        .unreadCount()
        .then((r) => {
          setUnread(r.count);
          setUnreadKnown(true);
        })
        .catch(() => setUnreadKnown(false));
    load();
    const timer = setInterval(load, 30_000);
    // 审计 2-6：通知页标记已读后立即刷新角标，不等 30 秒轮询；
    // 路由切换时也重拉一次（角标可能因其他页面操作而变）。
    const onChanged = () => void load();
    window.addEventListener('co:notifications-changed', onChanged);
    window.addEventListener('focus', onChanged);
    return () => {
      clearInterval(timer);
      window.removeEventListener('co:notifications-changed', onChanged);
      window.removeEventListener('focus', onChanged);
    };
  }, [me]);

  return (
    <header className="topbar">
      <Link className="brand" to="/">
        CampusOverflow
      </Link>
      <nav>
        <Link to="/">问题</Link>
        <Link to="/courses">课程</Link>
        <Link to="/search">搜索</Link>
        {me && <Link to="/courses/mine">我的课程</Link>}
        <Link to="/leaderboard">排行榜</Link>
        {me && (
          <Link to="/notifications" title={unreadKnown ? undefined : '未读数暂时不可用'}>
            通知{unread > 0 && <span className="badge">{unread}</span>}
          </Link>
        )}
        {me?.role === 'ADMIN' && <Link to="/admin">管理</Link>}
      </nav>
      <div className="spacer" />
      {me ? (
        <div className="user">
          <Link to="/me/reputation" title="个人主页与资料">
            {me.displayName}
          </Link>
          <span className="role" title="全局角色；课程内角色见课程卡片">
            全局 {me.role}
          </span>
          {/* 审计 2-8：退出失败要给出提示，不能静默（未捕获的 rejection 会被当成没反应） */}
          <button
            onClick={() => {
              setLogoutError('');
              logout()
                .then(() => navigate('/'))
                .catch((e) => setLogoutError(errorMessage(e)));
            }}
          >
            退出
          </button>
          {logoutError && <span className="error">退出失败：{logoutError}</span>}
        </div>
      ) : (
        <Link className="primary" to="/login">
          登录 / 注册
        </Link>
      )}
    </header>
  );
}

export function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Header />
        <main>
          <Routes>
            <Route path="/" element={<QuestionListPage />} />
            <Route path="/questions/:id" element={<QuestionDetailPage />} />
            <Route
              path="/ask"
              element={
                <RequireAuth>
                  <AskPage />
                </RequireAuth>
              }
            />
            <Route path="/courses" element={<CourseListPage />} />
            <Route
              path="/courses/mine"
              element={
                <RequireAuth>
                  <MyCoursesPage />
                </RequireAuth>
              }
            />
            <Route
              path="/courses/:id/manage"
              element={
                <RequireAuth>
                  <CourseManagePage />
                </RequireAuth>
              }
            />
            <Route
              path="/courses/:id/insights"
              element={
                <RequireAuth>
                  <CourseReportInsightsPage />
                </RequireAuth>
              }
            />
            <Route path="/login" element={<LoginPage />} />
            <Route path="/search" element={<SearchPage />} />
            <Route path="/leaderboard" element={<LeaderboardPage />} />
            <Route path="/users/:id/reputation" element={<ReputationPage />} />
            <Route path="/me/reputation" element={<MyReputationRedirect />} />
            <Route
              path="/notifications"
              element={
                <RequireAuth>
                  <NotificationsPage />
                </RequireAuth>
              }
            />
            <Route
              path="/appeals/:reportId"
              element={
                <RequireAuth>
                  <AppealPage />
                </RequireAuth>
              }
            />
            <Route
              path="/admin"
              element={
                <RequireAdmin>
                  <AdminUsersPage />
                </RequireAdmin>
              }
            />
            <Route
              path="/admin/audit"
              element={
                <RequireAdmin>
                  <AdminAuditPage />
                </RequireAdmin>
              }
            />
            <Route
              path="/admin/reports"
              element={
                <RequireAdmin>
                  <AdminReportsPage />
                </RequireAdmin>
              }
            />
            <Route path="*" element={<NotFoundPage />} />
          </Routes>
        </main>
      </AuthProvider>
    </BrowserRouter>
  );
}
