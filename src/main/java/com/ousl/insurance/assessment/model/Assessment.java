package com.ousl.insurance.assessment.model;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "assessments")
public class Assessment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID assessmentId;

    @Column(nullable = false, unique = true)
    private String jobId;

    @Column(nullable = false)
    private String claimId;

    @Column(nullable = false)
    private String imageId;

    // Phase 10 Part I - Original S3 image location
    @Column(length = 255)
    private String aiSourceBucket;

    @Column(length = 1024)
    private String aiSourceObjectKey;

    // Null means the repair estimate has not been calculated.
    @Column(nullable = true)
    private Integer totalEstimatedLkr = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AssessmentStatus assessmentStatus =
            AssessmentStatus.PENDING;

    @Column(nullable = false)
    private boolean reviewRequired = true;

    @Enumerated(EnumType.STRING)
    @Column(length = 64)
    private ManualReviewReason manualReviewReason;

    // Business revision, not an editable repair price. Existing rows start at 1.
    @Column(nullable = false, columnDefinition = "integer default 1")
    private int version = 1;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @OneToMany(
            mappedBy = "assessment",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<DetectedDamage> detectedDamages =
            new ArrayList<>();

    // Required by JPA
    protected Assessment() {
    }

    // Existing constructor
    public Assessment(
            String jobId,
            String claimId,
            String imageId) {

        if (jobId == null || jobId.isBlank()) {

            throw new IllegalArgumentException(
                    "Job ID is required."
            );
        }

        if (claimId == null || claimId.isBlank()) {

            throw new IllegalArgumentException(
                    "Claim ID is required."
            );
        }

        if (imageId == null || imageId.isBlank()) {

            throw new IllegalArgumentException(
                    "Image ID is required."
            );
        }

        this.jobId = jobId;
        this.claimId = claimId;
        this.imageId = imageId;
    }

    @PrePersist
    protected void onCreate() {

        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    // Phase 10 Part I:
    // Record the original AWS S3 image location.
    public void recordAiSource(
            String bucket,
            String objectKey) {

        if (bucket == null
                || bucket.isBlank()
                || bucket.length() > 255) {

            throw new IllegalArgumentException(
                    "Invalid S3 bucket name."
            );
        }

        if (objectKey == null
                || objectKey.isBlank()
                || objectKey.length() > 1024) {

            throw new IllegalArgumentException(
                    "Invalid S3 object key."
            );
        }

        if (assessmentId != null
                || aiSourceBucket != null
                || aiSourceObjectKey != null) {

            throw new IllegalStateException(
                    "AI source cannot be modified."
            );
        }

        this.aiSourceBucket = bucket;
        this.aiSourceObjectKey = objectKey;
    }

    // Add damage and calculate its repair cost
    public void addDamage(
            DamageType damageType,
            int rateLkr) {

        if (assessmentStatus
                == AssessmentStatus.REVIEW_REQUIRED) {

            throw new IllegalStateException(
                    "Cannot add damage rates to an assessment requiring manual review."
            );
        }

        if (assessmentStatus
                == AssessmentStatus.COMPLETED) {

            throw new IllegalStateException(
                    "Cannot modify a completed assessment."
            );
        }

        if (damageType == null) {

            throw new IllegalArgumentException(
                    "Damage type is required."
            );
        }

        if (rateLkr <= 0) {

            throw new IllegalArgumentException(
                    "Damage rate must be greater than zero."
            );
        }

        boolean alreadyExists =
                detectedDamages.stream()
                        .anyMatch(damage ->
                                damage.getDamageType()
                                        == damageType
                        );

        if (alreadyExists) {
            return;
        }

        int updatedTotal =
                Math.addExact(
                        totalEstimatedLkr,
                        rateLkr
                );

        DetectedDamage detectedDamage =
                new DetectedDamage(
                        this,
                        damageType,
                        rateLkr
                );

        detectedDamages.add(detectedDamage);

        totalEstimatedLkr = updatedTotal;
    }

    // Complete a successful preliminary assessment
    public void markCompleted() {

        if (assessmentStatus
                == AssessmentStatus.REVIEW_REQUIRED) {

            throw new IllegalStateException(
                    "Cannot complete an assessment requiring manual review."
            );
        }

        this.assessmentStatus =
                AssessmentStatus.COMPLETED;
    }

    // Handle uncertain AI predictions
    public void markReviewRequired(
            ManualReviewReason reason) {

        if (reason == null) {

            throw new IllegalArgumentException(
                    "Manual review reason is required."
            );
        }

        if (assessmentStatus
                != AssessmentStatus.PENDING) {

            throw new IllegalStateException(
                    "Only pending assessments can require manual review."
            );
        }

        if (!detectedDamages.isEmpty()) {

            throw new IllegalStateException(
                    "Manual review must be determined before adding damage rates."
            );
        }

        this.assessmentStatus =
                AssessmentStatus.REVIEW_REQUIRED;

        this.reviewRequired = true;

        this.manualReviewReason = reason;

        this.totalEstimatedLkr = null;
    }

    // Reopen an assessment only through the controlled manual correction workflow.
    // Keep the same damage row if the reviewer selects the same category.
    public void prepareManualCorrection(DamageType selectedType) {
        if (assessmentStatus == AssessmentStatus.PENDING) {
            throw new IllegalStateException("Cannot edit a pending assessment.");
        }
        detectedDamages.removeIf(damage -> damage.getDamageType() != selectedType);
        totalEstimatedLkr = detectedDamages.stream()
                .mapToInt(DetectedDamage::getRateLkr).sum();
        assessmentStatus = AssessmentStatus.PENDING;
        manualReviewReason = null;
        version = Math.incrementExact(version);
    }

    public void markManuallyReviewed() {
        if (assessmentStatus != AssessmentStatus.COMPLETED) {
            throw new IllegalStateException("Complete the assessment first.");
        }
        reviewRequired = false;
        manualReviewReason = null;
    }

    public int getVersion() {
        return version;
    }

    // Getters

    public UUID getAssessmentId() {
        return assessmentId;
    }

    public String getJobId() {
        return jobId;
    }

    public String getClaimId() {
        return claimId;
    }

    public String getImageId() {
        return imageId;
    }

    public String getAiSourceBucket() {
        return aiSourceBucket;
    }

    public String getAiSourceObjectKey() {
        return aiSourceObjectKey;
    }

    public Integer getTotalEstimatedLkr() {
        return totalEstimatedLkr;
    }

    public AssessmentStatus getAssessmentStatus() {
        return assessmentStatus;
    }

    public AssessmentStatus getStatus() {
        return assessmentStatus;
    }

    public boolean isReviewRequired() {
        return reviewRequired;
    }

    public ManualReviewReason getManualReviewReason() {
        return manualReviewReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public List<DetectedDamage> getDetectedDamages() {

        return Collections.unmodifiableList(
                detectedDamages
        );
    }
}
