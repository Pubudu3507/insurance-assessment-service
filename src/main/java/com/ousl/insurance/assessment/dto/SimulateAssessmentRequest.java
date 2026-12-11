package com.ousl.insurance.assessment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SimulateAssessmentRequest(

        @NotBlank
        @Size(max = 255)
        String jobId,

        @NotBlank
        @Size(max = 255)
        String claimId,

        @NotBlank
        @Size(max = 255)
        String imageId,

        @NotNull
        @Size(max = 30)
        List<@NotBlank String> damageTypes

) {
}