package com.ousl.insurance.assessment.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.dto.DetectedDamageResponse;
import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.repository.AssessmentRepository;

@Service
@Profile("aws-ai")
public class AiAssessmentPersistenceService {

    private final AssessmentRepository
            assessmentRepository;

    private final AiAssessmentService
            aiAssessmentService;

    private final TransactionTemplate
            transactionTemplate;

    private final ResultOutboxService resultOutbox;

    public AiAssessmentPersistenceService(
            AssessmentRepository assessmentRepository,
            AiAssessmentService aiAssessmentService,
            PlatformTransactionManager transactionManager,
            ResultOutboxService resultOutbox) {

        this.resultOutbox = resultOutbox;

        this.assessmentRepository =
                assessmentRepository;

        this.aiAssessmentService =
                aiAssessmentService;

        this.transactionTemplate =
                new TransactionTemplate(
                        transactionManager
                );

        this.transactionTemplate.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );
    }

    public AssessmentResponse processAndSave(
            String jobId,
            String claimId,
            String imageId,
            String bucket,
            String objectKey) {

        return saveOnce(jobId, claimId, imageId, bucket, objectKey,
                () -> aiAssessmentService.processAssessment(jobId, claimId, imageId, bucket, objectKey));
    }

    public AssessmentResponse processAndSaveFromMember03(String jobId, String claimId,
            String imageId, String bucket, String objectKey, Member03ImageClient imageClient) {
        Objects.requireNonNull(imageClient);
        return saveOnce(jobId, claimId, imageId, bucket, objectKey,
                () -> aiAssessmentService.processAssessmentBytes(jobId, claimId, imageId,
                        imageClient.downloadImage(imageId, bucket, objectKey)));
    }

    /** Process a direct upload using the same persistence and replay checks. */
    public AssessmentResponse processUpload(String jobId, String claimId,
            String imageId, byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0
                || imageBytes.length > 4 * 1024 * 1024) {
            throw new IllegalArgumentException("Invalid image size.");
        }
        byte[] bytes = imageBytes.clone();
        String fingerprint;
        try {
            fingerprint = java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
        // Reserved marker cannot be a valid S3 bucket name.
        return saveOnce(jobId, claimId, imageId, "direct:upload", "sha256:" + fingerprint,
                () -> aiAssessmentService.processAssessmentBytes(jobId, claimId, imageId, bytes));
    }

    private AssessmentResponse saveOnce(String jobId, String claimId, String imageId,
            String bucket, String objectKey, java.util.function.Supplier<Assessment> classify) {
        // Step 01: Validate request information.

        validateRequest(
                jobId,
                claimId,
                imageId,
                bucket,
                objectKey
        );

        // Step 02: Check whether the job
        // has already been processed.

        Optional<AssessmentResponse> existing =
                findExisting(
                        jobId,
                        claimId,
                        imageId,
                        bucket,
                        objectKey
                );

        // Return the original assessment
        // without contacting AWS again.

        if (existing.isPresent()) {

            return existing.get();
        }

        // Step 03: Perform AI processing.
        // This happens outside our database transaction.

        Assessment assessment =
                classify.get();

        // Step 04: Record the S3 reference or direct-upload fingerprint.

        assessment.recordAiSource(
                bucket,
                objectKey
        );

        // Step 05: Save the completed or uncertain assessment.

        try {

            return Objects.requireNonNull(
                    transactionTemplate.execute(
                            transactionStatus -> {

                                // Check again before saving.

                                Optional<AssessmentResponse>
                                        previous =
                                        findExistingInTransaction(
                                                jobId,
                                                claimId,
                                                imageId,
                                                bucket,
                                                objectKey
                                        );

                                if (previous.isPresent()) {

                                    return previous.get();
                                }

                                Assessment saved =
                                        assessmentRepository
                                                .saveAndFlush(
                                                        assessment
                                                );

                                // Persist the result event in the SAME database transaction.
                                resultOutbox.enqueue(saved);
                                return toResponse(saved);
                            }
                    )
            );

        } catch (DataIntegrityViolationException exception) {

            // Another request may have inserted
            // the same job concurrently.

            Optional<AssessmentResponse> concurrentResult =
                    findExisting(
                            jobId,
                            claimId,
                            imageId,
                            bucket,
                            objectKey
                    );

            if (concurrentResult.isPresent()) {

                return concurrentResult.get();
            }

            // If it is a different database error,
            // do not hide the original exception.

            throw exception;
        }
    }

    // Retrieve an existing assessment in a new transaction.

    private Optional<AssessmentResponse> findExisting(
            String jobId,
            String claimId,
            String imageId,
            String bucket,
            String objectKey) {

        return Objects.requireNonNull(
                transactionTemplate.execute(
                        transactionStatus ->
                                findExistingInTransaction(
                                        jobId,
                                        claimId,
                                        imageId,
                                        bucket,
                                        objectKey
                                )
                )
        );
    }

    // Find and validate an existing job.

    private Optional<AssessmentResponse>
            findExistingInTransaction(
                    String jobId,
                    String claimId,
                    String imageId,
                    String bucket,
                    String objectKey) {

        return assessmentRepository
                .findByJobId(jobId)
                .map(existing -> {

                    validateExistingJob(
                            existing,
                            claimId,
                            imageId,
                            bucket,
                            objectKey
                    );

                    return toResponse(existing);
                });
    }

    // Verify that a repeated job contains
    // the same request information.

    private void validateExistingJob(
            Assessment existing,
            String claimId,
            String imageId,
            String bucket,
            String objectKey) {

        boolean sameRequest =
                Objects.equals(
                        existing.getClaimId(),
                        claimId
                )

                && Objects.equals(
                        existing.getImageId(),
                        imageId
                )

                && Objects.equals(
                        existing.getAiSourceBucket(),
                        bucket
                )

                && Objects.equals(
                        existing.getAiSourceObjectKey(),
                        objectKey
                );

        if (!sameRequest) {

            throw new IllegalStateException(
                    "Job ID already exists with different request details."
            );
        }

        if (existing.getStatus()
                != AssessmentStatus.COMPLETED

                && existing.getStatus()
                != AssessmentStatus.REVIEW_REQUIRED) {

            throw new IllegalStateException(
                    "Existing assessment has not finished processing."
            );
        }
    }

    // Validate input before contacting AWS.

    private void validateRequest(
            String jobId,
            String claimId,
            String imageId,
            String bucket,
            String objectKey) {

        requireText(jobId, "Job ID", 255);

        requireText(claimId, "Claim ID", 255);

        requireText(imageId, "Image ID", 255);

        requireText(bucket, "S3 bucket", 255);

        requireText(objectKey, "S3 object key", 1024);
    }

    private void requireText(
            String value,
            String fieldName,
            int maxLength) {

        if (value == null
                || value.isBlank()
                || value.length() > maxLength) {

            throw new IllegalArgumentException(
                    fieldName + " is invalid."
            );
        }
    }

    // Convert the database entity into
    // our existing REST response format.

    private AssessmentResponse toResponse(
            Assessment assessment) {

        List<DetectedDamageResponse> damages =
                assessment.getDetectedDamages()
                        .stream()
                        .map(damage ->
                                new DetectedDamageResponse(
                                        damage.getDamageType(),
                                        damage.getRateLkr()
                                )
                        )
                        .toList();

        return new AssessmentResponse(

                assessment.getAssessmentId(),

                assessment.getClaimId(),

                "CAR",

                damages,

                assessment.getTotalEstimatedLkr(),

                assessment.getAssessmentStatus(),

                assessment.isReviewRequired(),
                assessment.getVersion()
        );
    }
}
