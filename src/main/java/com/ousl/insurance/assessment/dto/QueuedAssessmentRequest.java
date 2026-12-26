package com.ousl.insurance.assessment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record QueuedAssessmentRequest(

        @NotBlank(message = "Job ID is required.")
        @Size(max = 255)
        String jobId,

        @NotBlank(message = "Claim ID is required.")
        @Size(max = 255)
        String claimId,

        @NotBlank(message = "Image ID is required.")
        @Size(max = 255)
        String imageId,

        @NotBlank(message = "S3 bucket is required.")
        @Size(max = 255)
        String bucket,

        @NotBlank(message = "S3 object key is required.")
        @Size(max = 1024)
        String objectKey

) {
}
