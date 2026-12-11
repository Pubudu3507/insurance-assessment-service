
package com.ousl.insurance.assessment.service;

import java.util.List;
import java.util.Objects;

import com.ousl.insurance.assessment.model.DamageType;

public record AiClassificationDecision(

        Outcome outcome,

        List<DamageType> damageTypes,

        Reason reason

) {

    public enum Outcome {

        DAMAGE_DETECTED,

        NO_TARGET_DAMAGE,

        REVIEW_REQUIRED
    }

    public enum Reason {

        ACCEPTED,

        NO_PREDICTIONS,

        INVALID_PREDICTIONS,

        INCOMPLETE_LABEL_SET,

        LOW_CONFIDENCE,

        AMBIGUOUS_PREDICTION
    }

    // Validate the internal decision object
    public AiClassificationDecision {

        Objects.requireNonNull(outcome);
        Objects.requireNonNull(reason);

        damageTypes = List.copyOf(damageTypes);

        if (outcome == Outcome.DAMAGE_DETECTED) {

            if (damageTypes.size() != 1
                    || reason != Reason.ACCEPTED) {

                throw new IllegalArgumentException(
                        "Invalid accepted damage decision."
                );
            }

        } else if (outcome == Outcome.NO_TARGET_DAMAGE) {

            if (!damageTypes.isEmpty()
                    || reason != Reason.ACCEPTED) {

                throw new IllegalArgumentException(
                        "Invalid no-target damage decision."
                );
            }

        } else {

            if (!damageTypes.isEmpty()
                    || reason == Reason.ACCEPTED) {

                throw new IllegalArgumentException(
                        "Invalid manual review decision."
                );
            }
        }
    }

    // Create an accepted damage decision
    public static AiClassificationDecision damageDetected(
            DamageType damageType) {

        return new AiClassificationDecision(
                Outcome.DAMAGE_DETECTED,
                List.of(damageType),
                Reason.ACCEPTED
        );
    }

    // Create an accepted no-target damage decision
    public static AiClassificationDecision noTargetDamage() {

        return new AiClassificationDecision(
                Outcome.NO_TARGET_DAMAGE,
                List.of(),
                Reason.ACCEPTED
        );
    }

    // Create a manual review decision
    public static AiClassificationDecision manualReview(
            Reason reason) {

        return new AiClassificationDecision(
                Outcome.REVIEW_REQUIRED,
                List.of(),
                reason
        );
    }

    // Check whether additional manual review is needed
    public boolean requiresManualReview() {

        return outcome == Outcome.REVIEW_REQUIRED;
    }
}
