/**
 * 分页安全值。
 *
 * 审计（房-15 等）：URL 里的 `page=abc` 会得到 `Number('abc') === NaN`，
 * 直接拼进请求会变成 `page=NaN`；`Math.max(1, NaN)` 同样是 `NaN`，起不到兜底作用。
 */
export function safePage(raw: string | number | null | undefined): number {
  const n = typeof raw === 'number' ? raw : Number(raw);
  if (!Number.isFinite(n) || n < 1) return 1;
  return Math.floor(n);
}

/** 越界页收敛：数据变少时把页码夹到最后一页，避免停在空白页。 */
export function clampPage(page: number, total: number, size: number): number {
  const totalPages = Math.max(1, Math.ceil(total / Math.max(1, size)));
  if (!Number.isFinite(page) || page < 1) return 1;
  return Math.min(page, totalPages);
}

export const PAGE_SIZE = 20;
