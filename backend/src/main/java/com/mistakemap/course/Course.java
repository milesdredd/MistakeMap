package com.mistakemap.course;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "course")
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "exam", nullable = false, length = 40)
    private String exam;

    @Column(name = "duration", length = 120)
    private String duration;

    @Column(name = "start_timing")
    private java.time.Instant startTiming;

    @Column(name = "class_timing", length = 200)
    private String classTiming;

    @Column(name = "exam_details", columnDefinition = "TEXT")
    private String examDetails;

    @Column(name = "details_markdown", columnDefinition = "TEXT")
    private String detailsMarkdown;

    @Column(name = "topics", columnDefinition = "TEXT")
    private String topicsText;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Course() {
    }

    public Course(
            String name,
            String description,
            String exam,
            String duration,
            java.time.Instant startTiming,
            String classTiming,
            String examDetails,
            String detailsMarkdown,
            String topicsText,
            Long createdBy,
            Instant createdAt
    ) {
        this.name = name;
        this.description = description;
        this.exam = exam;
        this.duration = duration;
        this.startTiming = startTiming;
        this.classTiming = classTiming;
        this.examDetails = examDetails;
        this.detailsMarkdown = detailsMarkdown;
        this.topicsText = topicsText;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }


    public void updateDetails(
            String name,
            String description,
            String exam,
            String duration,
            java.time.Instant startTiming,
            String classTiming,
            String examDetails,
            String detailsMarkdown,
            String topicsText
    ) {
        this.name = name;
        this.description = description;
        this.exam = exam;
        this.duration = duration;
        this.startTiming = startTiming;
        this.classTiming = classTiming;
        this.examDetails = examDetails;
        this.detailsMarkdown = detailsMarkdown;
        this.topicsText = topicsText;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getExam() {
        return exam;
    }

    public String getDuration() {
        return duration;
    }

    public java.time.Instant getStartTiming() {
        return startTiming;
    }

    public String getClassTiming() {
        return classTiming;
    }

    public String getExamDetails() {
        return examDetails;
    }

    public String getDetailsMarkdown() {
        return detailsMarkdown;
    }

    public String getTopicsText() {
        return topicsText;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
