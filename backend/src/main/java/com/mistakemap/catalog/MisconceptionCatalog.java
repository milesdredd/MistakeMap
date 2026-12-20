package com.mistakemap.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "misconception_catalog")
public class MisconceptionCatalog {

    @Id
    @Column(name = "key", length = 100)
    private String key;

    @Column(name = "label", nullable = false, length = 160)
    private String label;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "exam_scope", length = 20)
    private String examScope;

    protected MisconceptionCatalog() {
    }

    public MisconceptionCatalog(
            String key,
            String label,
            String description,
            String examScope
    ) {
        this.key = key;
        this.label = label;
        this.description = description;
        this.examScope = examScope;
    }

    public String getKey() {
        return key;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    public String getExamScope() {
        return examScope;
    }
}
