package com.ousl.insurance.assessment.controller;

import com.ousl.insurance.assessment.dto.*;
import com.ousl.insurance.assessment.service.ManualAssessmentService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@RestController
@RequestMapping("/api/assessments")
@Profile("local | manual-api")
public class ManualAssessmentController {
    private final ManualAssessmentService service;
    private final Environment environment;
    private final String token;

    public ManualAssessmentController(ManualAssessmentService service, Environment environment,
            @Value("${app.manual.review-token:}") String token) {
        this.service = service;
        this.environment = environment;
        this.token = token;
    }

    @PostMapping
    public ResponseEntity<AssessmentResponse> addResult(
            @RequestHeader(value = "X-Review-Token", required = false) String supplied,
            @Valid @RequestBody ManualAssessmentRequest request) {
        authorize(supplied);
        return ResponseEntity.ok(service.add(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<AssessmentResponse> editResult(
            @PathVariable("id") UUID id,
            @RequestHeader(value = "X-Review-Token", required = false) String supplied,
            @Valid @RequestBody ManualCorrectionRequest request) {
        authorize(supplied);
        return ResponseEntity.ok(service.edit(id, request));
    }

    private void authorize(String supplied) {
        // Local-only demo, never combine local with deployed profiles.
        if (environment.acceptsProfiles(Profiles.of("local & !aws-ai & !cloud & !manual-api & !rds & !eureka & !sqs & !results"))) return;
        if (token.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Manual review is not configured.");
        if (supplied == null || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Manual review not authorized.");
        }
    }
}
