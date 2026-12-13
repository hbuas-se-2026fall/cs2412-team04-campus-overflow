import { useEffect, useRef } from 'react';

/**
 * 渲染后端经 OWASP Sanitizer 净化的富文本 HTML，并为其中的代码块挂载右上角「复制代码」按钮。
 */
export function RichHtml({ html }: { html: string }) {
  const ref = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const root = ref.current;
    if (!root) return;
    const timers: number[] = [];
    const cleanups: (() => void)[] = [];

    for (const pre of root.querySelectorAll('pre')) {
      pre.classList.add('code-block-pre');
      if (pre.querySelector(':scope > .copy-code-btn')) continue;

      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'copy-code-btn';
      btn.textContent = '复制代码';
      const onClick = () => {
        const code = pre.querySelector('code')?.textContent ?? pre.textContent ?? '';
        void navigator.clipboard?.writeText(code).catch(() => undefined);
        btn.textContent = '已复制';
        const timer = window.setTimeout(() => {
          btn.textContent = '复制代码';
        }, 1500);
        timers.push(timer);
      };
      btn.addEventListener('click', onClick);
      pre.appendChild(btn);
      cleanups.push(() => {
        btn.removeEventListener('click', onClick);
        btn.remove();
      });
    }

    return () => {
      timers.forEach((t) => window.clearTimeout(t));
      cleanups.forEach((fn) => fn());
    };
  }, [html]);

  return <div ref={ref} dangerouslySetInnerHTML={{ __html: html }} />;
}
