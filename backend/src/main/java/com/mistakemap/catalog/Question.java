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

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "question_misconception",
            joinColumns = @JoinColumn(name = "question_id"),
            inverseJoinColumns = @JoinColumn(name = "misconception_key")
    )
    private Set<MisconceptionCatalog> targetMisconceptions = new HashSet<>();

    protected Question() {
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

    public Set<MisconceptionCatalog> getTargetMisconceptions() {
        return targetMisconceptions;
    }
}
