package com.ousl.insurance.assessment.service;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import com.ousl.insurance.assessment.model.Assessment;

@Service
@Profile("aws-ai")
public class AiAssessmentService {

    private final RekognitionClassificationService
            classificationService;

    private final AiConfidenceValidationService
            confidenceValidationService;

    private final ManualReviewService
            manualReviewService;

    private final DamageRateService
            damageRateService;

    public AiAssessmentService(
            RekognitionClassificationService classificationService,
            AiConfidenceValidationService confidenceValidationService,
            ManualReviewService manualReviewService,
            DamageRateService damageRateService) {

        this.classificationService =
                classificationService;

        this.confidenceValidationService =
                confidenceValidationService;

        this.manualReviewService =
                manualReviewService;

        this.damageRateService =
                damageRateService;
    }

    public Assessment processAssessment(
            String jobId,
            String claimId,
            String imageId,
            String bucket,
            String objectKey) {

        return assess(jobId, claimId, imageId, () -> classificationService.classify(bucket, objectKey));
    }

    public Assessment processAssessmentBytes(String jobId, String claimId, String imageId, byte[] bytes) {
        return assess(jobId, claimId, imageId, () -> classificationService.classifyBytes(bytes));
    }

    private Assessment assess(String jobId, String claimId, String imageId,
            java.util.function.Supplier<List<AiLabelPrediction>> classify) {
        // Step 01:
        // Create a new pending assessment.
        // The constructor validates the supplied IDs.

        Assessment assessment = new Assessment(
                jobId,
                claimId,
                imageId
        );

        // Step 02:
        // Perform actual AWS Rekognition classification.

        List<AiLabelPrediction> predictions =
                classify.get();

        // Step 03:
        // Validate the returned AI predictions.

        AiClassificationDecision decision =
                confidenceValidationService.validate(
                        predictions
                );

        // Step 04:
        // Determine whether manual review is required.

        boolean manualReviewRequired =
                manualReviewService.applyIfRequired(
                        assessment,
                        decision
                );

        // Step 05:
        // Do not calculate a repair estimate when
        // the AI prediction is uncertain.

        if (manualReviewRequired) {

            return assessment;
        }

        // Step 06:
        // Calculate damage rates for an accepted
        // damage classification.

        switch (decision.outcome()) {

            case DAMAGE_DETECTED -> {

                damageRateService.applyDamageRates(
                        assessment,
                        decision.damageTypes()
                );
            }

            case NO_TARGET_DAMAGE -> {

                // No supported damage category detected.
                // Retain the existing zero estimate.
            }

            case REVIEW_REQUIRED -> {

                // Defensive check to prevent accidental
                // cost calculation for uncertain results.

                throw new IllegalStateException(
                        "Manual review decision was not applied."
                );
            }
        }

        // Step 07:
        // Mark the preliminary assessment as completed.

        assessment.markCompleted();

        return assessment;
    }
}
