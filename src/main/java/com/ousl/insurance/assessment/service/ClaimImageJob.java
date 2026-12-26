package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.dto.AiAssessmentRequest;

final class ClaimImageJob {
    private ClaimImageJob() {}

    static void validate(AiAssessmentRequest job, String bucket) {
        if (job == null || !validId(job.jobId()) || !validId(job.imageId()) ||
                !validId(job.claimId()) || !bucket.equals(job.bucket()) ||
                job.objectKey() == null || !job.objectKey().startsWith("claims/" + job.claimId() + "/") ||
                !job.objectKey().matches("claims/[A-Za-z0-9_-]{1,255}/[A-Za-z0-9_-]{1,255}\\.(?i:jpe?g|png)")) {
            throw new IllegalArgumentException("Invalid claim image job");
        }
    }

    private static boolean validId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{1,255}");
    }
}
