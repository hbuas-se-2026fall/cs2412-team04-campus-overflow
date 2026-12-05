import { useEffect, useRef } from 'react';
import { highlightAll, renderMarkdown } from '../lib/markdown';

interface Props {
  source: string;
  /** 空内容时的占位文案 */
  placeholder?: string;
  className?: string;
}

export function MarkdownPreview({ source, placeholder = '（没有内容可预览）', className = '' }: Props) {
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const root = ref.current;
    if (!root) return;
    // 代码块高亮（实现放在 lib/markdown.ts，保持本文件只导出组件）
    highlightAll(root);
  }, [source]);

  if (!source.trim()) {
    return <div className={`md-preview md-preview-empty muted ${className}`}>{placeholder}</div>;
  }

  return (
    <div
      ref={ref}
      className={`md-preview ${className}`}
      // 内容由本文件的 renderMarkdown 生成：原始 HTML 已被丢弃，链接已加 rel
      dangerouslySetInnerHTML={{ __html: renderMarkdown(source) }}
    />
  );
}
