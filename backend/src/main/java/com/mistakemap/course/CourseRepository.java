package com.mistakemap.course;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseRepository extends JpaRepository<Course, Long> {

    List<Course> findAllByOrderByNameAscIdAsc();

    List<Course> findAllByOrderByIdDesc();

    List<Course> findAllByCreatedByOrderByIdDesc(Long createdBy);
}
