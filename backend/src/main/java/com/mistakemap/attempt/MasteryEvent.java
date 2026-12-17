package com.mistakemap.attempt;

import com.mistakemap.auth.AppUser;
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
@Table(name = "mastery_event")
public class MasteryEvent {

    public static final String CONFIRMED = "CONFIRMED";
    public static final String MASTERED = "MASTERED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private AppUser student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attempt_id", nullable = false)
    private Attempt attempt;

    @Column(name = "misconception_key", nullable = false, length = 100)
    private String misconceptionKey;

    @Column(name = "event_type", nullable = false, length = 20)
    private String eventType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected MasteryEvent() {
    }

    public MasteryEvent(
            AppUser student,
            Attempt attempt,
            String misconceptionKey,
            String eventType,
            Instant createdAt
    ) {
        this.student = student;
        this.attempt = attempt;
        this.misconceptionKey = misconceptionKey;
        this.eventType = eventType;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public AppUser getStudent() {
        return student;
    }

    public Attempt getAttempt() {
        return attempt;
    }

    public String getMisconceptionKey() {
        return misconceptionKey;
    }

    public String getEventType() {
        return eventType;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
