import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CourseCard } from './CourseCard';
import type { Course } from '../../types';

const auth = vi.hoisted(() => ({
  me: { id: 99, role: 'ADMIN' } as { id: number; role: string } | null,
}));

vi.mock('../../auth-context', () => ({
  useAuth: () => ({ me: auth.me }),
}));

const baseCourse: Course = {
  id: 1,
  code: 'CS2001',
  name: '数据结构',
  term: '2026-秋',
  teacherId: 2,
  teacherName: '王老师',
  myRole: null,
};

function renderCard(course: Course) {
  return render(
    <MemoryRouter>
      <ul>
        <CourseCard course={course} authenticated onJoined={() => undefined} onLeft={() => undefined} />
      </ul>
    </MemoryRouter>,
  );
}

describe('CourseCard 课程管理入口', () => {
  beforeEach(() => {
    auth.me = { id: 99, role: 'ADMIN' };
  });

  it('管理员未加入课程也能看到「管理课程」入口', () => {
    renderCard(baseCourse);

    expect(screen.getByRole('button', { name: '管理课程' })).toBeInTheDocument();
  });

  it('课程教师看到「管理成员」入口', () => {
    auth.me = { id: 2, role: 'TEACHER' };
    renderCard({ ...baseCourse, myRole: 'TEACHER' });

    expect(screen.getByRole('button', { name: '管理成员' })).toBeInTheDocument();
  });

  it('课程 TA 不再看到会 403 的管理入口', () => {
    auth.me = { id: 3, role: 'TA' };
    renderCard({ ...baseCourse, myRole: 'TA' });

    expect(screen.queryByRole('button', { name: /管理/ })).not.toBeInTheDocument();
  });
});
