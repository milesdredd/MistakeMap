package com.mistakemap.attempt;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "student_misconception")
public class StudentMisconception {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attempt_id", nullable = false, unique = true)
    private Attempt attempt;

    @Column(name = "proposed_misconception_key", nullable = false, length = 100)
    private String proposedMisconceptionKey;

    @Column(name = "confirmed_misconception_key", length = 100)
    private String confirmedMisconceptionKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "confirmation_state", nullable = false, length = 20)
    private ConfirmationState confirmationState;

    @Column(name = "proposed_at", nullable = false)
    private Instant proposedAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    protected StudentMisconception() {
    }

    public StudentMisconception(
            Attempt attempt,
            String proposedMisconceptionKey,
            Instant proposedAt
    ) {
        this.attempt = attempt;
        this.proposedMisconceptionKey = proposedMisconceptionKey;
        this.confirmationState = ConfirmationState.PROPOSED;
        this.proposedAt = proposedAt;
    }

    public void confirm(String misconceptionKey, Instant confirmedAt) {
        this.confirmedMisconceptionKey = misconceptionKey;
        this.confirmationState = ConfirmationState.CONFIRMED;
        this.confirmedAt = confirmedAt;
    }

    public Long getId() {
        return id;
    }

    public Attempt getAttempt() {
        return attempt;
    }

    public String getProposedMisconceptionKey() {
        return proposedMisconceptionKey;
    }

    public String getConfirmedMisconceptionKey() {
        return confirmedMisconceptionKey;
    }

    public ConfirmationState getConfirmationState() {
        return confirmationState;
    }

    public Instant getProposedAt() {
        return proposedAt;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }
}
