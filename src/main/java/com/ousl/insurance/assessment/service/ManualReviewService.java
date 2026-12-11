
package com.ousl.insurance.assessment.service;

import java.util.Objects;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.ManualReviewReason;

@Service
@Profile("aws-ai")
public class ManualReviewService {

    public boolean applyIfRequired(
            Assessment assessment,
            AiClassificationDecision decision) {

        Objects.requireNonNull(
                assessment,
                "Assessment is required."
        );

        Objects.requireNonNull(
                decision,
                "AI classification decision is required."
        );

        // Accepted predictions can continue
        // to damage rate calculation.
        if (!decision.requiresManualReview()) {

            return false;
        }

        // Convert the AI decision reason
        // into a database review reason.
        ManualReviewReason reviewReason =
                switch (decision.reason()) {

            case NO_PREDICTIONS ->
                    ManualReviewReason.NO_PREDICTIONS;

            case INVALID_PREDICTIONS ->
                    ManualReviewReason.INVALID_PREDICTIONS;

            case INCOMPLETE_LABEL_SET ->
                    ManualReviewReason.INCOMPLETE_LABEL_SET;

            case LOW_CONFIDENCE ->
                    ManualReviewReason.LOW_CONFIDENCE;

            case AMBIGUOUS_PREDICTION ->
                    ManualReviewReason.AMBIGUOUS_PREDICTION;

            case ACCEPTED ->
                    throw new IllegalStateException(
                            "Accepted decisions cannot require manual review."
                    );
        };

        // Update the assessment without calculating a cost.
        assessment.markReviewRequired(reviewReason);

        return true;
    }
}
