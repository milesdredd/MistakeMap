package com.mistakemap.course;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.AppUserRepository;
import com.mistakemap.auth.UserRole;
import com.mistakemap.web.ApiException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
                normalizeTopics(request.topics()),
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
        Course course = requireOwnedCourse(teacher, courseId);
        course.updateDetails(
                requireTrimmed(request.name()),
                normalizeOptional(request.description()),
                requireTrimmed(request.exam()).toUpperCase(Locale.ROOT),
                normalizeOptional(request.duration()),
                request.startTiming(),
                normalizeOptional(request.classTiming()),
                normalizeOptional(request.examDetails()),
                normalizeOptional(request.detailsMarkdown()),
                normalizeTopics(request.topics())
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
    public List<CourseResponse> listTeacherCourses(AppUser teacher) {
        return courseRepository.findAllByCreatedByOrderByIdDesc(teacher.getId())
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

    @Transactional(readOnly = true)
    public Course requireOwnedCourse(AppUser teacher, Long courseId) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Course not found"
                ));
        if (teacher == null
                || teacher.getId() == null
                || course.getCreatedBy() == null
                || !course.getCreatedBy().equals(teacher.getId())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Course access required"
            );
        }
        return course;
    }

    private CourseResponse toResponse(Course course) {
        long subscribed = userRepository.countByRoleAndCourseId(
                UserRole.STUDENT,
                course.getId()
        );
        return CourseResponse.from(course, parseTopics(course.getTopicsText()), subscribed);
    }

    private String normalizeTopics(List<String> topics) {
        if (topics == null || topics.isEmpty()) {
            return null;
        }
        Map<String, String> unique = new LinkedHashMap<>();
        for (String topic : topics) {
            if (topic == null) {
                continue;
            }
            String cleaned = topic.strip().replaceAll("\\s+", " ");
            if (cleaned.isEmpty()) {
                continue;
            }
            if (cleaned.length() > 120) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Each topic must be at most 120 characters"
                );
            }
            unique.putIfAbsent(cleaned.toLowerCase(Locale.ROOT), cleaned);
        }
        if (unique.isEmpty()) {
            return null;
        }
        if (unique.size() > 100) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "A course can have at most 100 topics"
            );
        }
        return String.join("\n", unique.values());
    }

    private List<String> parseTopics(String topicsText) {
        if (topicsText == null || topicsText.isBlank()) {
            return List.of();
        }
        List<String> topics = new ArrayList<>();
        for (String line : topicsText.split("\n")) {
            String trimmed = line.strip();
            if (!trimmed.isEmpty()) {
                topics.add(trimmed);
            }
        }
        return topics;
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
