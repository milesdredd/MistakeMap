package com.mistakemap.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "question")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "external_key", nullable = false, unique = true, length = 100)
    private String externalKey;

    @Column(name = "exam", nullable = false, length = 40)
    private String exam;

    @Column(name = "topic", nullable = false, length = 80)
    private String topic;

    @Column(name = "subtopic", nullable = false, length = 80)
    private String subtopic;

    @Column(name = "difficulty", nullable = false, length = 20)
    private String difficulty;

    @Column(name = "prompt", nullable = false, columnDefinition = "TEXT")
    private String prompt;

    @Column(name = "answer_type", nullable = false, length = 20)
    private String answerType;

    @Column(name = "correct_answer", nullable = false, columnDefinition = "TEXT")
    private String correctAnswer;

    @Column(name = "explanation", nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "primary_misconception_key", nullable = false, length = 100)
    private String primaryMisconceptionKey;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "course_id")
    private Long courseId;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "question_misconception",
            joinColumns = @JoinColumn(name = "question_id"),
            inverseJoinColumns = @JoinColumn(name = "misconception_key")
    )
    private Set<MisconceptionCatalog> targetMisconceptions = new HashSet<>();

    protected Question() {
    }

    public Question(
            String externalKey,
            String exam,
            String topic,
            String subtopic,
            String difficulty,
            String prompt,
            String answerType,
            String correctAnswer,
            String explanation,
            String primaryMisconceptionKey,
            boolean active,
            Long createdBy,
            Long courseId
    ) {
        this.externalKey = externalKey;
        this.exam = exam;
        this.topic = topic;
        this.subtopic = subtopic;
        this.difficulty = difficulty;
        this.prompt = prompt;
        this.answerType = answerType;
        this.correctAnswer = correctAnswer;
        this.explanation = explanation;
        this.primaryMisconceptionKey = primaryMisconceptionKey;
        this.active = active;
        this.createdBy = createdBy;
        this.courseId = courseId;
    }

    public Long getId() {
        return id;
    }

    public String getExternalKey() {
        return externalKey;
    }

    public String getExam() {
        return exam;
    }

    public String getTopic() {
        return topic;
    }

    public String getSubtopic() {
        return subtopic;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public String getPrompt() {
        return prompt;
    }

    public String getAnswerType() {
        return answerType;
    }

    public String getCorrectAnswer() {
        return correctAnswer;
    }

    public String getExplanation() {
        return explanation;
    }

    public String getPrimaryMisconceptionKey() {
        return primaryMisconceptionKey;
    }

    public boolean isActive() {
        return active;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Long getCourseId() {
        return courseId;
    }

    public Set<MisconceptionCatalog> getTargetMisconceptions() {
        return targetMisconceptions;
    }

    public void addTargetMisconception(MisconceptionCatalog misconception) {
        if (misconception != null) {
            this.targetMisconceptions.add(misconception);
        }
    }
}
