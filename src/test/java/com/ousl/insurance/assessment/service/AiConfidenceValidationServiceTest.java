
package com.ousl.insurance.assessment.service;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.service
        .AiClassificationDecision.Outcome;
import com.ousl.insurance.assessment.service
        .AiClassificationDecision.Reason;

import static org.junit.jupiter.api.Assertions.*;

class AiConfidenceValidationServiceTest {

    private AiConfidenceValidationService service;

    @BeforeEach
    void setUp() {

        service = new AiConfidenceValidationService();
    }

    // Test 01: Accept reliable bumper classification
    @Test
    void shouldAcceptBumperDamage() {

        AiClassificationDecision result =
                service.validate(
                        predictions(93.0f, 10.0f, 25.0f)
                );

        assertEquals(
                Outcome.DAMAGE_DETECTED,
                result.outcome()
        );

        assertEquals(
                List.of(DamageType.Bumper_Damage),
                result.damageTypes()
        );

        assertEquals(Reason.ACCEPTED, result.reason());

        assertFalse(result.requiresManualReview());
    }

    // Test 02: Accept reliable windscreen classification
    @Test
    void shouldAcceptWindscreenDamage() {

        AiClassificationDecision result =
                service.validate(
                        predictions(15.0f, 96.0f, 20.0f)
                );

        assertEquals(
                Outcome.DAMAGE_DETECTED,
                result.outcome()
        );

        assertEquals(
                List.of(DamageType.Windscreen_Damage),
                result.damageTypes()
        );

        assertFalse(result.requiresManualReview());
    }

    // Test 03: Accept reliable no-target classification
    @Test
    void shouldAcceptNoTargetDamage() {

        AiClassificationDecision result =
                service.validate(
                        predictions(15.0f, 10.0f, 92.0f)
                );

        assertEquals(
                Outcome.NO_TARGET_DAMAGE,
                result.outcome()
        );

        assertTrue(result.damageTypes().isEmpty());

        assertEquals(Reason.ACCEPTED, result.reason());

        assertFalse(result.requiresManualReview());
    }

    // Test 04: Reject weak negative classification
    @Test
    void shouldRejectLowConfidenceNegative() {

        AiClassificationDecision result =
                service.validate(
                        predictions(20.0f, 30.0f, 40.393f)
                );

        assertManualReview(
                result,
                Reason.LOW_CONFIDENCE
        );
    }

    // Test 05: Apply the conservative negative threshold
    @Test
    void shouldReviewNegativeBelowEightyPercent() {

        AiClassificationDecision result =
                service.validate(
                        predictions(15.0f, 20.0f, 74.910f)
                );

        assertManualReview(
                result,
                Reason.LOW_CONFIDENCE
        );
    }

    // Test 06: Reject a small confidence margin
    @Test
    void shouldRejectAmbiguousPrediction() {

        AiClassificationDecision result =
                service.validate(
                        predictions(85.0f, 78.0f, 10.0f)
                );

        assertManualReview(
                result,
                Reason.AMBIGUOUS_PREDICTION
        );
    }

    // Test 07: Reject multiple accepted classifications
    @Test
    void shouldRejectMultipleAcceptedLabels() {

        AiClassificationDecision result =
                service.validate(
                        predictions(100.0f, 85.0f, 10.0f)
                );

        assertManualReview(
                result,
                Reason.AMBIGUOUS_PREDICTION
        );
    }

    // Test 08: Accept exact threshold and margin
    @Test
    void shouldAcceptExactThresholdAndMargin() {

        AiClassificationDecision result =
                service.validate(
                        predictions(80.0f, 65.0f, 10.0f)
                );

        assertEquals(
                Outcome.DAMAGE_DETECTED,
                result.outcome()
        );

        assertEquals(
                List.of(DamageType.Bumper_Damage),
                result.damageTypes()
        );
    }

    // Test 09: Reject windscreen below its threshold
    @Test
    void shouldRejectLowConfidenceWindscreen() {

        AiClassificationDecision result =
                service.validate(
                        predictions(10.0f, 84.9f, 20.0f)
                );

        assertManualReview(
                result,
                Reason.LOW_CONFIDENCE
        );
    }

