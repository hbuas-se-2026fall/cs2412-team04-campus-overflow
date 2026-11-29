/**
 * 破坏性操作的确认（删除问题 / 删除回答 / 禁用账号）。
 *
 * 审计：三处各自直接调 `window.confirm`，文案风格不统一、也无法换成统一弹层。
 * 收敛到这里后，将来换 modal 只改一处。
 */
export function confirmDestructive(message: string): boolean {
  return window.confirm(message);
}
