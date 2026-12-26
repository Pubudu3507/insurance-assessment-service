package com.ousl.insurance.assessment.controller;

import com.ousl.insurance.assessment.dto.QueuedAssessmentRequest;
import com.ousl.insurance.assessment.service.AssessmentJobPublisher;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import software.amazon.awssdk.core.exception.SdkException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@Profile("jobs & aws-ai & !local")
public class AssessmentJobController {
    private final byte[] token;
    private final AssessmentJobPublisher publisher;
    private final JsonMapper mapper;

    public AssessmentJobController(AssessmentJobPublisher publisher, JsonMapper mapper,
            @Value("${app.integration.job-token}") String secret) {
        if (secret.isBlank() || secret.length() < 32) throw new IllegalArgumentException("Set ASSESSMENT_JOB_TOKEN");
        token = secret.getBytes(StandardCharsets.UTF_8);
        this.publisher = publisher;
        this.mapper = mapper;
    }

    @PostMapping(path="/api/assessments/jobs", consumes="application/json")
    public ResponseEntity<?> submit(@RequestHeader(name="X-Job-Token", defaultValue="") String provided,
            @RequestBody tools.jackson.databind.JsonNode body) {
        if (!MessageDigest.isEqual(token, provided.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(401).build();
        }
        if (!body.isObject() || body.size() != 5) return ResponseEntity.badRequest().build();
        for (String field : new String[]{"jobId","claimId","imageId","bucket","objectKey"}) {
            if (!body.path(field).isString()) return ResponseEntity.badRequest().build();
        }
        var job = mapper.treeToValue(body, QueuedAssessmentRequest.class);
        try {
            return ResponseEntity.accepted().body(publisher.publish(job));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().build();
        } catch (SdkException | IllegalStateException unavailable) {
            // Delivery may be unconfirmed; retry with the same job ID.
        }
        return ResponseEntity.status(503).body(Map.of("error","Queue submission unconfirmed"));
    }
}
