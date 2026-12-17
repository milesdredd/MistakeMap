package com.mistakemap.syllabus;

import java.util.List;
import java.util.Objects;

/**
 * Optional shared curriculum signal matched from the shared Geniffy space
 * against local public catalog objectives.
 */
public record SharedSyllabusContext(List<SharedSyllabusObjective> objectives) {

    public SharedSyllabusContext {
        objectives = objectives == null
                ? List.of()
                : objectives.stream().filter(Objects::nonNull).toList();
    }

    public static SharedSyllabusContext empty() {
        return new SharedSyllabusContext(List.of());
    }

    public boolean isEmpty() {
        return objectives.isEmpty();
    }
}
