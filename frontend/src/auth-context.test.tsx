import { renderHook } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { useAuth } from './auth-context';

/**
 * 回归护栏（评审 P3）：`useAuth` 必须在 `AuthProvider` 内使用。
 *
 * 拆分 `auth-context.ts` 之后，这个约束从「实现细节」变成了对外契约——
 * 一旦有人把 Provider 漏在路由外层、或误在非组件环境调用，必须立刻抛错，
 * 而不是拿到 null 后在后续解构时崩在更远的位置。
 */
describe('useAuth 上下文契约', () => {
  it('不在 AuthProvider 内调用时抛出明确错误', () => {
    expect(() => renderHook(() => useAuth())).toThrow('useAuth 必须在 AuthProvider 内使用');
  });
});
