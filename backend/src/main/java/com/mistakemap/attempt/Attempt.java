package com.mistakemap.attempt;

import com.mistakemap.auth.AppUser;
import com.mistakemap.catalog.Question;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "attempt")
public class Attempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private AppUser student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    @Column(name = "submitted_answer", nullable = false, columnDefinition = "TEXT")
    private String submittedAnswer;

    @Column(name = "reasoning", nullable = false, columnDefinition = "TEXT")
    private String reasoning;

    @Column(name = "confidence", nullable = false)
    private Integer confidence;

    @Column(name = "time_taken_seconds", nullable = false)
    private Integer timeTakenSeconds;

    @Column(name = "correct", nullable = false)
    private boolean correct;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    @Column(name = "ai_feedback", columnDefinition = "TEXT")
    private String aiFeedback;

    @Column(name = "ai_solution", columnDefinition = "TEXT")
    private String aiSolution;

    protected Attempt() {
    }

    public Attempt(
            AppUser student,
            Question question,
            String submittedAnswer,
            String reasoning,
            Integer confidence,
            Integer timeTakenSeconds,
            boolean correct,
            Instant submittedAt,
            String idempotencyKey
    ) {
        this.student = student;
        this.question = question;
        this.submittedAnswer = submittedAnswer;
        this.reasoning = reasoning;
        this.confidence = confidence;
        this.timeTakenSeconds = timeTakenSeconds;
        this.correct = correct;
        this.submittedAt = submittedAt;
        this.idempotencyKey = idempotencyKey;
    }

    public Long getId() {
        return id;
    }

    public AppUser getStudent() {
        return student;
    }

    public Question getQuestion() {
        return question;
    }

    public String getSubmittedAnswer() {
        return submittedAnswer;
    }

    public String getReasoning() {
        return reasoning;
    }

    public Integer getConfidence() {
        return confidence;
    }

    public Integer getTimeTakenSeconds() {
        return timeTakenSeconds;
    }

    public boolean isCorrect() {
        return correct;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getAiFeedback() {
        return aiFeedback;
    }

    public String getAiSolution() {
        return aiSolution;
    }

    public void recordAiFeedback(String feedback, String solution) {
        this.aiFeedback = feedback;
        this.aiSolution = solution;
    }

    public void markCorrect() {
        this.correct = true;
    }
}
