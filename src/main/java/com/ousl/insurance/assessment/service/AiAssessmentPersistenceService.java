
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

    public AiAssessmentPersistenceService(
            AssessmentRepository assessmentRepository,
            AiAssessmentService aiAssessmentService,
            PlatformTransactionManager transactionManager) {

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
                aiAssessmentService.processAssessment(
                        jobId,
                        claimId,
                        imageId,
                        bucket,
                        objectKey
                );

        // Step 04: Record the original image location.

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

                assessment.isReviewRequired()
        );
    }
}
