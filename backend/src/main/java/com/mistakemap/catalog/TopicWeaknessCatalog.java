package com.mistakemap.catalog;

import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * Resolves a topic-based weakness entry used when no specific misconception applies.
 * Replaces the legacy "general.unclassified_error" catch-all so weaknesses always
 * represent a real topic the student could not solve.
 */
@Service
public class TopicWeaknessCatalog {

    public static final String LEGACY_UNCLASSIFIED_KEY = "general.unclassified_error";
    private static final String PREFIX = "ai.topic.";

    private final MisconceptionCatalogRepository catalogRepository;

    public TopicWeaknessCatalog(MisconceptionCatalogRepository catalogRepository) {
        this.catalogRepository = catalogRepository;
    }

    public MisconceptionCatalog ensureForTopic(
            String topic,
            String subtopic,
            String exam
    ) {
        String safeTopic = topic == null || topic.isBlank() ? "General" : topic.strip();
        String key = PREFIX + slug(safeTopic);
        return catalogRepository.findById(key).orElseGet(() -> {
            String label = safeTopic.length() > 160 ? safeTopic.substring(0, 160) : safeTopic;
            String description = subtopic == null || subtopic.isBlank()
                    ? "Unable to solve questions in " + safeTopic + "."
                    : "Unable to solve questions in " + safeTopic + " (" + subtopic.strip() + ").";
            String examScope = exam == null || exam.isBlank()
                    ? null
                    : (exam.length() > 20 ? exam.substring(0, 20) : exam);
            return catalogRepository.saveAndFlush(new MisconceptionCatalog(
                    key,
                    label,
                    description,
                    examScope
            ));
        });
    }

    private String slug(String value) {
        String slug = value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) {
            slug = "general";
        }
        return slug.length() > 60 ? slug.substring(0, 60) : slug;
    }
}
