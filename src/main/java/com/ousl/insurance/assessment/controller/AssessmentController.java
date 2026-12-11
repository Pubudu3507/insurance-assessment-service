package com.ousl.insurance.assessment.controller;

import com.ousl.insurance.assessment.dto.AssessmentResponse;

import com.ousl.insurance.assessment.service.AssessmentService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/assessments")
public class AssessmentController {

    private final AssessmentService assessmentService;

    public AssessmentController(
            AssessmentService assessmentService) {

        this.assessmentService = assessmentService;
    }

    // GET - Retrieve all assessments
    @GetMapping
    public ResponseEntity<List<AssessmentResponse>>
            getAllAssessments() {

        return ResponseEntity.ok(
                assessmentService.getAllAssessments()
        );
    }

    // GET - Retrieve assessment by ID
    @GetMapping("/{id}")
    public ResponseEntity<AssessmentResponse>
            getAssessmentById(
                    @PathVariable("id") UUID id) {

        return ResponseEntity.ok(
                assessmentService.getAssessmentById(id)
        );
    }

    // GET - Retrieve assessments by claim ID
    @GetMapping("/claim/{claimId}")
    public ResponseEntity<List<AssessmentResponse>>
            getAssessmentsByClaimId(
                    @PathVariable("claimId") String claimId) {

        return ResponseEntity.ok(
                assessmentService
                        .getAssessmentsByClaimId(claimId)
        );
    }
}