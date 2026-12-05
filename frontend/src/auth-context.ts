import { createContext, useContext } from 'react';
import type { Me } from './types';

/**
 * 认证上下文与读取钩子。
 *
 * 单独成文件的原因：`react-refresh/only-export-components` 要求「只导出组件」的文件
 * 才能安全热更新；`auth.tsx` 同时导出 Provider 组件和 useAuth 钩子会触发该告警。
 * 拆分后：本文件只放 context 与 hook，Provider 组件仍在 `auth.tsx`。
 */
export interface AuthState {
  me: Me | null;
  loading: boolean;
  /** 无法确认登录状态（非 401 的失败，如 5xx/网络错），用于避免把临时故障当成「未登录」而跳登录页 */
  authError: boolean;
  login: (username: string, password: string) => Promise<void>;
  logout: () => Promise<void>;
  refresh: () => Promise<void>;
}

export const AuthContext = createContext<AuthState | null>(null);

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth 必须在 AuthProvider 内使用');
  return ctx;
}
