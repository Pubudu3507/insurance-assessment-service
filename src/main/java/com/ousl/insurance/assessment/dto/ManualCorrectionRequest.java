package com.ousl.insurance.assessment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Positive;

public record ManualCorrectionRequest(
        @JsonProperty("damage_type") @NotBlank @Size(max = 64) String damageType,
        @JsonProperty("expected_version") @Positive Integer expectedVersion
) {}
