package com.mistakemap.syllabus;

import com.mistakemap.catalog.MisconceptionCatalog;
import com.mistakemap.catalog.Question;
import com.mistakemap.catalog.QuestionRepository;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds a small deterministic set of public syllabus objectives directly from
 * the existing active question catalog. No new syllabus table is required.
 */
@Service
public class SharedSyllabusObjectiveCatalog {

    private final QuestionRepository questionRepository;

    public SharedSyllabusObjectiveCatalog(QuestionRepository questionRepository) {
        this.questionRepository = questionRepository;
    }

    @Transactional(readOnly = true)
    public List<SharedSyllabusObjective> loadObjectives() {
        Map<String, ObjectiveAccumulator> grouped = new TreeMap<>();
        for (Question question : questionRepository.findPublicCatalogForAdaptive()) {
            if (question == null || question.getId() == null) {
                continue;
            }
            String exam = clean(question.getExam());
            String topic = clean(question.getTopic());
            String subtopic = clean(question.getSubtopic());
            if (exam.isEmpty() || topic.isEmpty() || subtopic.isEmpty()) {
                continue;
            }
            String key = normalizePart(exam) + "."
                    + normalizePart(topic) + "."
                    + normalizePart(subtopic);
            if (key.equals("..")) {
                continue;
            }

            ObjectiveAccumulator accumulator = grouped.computeIfAbsent(
                    key,
                    ignored -> new ObjectiveAccumulator(key, exam, topic, subtopic)
            );
            accumulator.addMisconceptionKey(question.getPrimaryMisconceptionKey());
            for (MisconceptionCatalog misconception : question.getTargetMisconceptions()) {
                if (misconception != null) {
                    accumulator.addMisconceptionKey(misconception.getKey());
                }
            }
        }

        return grouped.values().stream()
                .map(ObjectiveAccumulator::toObjective)
                .toList();
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private String normalizePart(String value) {
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
    }

    private static final class ObjectiveAccumulator {
        private final String key;
        private final String exam;
        private final String topic;
        private final String subtopic;
        private final TreeSet<String> misconceptionKeys = new TreeSet<>();

        private ObjectiveAccumulator(
                String key,
                String exam,
                String topic,
                String subtopic
        ) {
            this.key = key;
            this.exam = exam;
            this.topic = topic;
            this.subtopic = subtopic;
        }

        private void addMisconceptionKey(String misconceptionKey) {
            if (misconceptionKey != null && !misconceptionKey.isBlank()) {
                misconceptionKeys.add(misconceptionKey);
            }
        }

        private SharedSyllabusObjective toObjective() {
            return new SharedSyllabusObjective(
                    key,
                    exam,
                    topic,
                    subtopic,
                    misconceptionKeys
            );
        }
    }
}
