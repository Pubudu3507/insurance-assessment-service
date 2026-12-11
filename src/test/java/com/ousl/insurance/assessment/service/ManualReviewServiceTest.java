
package com.ousl.insurance.assessment.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.model.ManualReviewReason;

import static org.junit.jupiter.api.Assertions.*;

class ManualReviewServiceTest {

    private ManualReviewService service;

    private Assessment assessment;

    @BeforeEach
    void setUp() {

        service = new ManualReviewService();

        assessment = new Assessment(
                "JOB-REVIEW-001",
                "CLM-001",
                "IMG-001"
        );
    }

    // Test 01: Record an uncertain prediction
    @Test
    void shouldMarkAssessmentForManualReview() {

        AiClassificationDecision decision =
                AiClassificationDecision.manualReview(
                        AiClassificationDecision.Reason
                                .LOW_CONFIDENCE
                );

        boolean result =
                service.applyIfRequired(
                        assessment,
                        decision
                );

        assertTrue(result);

        assertEquals(
                AssessmentStatus.REVIEW_REQUIRED,
                assessment.getStatus()
        );

        assertEquals(
                ManualReviewReason.LOW_CONFIDENCE,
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
    }

    // Test 02: Accepted damage is not sent
    // to the uncertainty review workflow.
    @Test
    void shouldAllowAcceptedDamageToContinue() {

        AiClassificationDecision decision =
                AiClassificationDecision.damageDetected(
                        DamageType.Bumper_Damage
                );

        boolean result =
                service.applyIfRequired(
                        assessment,
                        decision
                );

        assertFalse(result);

        assertEquals(
                AssessmentStatus.PENDING,
                assessment.getStatus()
        );

        assertNull(
                assessment.getManualReviewReason()
        );
    }

    // Test 03: Accepted no-target result
    // is not an uncertain prediction.
    @Test
    void shouldAllowAcceptedNoTargetToContinue() {

        AiClassificationDecision decision =
                AiClassificationDecision.noTargetDamage();

        boolean result =
                service.applyIfRequired(
                        assessment,
                        decision
                );

        assertFalse(result);

        assertEquals(
                AssessmentStatus.PENDING,
                assessment.getStatus()
        );

        assertNull(
                assessment.getManualReviewReason()
        );
    }

    // Test 04: Prevent completion after
    // the manual review decision.
    @Test
    void shouldPreventCompletionAfterManualReview() {

        assessment.markReviewRequired(
                ManualReviewReason.LOW_CONFIDENCE
        );

        assertThrows(
                IllegalStateException.class,
                assessment::markCompleted
        );

        assertEquals(
                AssessmentStatus.REVIEW_REQUIRED,
                assessment.getStatus()
        );

        assertNull(
                assessment.getTotalEstimatedLkr()
        );
    }

    // Test 05: Prevent damage rate calculation
    // after the manual review decision.
    @Test
    void shouldPreventAddingDamageAfterManualReview() {

        assessment.markReviewRequired(
                ManualReviewReason.AMBIGUOUS_PREDICTION
        );

        assertThrows(
                IllegalStateException.class,
                () -> assessment.addDamage(
                        DamageType.Bumper_Damage,
                        25000
                )
        );

        assertNull(
                assessment.getTotalEstimatedLkr()
        );

        assertTrue(
                assessment.getDetectedDamages().isEmpty()
        );
    }

    // Test 06: Prevent overriding
    // a previously completed assessment.
    @Test
    void shouldRejectReviewAfterCompletion() {

        assessment.addDamage(
                DamageType.Bumper_Damage,
                25000
        );

        assessment.markCompleted();

        assertThrows(
                IllegalStateException.class,
                () -> assessment.markReviewRequired(
                        ManualReviewReason.LOW_CONFIDENCE
                )
        );

        assertEquals(
                AssessmentStatus.COMPLETED,
                assessment.getStatus()
        );

        assertEquals(
                Integer.valueOf(25000),
                assessment.getTotalEstimatedLkr()
        );
    }

    // Test 07: Manual review must be determined
    // before applying damage rates.
    @Test
    void shouldRejectReviewAfterAddingDamage() {

        assessment.addDamage(
                DamageType.Windscreen_Damage,
                65000
        );

        assertThrows(
                IllegalStateException.class,
                () -> assessment.markReviewRequired(
                        ManualReviewReason.LOW_CONFIDENCE
                )
        );

        assertEquals(
                AssessmentStatus.PENDING,
                assessment.getStatus()
        );

        assertEquals(
                Integer.valueOf(65000),
                assessment.getTotalEstimatedLkr()
        );
    }
}
