package com.mistakemap.syllabus;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * Public curriculum objective derived deterministically from the seeded
 * question catalog. It contains no student-specific data.
 */
public record SharedSyllabusObjective(
        String key,
        String exam,
        String topic,
        String subtopic,
        Set<String> misconceptionKeys
) {

    public SharedSyllabusObjective {
        key = key == null ? "" : key;
        exam = exam == null ? "" : exam;
        topic = topic == null ? "" : topic;
        subtopic = subtopic == null ? "" : subtopic;
        TreeSet<String> sortedKeys = new TreeSet<>();
        if (misconceptionKeys != null) {
            for (String misconceptionKey : misconceptionKeys) {
                if (misconceptionKey != null && !misconceptionKey.isBlank()) {
                    sortedKeys.add(misconceptionKey);
                }
            }
        }
        misconceptionKeys = Collections.unmodifiableSet(sortedKeys);
    }
}
