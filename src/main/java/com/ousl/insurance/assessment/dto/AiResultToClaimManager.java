package com.ousl.insurance.assessment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import java.util.UUID;

// Exact Member 02 event contract; no repair prices are sent here.
public record AiResultToClaimManager(
        @JsonProperty("image_id") String imageId,
        @JsonProperty("assessment_id") UUID assessmentId,
        @JsonProperty("assessment_status") AssessmentStatus assessmentStatus,
        @JsonProperty("version") int version,
        @JsonProperty("review_required") boolean reviewRequired
) {}
