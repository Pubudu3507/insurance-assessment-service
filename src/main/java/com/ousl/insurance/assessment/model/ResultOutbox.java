package com.ousl.insurance.assessment.model;

import com.ousl.insurance.assessment.dto.AiResultToClaimManager;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "assessment_result_outbox", uniqueConstraints = @UniqueConstraint(
        name = "uk_result_assessment_revision", columnNames = {"assessment_id", "revision"}))
public class ResultOutbox {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "assessment_id", nullable = false)
    private UUID assessmentId;
    @Column(nullable = false)
    private String imageId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AssessmentStatus assessmentStatus;
    @Column(name = "revision", nullable = false)
    private int revision;
    @Column(nullable = false)
    private boolean reviewRequired;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected ResultOutbox() {}

    public ResultOutbox(Assessment assessment) {
        this.assessmentId = assessment.getAssessmentId();
        this.imageId = assessment.getImageId();
        this.assessmentStatus = assessment.getAssessmentStatus();
        this.revision = assessment.getVersion();
        this.reviewRequired = assessment.isReviewRequired();
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }

    public AiResultToClaimManager toEvent() {
        return new AiResultToClaimManager(imageId, assessmentId, assessmentStatus,
                revision, reviewRequired);
    }
}