    // Test 10: Reject empty or missing prediction lists
    @Test
    void shouldHandleMissingPredictions() {

        assertManualReview(
                service.validate(List.of()),
                Reason.NO_PREDICTIONS
        );

        assertManualReview(
                service.validate(null),
                Reason.NO_PREDICTIONS
        );
    }

    // Test 11: Reject incomplete label sets
    @Test
    void shouldRejectIncompleteLabelSet() {

        AiClassificationDecision result =
                service.validate(
                        List.of(
                                prediction(
                                        "Bumper_Damage",
                                        93.0f
                                )
                        )
                );

        assertManualReview(
                result,
                Reason.INCOMPLETE_LABEL_SET
        );
    }

    // Test 12: Reject duplicate AI labels
    @Test
    void shouldRejectDuplicateLabels() {

        AiClassificationDecision result =
                service.validate(
                        List.of(
                                prediction(
                                        "Bumper_Damage",
                                        93.0f
                                ),
                                prediction(
                                        "Bumper_Damage",
                                        90.0f
                                ),
                                prediction(
                                        "Windscreen_Damage",
                                        15.0f
                                ),
                                prediction(
                                        "No_Target_Damage",
                                        10.0f
                                )
                        )
                );

        assertManualReview(
                result,
                Reason.INVALID_PREDICTIONS
        );
    }

    // Test 13: Reject unsupported AI labels
    @Test
    void shouldRejectUnsupportedLabel() {

        AiClassificationDecision result =
                service.validate(
                        List.of(
                                prediction(
                                        "Headlight_Broken",
                                        99.0f
                                ),
                                prediction(
                                        "Windscreen_Damage",
                                        10.0f
                                ),
                                prediction(
                                        "No_Target_Damage",
                                        15.0f
                                )
                        )
                );

        assertManualReview(
                result,
                Reason.INVALID_PREDICTIONS
        );
    }

    // Test 14: Reject invalid confidence values
    // and invalid prediction objects
    @Test
    void shouldRejectInvalidPredictionData() {

        float[] invalidScores = {
                -1.0f,
                101.0f,
                Float.NaN,
                Float.POSITIVE_INFINITY
        };

        for (float invalidScore : invalidScores) {

            AiClassificationDecision result =
                    service.validate(
                            predictions(
                                    invalidScore,
                                    20.0f,
                                    10.0f
                            )
                    );

            assertManualReview(
                    result,
                    Reason.INVALID_PREDICTIONS
            );
        }

        assertManualReview(
                service.validate(
                        Arrays.asList(
                                null,
                                prediction(
                                        "Windscreen_Damage",
                                        90.0f
                                ),
                                prediction(
                                        "No_Target_Damage",
                                        10.0f
                                )
                        )
                ),
                Reason.INVALID_PREDICTIONS
        );

        assertManualReview(
                service.validate(
                        List.of(
                                prediction(null, 90.0f),
                                prediction(
                                        "Windscreen_Damage",
                                        20.0f
                                ),
                                prediction(
                                        "No_Target_Damage",
                                        10.0f
                                )
                        )
                ),
                Reason.INVALID_PREDICTIONS
        );
    }

    // Helper method: Create three AI predictions
    private List<AiLabelPrediction> predictions(
            float bumper,
            float windscreen,
            float noTarget) {

        return List.of(
                prediction(
                        "No_Target_Damage",
                        noTarget
                ),
                prediction(
                        "Bumper_Damage",
                        bumper
                ),
                prediction(
                        "Windscreen_Damage",
                        windscreen
                )
        );
    }

    // Helper method: Create one prediction
    private AiLabelPrediction prediction(
            String label,
            float confidence) {

        return new AiLabelPrediction(
                label,
                confidence
        );
    }

    // Helper method: Verify manual review decisions
    private void assertManualReview(
            AiClassificationDecision result,
            Reason expectedReason) {

        assertEquals(
                Outcome.REVIEW_REQUIRED,
                result.outcome()
        );

        assertEquals(
                expectedReason,
                result.reason()
        );

        assertTrue(result.requiresManualReview());

        assertTrue(result.damageTypes().isEmpty());
    }
}
