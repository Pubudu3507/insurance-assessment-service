
package com.ousl.insurance.assessment.service;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import com.ousl.insurance.assessment.model.DamageType;

@Service
@Profile("aws-ai")
public class AiConfidenceValidationService {

    // Supported AI labels
    private static final String BUMPER =
            "Bumper_Damage";

    private static final String WINDSCREEN =
            "Windscreen_Damage";

    private static final String NO_TARGET =
            "No_Target_Damage";

    // Proposed confidence acceptance thresholds
    private static final Map<String, Float> THRESHOLDS =
            Map.of(
                    BUMPER, 80.0f,
                    WINDSCREEN, 85.0f,
                    NO_TARGET, 80.0f
            );

    // Minimum difference between the two highest scores
    private static final float MIN_CONFIDENCE_MARGIN =
            15.0f;

    public AiClassificationDecision validate(
            List<AiLabelPrediction> predictions) {

        // Rule 01: Reject missing predictions
        if (predictions == null || predictions.isEmpty()) {

            return AiClassificationDecision.manualReview(
                    AiClassificationDecision.Reason
                            .NO_PREDICTIONS
            );
        }

        // Rule 02: Validate labels and confidence scores
        Set<String> receivedLabels = new HashSet<>();

        for (AiLabelPrediction prediction : predictions) {

            if (prediction == null
                    || prediction.labelName() == null
                    || !THRESHOLDS.containsKey(
                            prediction.labelName()
                    )
                    || !Float.isFinite(
                            prediction.confidence()
                    )
                    || prediction.confidence() < 0.0f
                    || prediction.confidence() > 100.0f) {

                return AiClassificationDecision.manualReview(
                        AiClassificationDecision.Reason
                                .INVALID_PREDICTIONS
                );
            }

            // Reject duplicate AI labels
            if (!receivedLabels.add(
                    prediction.labelName())) {

                return AiClassificationDecision.manualReview(
                        AiClassificationDecision.Reason
                                .INVALID_PREDICTIONS
                );
            }
        }

        // Rule 03: Require all three expected AI labels
        if (!receivedLabels.equals(
                THRESHOLDS.keySet())) {

            return AiClassificationDecision.manualReview(
                    AiClassificationDecision.Reason
                            .INCOMPLETE_LABEL_SET
            );
        }

        // Sort predictions from highest to lowest confidence
        List<AiLabelPrediction> sortedPredictions =
                predictions.stream()
                        .sorted(
                                Comparator.comparingDouble(
                                        AiLabelPrediction::confidence
                                ).reversed()
                        )
                        .toList();

        AiLabelPrediction highest =
                sortedPredictions.get(0);

        AiLabelPrediction secondHighest =
                sortedPredictions.get(1);

        // Rule 04: Verify minimum confidence threshold
        float requiredConfidence =
                THRESHOLDS.get(highest.labelName());

        if (highest.confidence() < requiredConfidence) {

            return AiClassificationDecision.manualReview(
                    AiClassificationDecision.Reason
                            .LOW_CONFIDENCE
            );
        }

        // Rule 05: Verify confidence difference
        float confidenceMargin =
                highest.confidence()
                        - secondHighest.confidence();

        if (confidenceMargin < MIN_CONFIDENCE_MARGIN) {

            return AiClassificationDecision.manualReview(
                    AiClassificationDecision.Reason
                            .AMBIGUOUS_PREDICTION
            );
        }

        // Rule 06: Reject multiple accepted classifications
        long acceptedLabelCount =
                sortedPredictions.stream()
                        .filter(prediction ->
                                prediction.confidence()
                                        >= THRESHOLDS.get(
                                                prediction.labelName()
                                        )
                        )
                        .count();

        if (acceptedLabelCount != 1) {

            return AiClassificationDecision.manualReview(
                    AiClassificationDecision.Reason
                            .AMBIGUOUS_PREDICTION
            );
        }

        // Rule 07: Return the accepted classification
        return switch (highest.labelName()) {

            case BUMPER ->
                    AiClassificationDecision.damageDetected(
                            DamageType.Bumper_Damage
                    );

            case WINDSCREEN ->
                    AiClassificationDecision.damageDetected(
                            DamageType.Windscreen_Damage
                    );

            case NO_TARGET ->
                    AiClassificationDecision.noTargetDamage();

            default ->
                    AiClassificationDecision.manualReview(
                            AiClassificationDecision.Reason
                                    .INVALID_PREDICTIONS
                    );
        };
    }
}
