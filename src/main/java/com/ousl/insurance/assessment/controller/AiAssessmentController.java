
package com.ousl.insurance.assessment.controller;

import jakarta.validation.Valid;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ousl.insurance.assessment.dto.AiAssessmentRequest;
import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.service.AiAssessmentPersistenceService;

@RestController
@RequestMapping("/api/assessments")
@Profile("aws-ai & !local")
public class AiAssessmentController {

    private final AiAssessmentPersistenceService
            persistenceService;

    public AiAssessmentController(
            AiAssessmentPersistenceService persistenceService) {

        this.persistenceService =
                persistenceService;
    }

    @PostMapping("/ai")
    public ResponseEntity<AssessmentResponse> createAiAssessment(

            @Valid
            @RequestBody
            AiAssessmentRequest request) {

        AssessmentResponse response =
                persistenceService.processAndSave(

                        request.jobId(),

                        request.claimId(),

                        request.imageId(),

                        request.bucket(),

                        request.objectKey()
                );

        return ResponseEntity.ok(response);
    }
}
