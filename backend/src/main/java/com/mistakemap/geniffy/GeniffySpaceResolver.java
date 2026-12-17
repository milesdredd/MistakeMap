package com.mistakemap.geniffy;

import com.mistakemap.auth.AppUser;
import org.springframework.stereotype.Component;

@Component
public class GeniffySpaceResolver {

    private static final String SPACE_PREFIX = "student_";

    public String resolve(Long studentId) {
        if (studentId == null || studentId <= 0) {
            throw new IllegalArgumentException("A valid student identity is required");
        }
        return SPACE_PREFIX + studentId;
    }

    public String resolve(AppUser student) {
        if (student == null) {
            throw new IllegalArgumentException("A valid student identity is required");
        }
        return resolve(student.getId());
    }
}
