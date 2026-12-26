package com.ousl.insurance.assessment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManualAssessmentRequest(
        @NotBlank @Size(max = 255) String jobId,
        @NotBlank @Size(max = 255) String claimId,
        @NotBlank @Size(max = 255) String imageId,
        @JsonProperty("damage_type") @NotBlank @Size(max = 64) String damageType
) {}
