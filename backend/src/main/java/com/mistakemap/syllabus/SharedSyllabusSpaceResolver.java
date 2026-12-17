package com.mistakemap.syllabus;

import org.springframework.stereotype.Component;

/**
 * Resolves the single deterministic space used for public shared syllabus
 * context. This identifier is fixed and is never derived from a student ID.
 */
@Component
public class SharedSyllabusSpaceResolver {

    public static final String SHARED_SYLLABUS_SPACE = "shared_syllabus_catalog_v1";

    public String resolve() {
        return SHARED_SYLLABUS_SPACE;
    }
}
