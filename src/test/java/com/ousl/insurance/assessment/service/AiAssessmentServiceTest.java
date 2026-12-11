
package com.ousl.insurance.assessment.service;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ousl.insurance.assessment.exception.AiClassificationException;
import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.model.ManualReviewReason;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiAssessmentServiceTest {

    private static final String JOB_ID =
            "JOB-AI-001";

    private static final String CLAIM_ID =
            "CLM-AI-001";

    private static final String IMAGE_ID =
            "IMG-AI-001";

    private static final String BUCKET =
            "test-assessment-bucket";

    private static final String OBJECT_KEY =
            "member04-ai-dataset/Inference-Demo/car.jpg";

    private RekognitionClassificationService
            classificationService;

    private DamageRateService damageRateService;

    private AiAssessmentService aiAssessmentService;

    @BeforeEach
    void setUp() {

        // Mock only the AWS classification operation.

        classificationService = mock(
                RekognitionClassificationService.class
        );

        // Use the real confidence validation service.

        AiConfidenceValidationService
                confidenceValidationService =
                new AiConfidenceValidationService();

        // Use the real manual review service.

        ManualReviewService manualReviewService =
                new ManualReviewService();

        // Use the real damage rate service.
        // Spy allows verification of method calls.

        damageRateService = spy(
                new DamageRateService()
        );

        aiAssessmentService =
                new AiAssessmentService(
                        classificationService,
                        confidenceValidationService,
                        manualReviewService,
                        damageRateService
                );
    }

    // Test 01:
    // Accepted bumper damage.

    @Test
    void shouldCalculateBumperDamageEstimate() {

        mockPredictions(
                93.0f,
                10.0f,
                25.0f
        );

        Assessment assessment = process();

        assertCompletedDamage(
                assessment,
                DamageType.Bumper_Damage,
                25000
        );

        verify(classificationService, times(1))
                .classify(BUCKET, OBJECT_KEY);

        verify(damageRateService, times(1))
                .applyDamageRates(
                        assessment,
                        List.of(DamageType.Bumper_Damage)
                );
    }

    // Test 02:
    // Accepted windscreen damage.

    @Test
    void shouldCalculateWindscreenDamageEstimate() {

        mockPredictions(
                15.0f,
                96.0f,
                20.0f
        );

        Assessment assessment = process();

        assertCompletedDamage(
                assessment,
                DamageType.Windscreen_Damage,
                65000
        );

        verify(damageRateService, times(1))
                .applyDamageRates(
                        assessment,
                        List.of(DamageType.Windscreen_Damage)
                );
    }

    // Test 03:
    // Accepted no-target damage.

    @Test
    void shouldCompleteAcceptedNoTargetDamage() {

        mockPredictions(
                15.0f,
                10.0f,
                92.0f
        );

        Assessment assessment = process();

        assertEquals(
                AssessmentStatus.COMPLETED,
                assessment.getStatus()
        );

        assertEquals(
                Integer.valueOf(0),
                assessment.getTotalEstimatedLkr()
        );

        assertTrue(
                assessment.getDetectedDamages().isEmpty()
        );

        assertNull(
                assessment.getManualReviewReason()
        );

        assertTrue(
                assessment.isReviewRequired()
        );

        verifyNoInteractions(damageRateService);
    }

    // Test 04:
    // Reject weak negative predictions.

    @Test
    void shouldRequireReviewForLowConfidenceNegative() {

        mockPredictions(
                20.0f,
                30.0f,
                40.393f
        );

        Assessment assessment = process();

        assertManualReview(
                assessment,
                ManualReviewReason.LOW_CONFIDENCE
        );

        verifyNoInteractions(damageRateService);
    }

    // Test 05:
    // Reject ambiguous competing predictions.

    @Test
    void shouldRequireReviewForAmbiguousPrediction() {

        mockPredictions(
                85.0f,
                78.0f,
                10.0f
        );

        Assessment assessment = process();

        assertManualReview(
                assessment,
                ManualReviewReason.AMBIGUOUS_PREDICTION
        );

        verifyNoInteractions(damageRateService);
    }

    // Test 06:
    // Handle empty AI prediction results.

    @Test
    void shouldRequireReviewWhenNoPredictionsReturned() {

        when(classificationService.classify(
                BUCKET,
                OBJECT_KEY
        )).thenReturn(List.of());

        Assessment assessment = process();

        assertManualReview(
                assessment,
                ManualReviewReason.NO_PREDICTIONS
        );

        verifyNoInteractions(damageRateService);
    }

    // Test 07:
    // Handle incomplete AI label sets.

    @Test
    void shouldRequireReviewForIncompleteLabels() {

        when(classificationService.classify(
                BUCKET,
                OBJECT_KEY
        )).thenReturn(
                List.of(
                        new AiLabelPrediction(
                                "Bumper_Damage",
                                93.0f
                        )
                )
        );

        Assessment assessment = process();

        assertManualReview(
                assessment,
                ManualReviewReason.INCOMPLETE_LABEL_SET
        );

        verifyNoInteractions(damageRateService);
    }

    // Test 08:
    // AWS technical failures must not generate
    // a completed or zero-cost assessment.

    @Test
    void shouldPropagateAwsClassificationFailure() {

        AiClassificationException awsFailure =
                new AiClassificationException(
                        "Simulated AWS communication failure."
                );

        when(classificationService.classify(
                BUCKET,
                OBJECT_KEY
        )).thenThrow(awsFailure);

        AiClassificationException result =
                assertThrows(
                        AiClassificationException.class,
                        this::process
                );

        assertSame(
                awsFailure,
                result
        );

        verifyNoInteractions(damageRateService);
    }

    // Test 09:
    // Reject invalid assessment identifiers
    // before contacting AWS.

    @Test
    void shouldRejectInvalidIdentifiersBeforeAwsCall() {

        assertThrows(
                IllegalArgumentException.class,
                () -> aiAssessmentService.processAssessment(
                        "",
                        CLAIM_ID,
                        IMAGE_ID,
                        BUCKET,
                        OBJECT_KEY
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> aiAssessmentService.processAssessment(
                        JOB_ID,
                        "",
                        IMAGE_ID,
                        BUCKET,
                        OBJECT_KEY
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> aiAssessmentService.processAssessment(
                        JOB_ID,
                        CLAIM_ID,
                        "",
                        BUCKET,
                        OBJECT_KEY
                )
        );

        verifyNoInteractions(classificationService);

        verifyNoInteractions(damageRateService);
    }

    // Helper method:
    // Create predefined AWS prediction results.

    private void mockPredictions(
            float bumper,
            float windscreen,
            float noTarget) {

        when(classificationService.classify(
                BUCKET,
                OBJECT_KEY
        )).thenReturn(
                List.of(
                        new AiLabelPrediction(
                                "Bumper_Damage",
                                bumper
                        ),
                        new AiLabelPrediction(
                                "Windscreen_Damage",
                                windscreen
                        ),
                        new AiLabelPrediction(
                                "No_Target_Damage",
                                noTarget
                        )
                )
        );
    }

    // Helper method:
    // Execute the complete assessment workflow.

    private Assessment process() {

        return aiAssessmentService.processAssessment(
                JOB_ID,
                CLAIM_ID,
                IMAGE_ID,
                BUCKET,
                OBJECT_KEY
        );
    }

    // Helper method:
    // Verify a successful damage assessment.

    private void assertCompletedDamage(
            Assessment assessment,
            DamageType expectedDamage,
            int expectedRate) {

        assertEquals(
                JOB_ID,
                assessment.getJobId()
        );

        assertEquals(
                CLAIM_ID,
                assessment.getClaimId()
        );

        assertEquals(
                IMAGE_ID,
                assessment.getImageId()
        );

        assertEquals(
                AssessmentStatus.COMPLETED,
                assessment.getStatus()
        );

        assertEquals(
                Integer.valueOf(expectedRate),
                assessment.getTotalEstimatedLkr()
        );

        assertEquals(
                1,
                assessment.getDetectedDamages().size()
        );

        assertEquals(
                expectedDamage,
                assessment.getDetectedDamages()
                        .get(0)
                        .getDamageType()
        );

        assertEquals(
                expectedRate,
                assessment.getDetectedDamages()
                        .get(0)
                        .getRateLkr()
        );

        assertNull(
                assessment.getManualReviewReason()
        );

        assertTrue(
                assessment.isReviewRequired()
        );

        // Database saving has not occurred yet.

        assertNull(
                assessment.getAssessmentId()
        );
    }

    // Helper method:
    // Verify an uncertain assessment.

    private void assertManualReview(
            Assessment assessment,
            ManualReviewReason expectedReason) {

        assertEquals(
                AssessmentStatus.REVIEW_REQUIRED,
                assessment.getStatus()
        );

        assertEquals(
                expectedReason,
                assessment.getManualReviewReason()
        );

        assertNull(
                assessment.getTotalEstimatedLkr()
        );

        assertTrue(
                assessment.getDetectedDamages().isEmpty()
        );

        assertTrue(
                assessment.isReviewRequired()
        );

        assertNull(
                assessment.getAssessmentId()
        );
    }
}
