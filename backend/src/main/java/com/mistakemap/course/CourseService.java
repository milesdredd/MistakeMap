package com.mistakemap.course;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.AppUserRepository;
import com.mistakemap.auth.UserRole;
import com.mistakemap.web.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CourseService {

    private final CourseRepository courseRepository;
    private final AppUserRepository userRepository;

    public CourseService(
            CourseRepository courseRepository,
            AppUserRepository userRepository
    ) {
        this.courseRepository = courseRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public CourseResponse createCourse(
            AppUser teacher,
            CreateCourseRequest request
    ) {
        Course course = new Course(
                requireTrimmed(request.name()),
                normalizeOptional(request.description()),
                requireTrimmed(request.exam()).toUpperCase(Locale.ROOT),
                normalizeOptional(request.duration()),
                request.startTiming(),
                normalizeOptional(request.classTiming()),
                normalizeOptional(request.examDetails()),
                normalizeOptional(request.detailsMarkdown()),
                teacher.getId(),
                Instant.now()
        );
        Course saved = courseRepository.save(course);
        return toResponse(saved);
    }

    @Transactional
    public CourseResponse updateCourse(
            AppUser teacher,
            Long courseId,
            CreateCourseRequest request
    ) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Course not found"
                ));
        course.updateDetails(
                requireTrimmed(request.name()),
                normalizeOptional(request.description()),
                requireTrimmed(request.exam()).toUpperCase(Locale.ROOT),
                normalizeOptional(request.duration()),
                request.startTiming(),
                normalizeOptional(request.classTiming()),
                normalizeOptional(request.examDetails()),
                normalizeOptional(request.detailsMarkdown())
        );
        Course saved = courseRepository.save(course);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<CourseResponse> listCourses() {
        return courseRepository.findAllByOrderByNameAscIdAsc()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CourseResponse> listTeacherCourses() {
        return courseRepository.findAllByOrderByIdDesc()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public StudentProfileResponse getProfile(AppUser student) {
        AppUser current = userRepository.findById(student.getId())
                .orElse(student);
        CourseResponse currentCourse = current.getCourseId() == null
                ? null
                : courseRepository.findById(current.getCourseId())
                        .map(this::toResponse)
                        .orElse(null);
        return new StudentProfileResponse(
                current.getId(),
                current.getUsername(),
                current.getDisplayName(),
                current.getRole().name(),
                currentCourse,
                listCourses()
        );
    }

    @Transactional
    public StudentProfileResponse assignCourse(AppUser student, Long courseId) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Course not found"
                ));
        AppUser managedStudent = userRepository.findById(student.getId())
                .filter(user -> user.getRole() == UserRole.STUDENT)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.FORBIDDEN,
                        "Student access required"
                ));
        managedStudent.assignCourse(course.getId());
        userRepository.save(managedStudent);
        return getProfile(managedStudent);
    }

    @Transactional(readOnly = true)
    public CourseResponse requireCourse(Long courseId) {
        return courseRepository.findById(courseId)
                .map(this::toResponse)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Course not found"
                ));
    }

    private CourseResponse toResponse(Course course) {
        long subscribed = userRepository.countByRoleAndCourseId(
                UserRole.STUDENT,
                course.getId()
        );
        return CourseResponse.from(course, subscribed);
    }

    private String requireTrimmed(String value) {
        return value == null ? "" : value.strip();
    }

    private String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
