package com.campusoverflow.identity.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.campusoverflow.identity.domain.Course;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** BUG-007：验证 CourseRepositoryAdapter.save 对已存在课程的 teacherId 更新已放开。 */
class CourseRepositoryAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    @Test
    @DisplayName("已存在课程：save 只更新 teacherId，其他字段不变")
    void saveExistingCourseUpdatesTeacherId() {
        CourseJpaRepository courses = mock(CourseJpaRepository.class);
        CourseMemberJpaRepository members = mock(CourseMemberJpaRepository.class);
        CourseRepositoryAdapter adapter = new CourseRepositoryAdapter(courses, members);

        CourseJpaEntity row = new CourseJpaEntity("CS1", "数据结构", "2026-秋", 2L, NOW);
        ReflectionTestUtils.setField(row, "id", 1L);
        when(courses.findById(1L)).thenReturn(Optional.of(row));

        Course domain = Course.reconstitute(1L, "CS1", "数据结构", "2026-秋", 9L, NOW);
        adapter.save(domain);

        assertThat(row.getTeacherId()).isEqualTo(9L);
        assertThat(row.getCode()).isEqualTo("CS1");
        assertThat(row.getName()).isEqualTo("数据结构");
        assertThat(row.getTerm()).isEqualTo("2026-秋");
        assertThat(row.getCreatedAt()).isEqualTo(NOW);
        verify(courses).save(row);
    }
}
