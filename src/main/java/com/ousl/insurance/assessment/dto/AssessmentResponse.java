
package com.ousl.insurance.assessment.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import com.ousl.insurance.assessment.model.AssessmentStatus;

import java.util.List;
import java.util.UUID;

public record AssessmentResponse(

        UUID assessmentId,

        String claimId,

        String vehicleType,

        @JsonProperty("detected_damages")
        List<DetectedDamageResponse> detectedDamages,

        @JsonProperty("total_estimated_lkr")
        @JsonInclude(JsonInclude.Include.ALWAYS)
        Integer totalEstimatedLkr,

        AssessmentStatus assessmentStatus,

        boolean reviewRequired

) {
}
