package com.ousl.insurance.assessment;

import com.ousl.insurance.assessment.repository.AssessmentRepository;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment =
                SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties =
                "spring.datasource.url=jdbc:h2:mem:assessment_api_test"
)
@ActiveProfiles("local")
class AssessmentApiTest {

    @LocalServerPort
    private int port;

    @Autowired
    private AssessmentRepository assessmentRepository;

    private final HttpClient client =
            HttpClient.newHttpClient();

    private HttpResponse<String> post(String body)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://localhost:" + port
                                + "/api/assessments/simulate"
                ))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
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

    private String compact(String body) {

        return body.replaceAll("\\s+", "");
    }

    // Test 01 - Create and retrieve an assessment
    @Test
    void shouldCreateAndRetrieveAssessment()
            throws Exception {

        String body = """
                {
                  "jobId": "API-JOB-001",
                  "claimId": "API-CLM-001",
                  "imageId": "API-IMG-001",
                  "damageTypes": [
                    "Bumper_Damage",
                    "Windscreen_Damage"
                  ]
                }
                """;

        var response = post(body);

        assertEquals(
                200,
                response.statusCode()
        );

        assertTrue(
                compact(response.body())
                        .contains("\"total_estimated_lkr\":90000")
        );

        assertFalse(
                response.body().contains("\"confidence\"")
        );

        UUID id = assessmentRepository
                .findByJobId("API-JOB-001")
                .orElseThrow()
                .getAssessmentId();

        assertEquals(
                200,
                get("/api/assessments/" + id)
                        .statusCode()
        );

        assertTrue(
                get("/api/assessments/claim/API-CLM-001")
                        .body()
                        .contains(id.toString())
        );

        assertEquals(
                200,
                get("/api/assessments")
                        .statusCode()
        );
    }

    // Test 02 - Reject unsupported damage types
    @Test
    void shouldRejectUnsupportedDamageType()
            throws Exception {

        String body = """
                {
                  "jobId": "API-JOB-002",
                  "claimId": "API-CLM-002",
                  "imageId": "API-IMG-002",
                  "damageTypes": ["Headlight_Broken"]
                }
                """;

        assertEquals(
                400,
                post(body).statusCode()
        );

        assertFalse(
                assessmentRepository.existsByJobId(
                        "API-JOB-002"
                )
        );

        String unsupportedBody = body.replace(
                "Headlight_Broken",
                "Scratch"
        );

        assertEquals(
                400,
                post(unsupportedBody).statusCode()
        );

        assertFalse(
                assessmentRepository.existsByJobId(
                        "API-JOB-002"
                )
        );
    }

    // Test 03 - Reject missing claim information
    @Test
    void shouldRejectBlankClaimId()
            throws Exception {

        String body = """
                {
                  "jobId": "API-JOB-003",
                  "claimId": "",
                  "imageId": "API-IMG-003",
                  "damageTypes": ["Bumper_Damage"]
                }
                """;

        assertEquals(
                400,
                post(body).statusCode()
        );
    }

    // Test 04 - Handle missing assessment records
    @Test
    void shouldReturnNotFoundForMissingAssessment()
            throws Exception {

        var response = get(
                "/api/assessments/" + UUID.randomUUID()
        );

        assertEquals(
                404,
                response.statusCode()
        );
    }

    // Test 05 - Prevent duplicate assessment jobs
    @Test
    void shouldPreventDuplicateJob()
            throws Exception {

        String body = """
                {
                  "jobId": "API-JOB-004",
                  "claimId": "API-CLM-004",
                  "imageId": "API-IMG-004",
                  "damageTypes": ["Bumper_Damage"]
                }
                """;

        assertEquals(
                200,
                post(body).statusCode()
        );

        UUID firstId = assessmentRepository
                .findByJobId("API-JOB-004")
                .orElseThrow()
                .getAssessmentId();

        assertEquals(
                200,
                post(body).statusCode()
        );

        UUID secondId = assessmentRepository
                .findByJobId("API-JOB-004")
                .orElseThrow()
                .getAssessmentId();

        assertEquals(firstId, secondId);

        assertEquals(
                1,
                assessmentRepository
                        .findByClaimId("API-CLM-004")
                        .size()
        );

        String conflictingBody = body.replace(
                "API-CLM-004",
                "DIFFERENT-CLAIM"
        );

        assertEquals(
                409,
                post(conflictingBody).statusCode()
        );
    }

    // Test 06 - Accept an empty damage list
    @Test
    void shouldAcceptEmptyDamageList()
            throws Exception {

        String body = """
                {
                  "jobId": "API-JOB-005",
                  "claimId": "API-CLM-005",
                  "imageId": "API-IMG-005",
                  "damageTypes": []
                }
                """;

        var response = post(body);

        assertEquals(
                200,
                response.statusCode()
        );

        assertTrue(
                compact(response.body())
                        .contains("\"total_estimated_lkr\":0")
        );

        assertTrue(
                compact(response.body())
                        .contains("\"reviewRequired\":true")
        );
    }
}