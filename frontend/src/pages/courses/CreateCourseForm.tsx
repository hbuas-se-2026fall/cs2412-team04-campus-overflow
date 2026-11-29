import { useState } from 'react';
import { api } from '../../api';
import { errorMessage } from '../../errors';

/**
 * 创建课程（教师 / 管理员）。后端：POST /v1/courses，body { code, name, term }，201 返回 { id }。
 * 非教师角色调用会 403，这里只负责入口显隐与表单校验。
 */
export function CreateCourseForm({ onCreated }: { onCreated: () => void }) {
  const [open, setOpen] = useState(false);
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [term, setTerm] = useState('2026-秋');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const submit = async () => {
    if (busy) return;
    setError('');
    setNotice('');
    if (!code.trim() || !name.trim() || !term.trim()) {
      setError('课程编号、名称、学期都不能为空');
      return;
    }
    setBusy(true);
    try {
      const { id } = await api.createCourse({ code: code.trim(), name: name.trim(), term: term.trim() });
      setNotice(`已创建《${name.trim()}》（编号 ${code.trim()}，id=${id}）`);
      setCode('');
      setName('');
      setOpen(false);
      onCreated();
    } catch (e: unknown) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="create-course">
      {notice && <p className="ok">{notice}</p>}
      {!open ? (
        <button className="primary" onClick={() => setOpen(true)}>
          创建课程
        </button>
      ) : (
        <div className="inline-form">
          <label>
            课程编号
            <input value={code} onChange={(e) => setCode(e.target.value)} placeholder="CS2001" />
          </label>
          <label>
            课程名称
            <input value={name} onChange={(e) => setName(e.target.value)} placeholder="数据结构" />
          </label>
          <label>
            学期
            <input value={term} onChange={(e) => setTerm(e.target.value)} placeholder="2026-秋" />
          </label>
          <button className="primary" onClick={submit} disabled={busy}>
            {busy ? '创建中…' : '创建'}
          </button>
          <button onClick={() => setOpen(false)} disabled={busy}>
            取消
          </button>
        </div>
      )}
      {error && <p className="error">{error}</p>}
    </section>
  );
}
