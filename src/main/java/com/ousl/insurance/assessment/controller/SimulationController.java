package com.ousl.insurance.assessment.controller;

import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.dto.SimulateAssessmentRequest;

import com.ousl.insurance.assessment.service.AssessmentService;

import jakarta.validation.Valid;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Profile("local & !cloud")
@RestController
@RequestMapping("/api/assessments")
public class SimulationController {

    private final AssessmentService assessmentService;

    public SimulationController(
            AssessmentService assessmentService) {

        this.assessmentService = assessmentService;
    }

    // POST - Create a simulated AI damage assessment
    @PostMapping("/simulate")
    public ResponseEntity<AssessmentResponse>
            simulateAssessment(

                    @Valid
                    @RequestBody
                    SimulateAssessmentRequest request) {

        AssessmentResponse response =
                assessmentService
                        .createSimulatedAssessment(request);

        return ResponseEntity.ok(response);
    }
}