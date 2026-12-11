package com.ousl.insurance.assessment;

import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.model.DetectedDamage;

import com.ousl.insurance.assessment.repository.AssessmentRepository;
import com.ousl.insurance.assessment.repository.DetectedDamageRepository;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment =
                SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties =
                "spring.datasource.url=jdbc:h2:mem:simulation_test_db"
)
@ActiveProfiles("local")
class SimulatedAssessmentTest {

    @LocalServerPort
    private int port;

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private DetectedDamageRepository detectedDamageRepository;

    private final HttpClient client =
            HttpClient.newHttpClient();

    private HttpResponse<String> post(String body)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://localhost:" + port
                                + "/api/assessments/simulate"
                ))
                .header(
                        "Content-Type",
                        "application/json"
                )
                .POST(
                        HttpRequest.BodyPublishers
                                .ofString(body)
                )
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private HttpResponse<String> get(String path)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://localhost:" + port + path
                ))
                .GET()
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private String requestBody(
            String id,
            String... damageTypes) {

        String labels = Arrays.stream(damageTypes)
                .map(label -> "\"" + label + "\"")
                .collect(Collectors.joining(","));

        return """
                {
                  "jobId": "JOB-%s",
                  "claimId": "CLM-%s",
                  "imageId": "IMG-%s",
                  "damageTypes": [%s]
                }
                """.formatted(id, id, id, labels);
    }

    private String compact(String body) {

        return body.replaceAll("\\s+", "");
    }

    private void verifyCombination(
            String id,
            int expectedTotal,
            Map<DamageType, Integer> expectedRates,
            String... damageTypes) throws Exception {

        var response = post(
                requestBody(id, damageTypes)
        );

        assertEquals(
                200,
                response.statusCode()
        );

        assertTrue(
                compact(response.body())
                        .contains(
                                "\"total_estimated_lkr\":"
                                        + expectedTotal
                        )
        );

        assertFalse(
                response.body().contains("\"confidence\"")
        );

        var saved = assessmentRepository
                .findByJobId("JOB-" + id)
                .orElseThrow();

        assertEquals(
                expectedTotal,
                saved.getTotalEstimatedLkr()
        );

        assertTrue(saved.isReviewRequired());

        Map<DamageType, Integer> actualRates =
                detectedDamageRepository
                        .findByAssessment_AssessmentId(
                                saved.getAssessmentId()
                        )
                        .stream()
                        .collect(Collectors.toMap(
                                DetectedDamage::getDamageType,
                                DetectedDamage::getRateLkr
                        ));

        assertEquals(
                expectedRates,
                actualRates
        );
    }

    // Test 01 - All four damage combinations
    @Test
    void shouldCalculateAllDamageCombinations()
            throws Exception {

        // No supported damage
        verifyCombination(
                "COMBO-01",
                0,
                Map.of()
        );

        // Bumper damage only
        verifyCombination(
                "COMBO-02",
                25000,
                Map.of(
                        DamageType.Bumper_Damage, 25000
                ),
                "Bumper_Damage"
        );

        // Windscreen damage only
        verifyCombination(
                "COMBO-03",
                65000,
                Map.of(
                        DamageType.Windscreen_Damage, 65000
                ),
                "Windscreen_Damage"
        );

        // Both damage types
        verifyCombination(
                "COMBO-04",
                90000,
                Map.of(
                        DamageType.Bumper_Damage, 25000,
                        DamageType.Windscreen_Damage, 65000
                ),
                "Bumper_Damage",
                "Windscreen_Damage"
        );
    }

    // Test 02 - Prevent duplicate damage charges
    @Test
    void shouldIgnoreDuplicateDamageLabels()
            throws Exception {

        verifyCombination(
                "DUPLICATE-LABELS",
                90000,
                Map.of(
                        DamageType.Bumper_Damage, 25000,
                        DamageType.Windscreen_Damage, 65000
                ),
                "Bumper_Damage",
                "Bumper_Damage",
                "Windscreen_Damage",
                "Windscreen_Damage"
        );
    }

    // Test 03 - Return existing assessment for same job
    @Test
    void shouldReturnSameAssessmentForRepeatedJob()
            throws Exception {

        String body = requestBody(
                "REPEATED-JOB",
                "Bumper_Damage",
                "Windscreen_Damage"
        );

        assertEquals(
                200,
                post(body).statusCode()
        );

        UUID firstId = assessmentRepository
                .findByJobId("JOB-REPEATED-JOB")
                .orElseThrow()
                .getAssessmentId();

        String reorderedBody = requestBody(
                "REPEATED-JOB",
                "Windscreen_Damage",
                "Bumper_Damage"
        );

        assertEquals(
                200,
                post(reorderedBody).statusCode()
        );

        UUID secondId = assessmentRepository
                .findByJobId("JOB-REPEATED-JOB")
                .orElseThrow()
                .getAssessmentId();

        assertEquals(firstId, secondId);

        assertEquals(
                1,
                assessmentRepository
                        .findByClaimId("CLM-REPEATED-JOB")
                        .size()
        );
    }

    // Test 04 - Reject conflicting job information
    @Test
    void shouldRejectConflictingJobData()
            throws Exception {

        assertEquals(
                200,
                post(requestBody(
                        "CONFLICT-JOB",
                        "Bumper_Damage"
                )).statusCode()
        );

        assertEquals(
                409,
                post(requestBody(
                        "CONFLICT-JOB",
                        "Windscreen_Damage"
                )).statusCode()
        );

        var saved = assessmentRepository
                .findByJobId("JOB-CONFLICT-JOB")
                .orElseThrow();

        assertEquals(
                25000,
                saved.getTotalEstimatedLkr()
        );
    }

    // Test 05 - Reject invalid requests
    @Test
    void shouldRejectInvalidAssessmentRequests()
            throws Exception {

        // Reject unsupported damage
        assertEquals(
                400,
                post(requestBody(
                        "INVALID-DAMAGE",
                        "Dent"
                )).statusCode()
        );

        assertFalse(
                assessmentRepository.existsByJobId(
                        "JOB-INVALID-DAMAGE"
                )
        );

        // Reject the removed damage category
        assertEquals(
                400,
                post(requestBody(
                        "REMOVED-DAMAGE",
                        "Headlight_Broken"
                )).statusCode()
        );

        assertFalse(
                assessmentRepository.existsByJobId(
                        "JOB-REMOVED-DAMAGE"
                )
        );

        // Reject a mixture containing the removed category
        assertEquals(
                400,
                post(requestBody(
                        "MIXED-INVALID-DAMAGE",
                        "Bumper_Damage",
                        "Headlight_Broken"
                )).statusCode()
        );

        assertFalse(
                assessmentRepository.existsByJobId(
                        "JOB-MIXED-INVALID-DAMAGE"
                )
        );

        String missingDamageList = """
                {
                  "jobId": "JOB-MISSING-LIST",
                  "claimId": "CLM-MISSING-LIST",
                  "imageId": "IMG-MISSING-LIST"
                }
                """;

        assertEquals(
                400,
                post(missingDamageList).statusCode()
        );

        assertFalse(
                assessmentRepository.existsByJobId(
                        "JOB-MISSING-LIST"
                )
        );

        String nullDamage = """
                {
                  "jobId": "JOB-NULL-DAMAGE",
                  "claimId": "CLM-NULL-DAMAGE",
                  "imageId": "IMG-NULL-DAMAGE",
                  "damageTypes": ["Bumper_Damage", null]
                }
                """;

        assertEquals(
                400,
                post(nullDamage).statusCode()
        );

        assertFalse(
                assessmentRepository.existsByJobId(
                        "JOB-NULL-DAMAGE"
                )
        );

        assertEquals(
                400,
                post("{").statusCode()
        );
    }

    // Test 06 - Handle invalid assessment UUID
    @Test
    void shouldRejectInvalidAssessmentId()
            throws Exception {

        var response = get(
                "/api/assessments/invalid-id"
        );

        assertEquals(
                400,
                response.statusCode()
        );

        assertTrue(
                response.body().contains(
                        "Invalid request parameter format"
                )
        );
    }
}