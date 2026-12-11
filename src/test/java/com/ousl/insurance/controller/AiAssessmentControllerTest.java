
package com.ousl.insurance.assessment.controller;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.dto.DetectedDamageResponse;
import com.ousl.insurance.assessment.exception.AiClassificationException;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.service.AiAssessmentPersistenceService;

import static org.hamcrest.Matchers.nullValue;

import static org.mockito.Mockito.*;

import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.post;

import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.*;

@WebMvcTest(AiAssessmentController.class)
@ActiveProfiles("aws-ai")
class AiAssessmentControllerTest {

    private static final String ENDPOINT =
            "/api/assessments/ai";

    private static final String JOB_ID =
            "JOB-API-001";

    private static final String CLAIM_ID =
            "CLM-API-001";

    private static final String IMAGE_ID =
            "IMG-API-001";

    private static final String BUCKET =
            "test-assessment-bucket";

    private static final String OBJECT_KEY =
            "member04-ai-dataset/Inference-Demo/car.jpg";

    private static final UUID ASSESSMENT_ID =
            UUID.fromString(
                    "550e8400-e29b-41d4-a716-446655440000"
            );

    private static final String VALID_REQUEST = """
            {
                "jobId": "JOB-API-001",
                "claimId": "CLM-API-001",
                "imageId": "IMG-API-001",
                "bucket": "test-assessment-bucket",
                "objectKey": "member04-ai-dataset/Inference-Demo/car.jpg"
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AiAssessmentPersistenceService
            persistenceService;

    // Test 01:
    // Successful bumper damage assessment.

    @Test
    void shouldReturnSuccessfulAssessment()
            throws Exception {

        AssessmentResponse response =
                new AssessmentResponse(

                        ASSESSMENT_ID,

                        CLAIM_ID,

                        "CAR",

                        List.of(
                                new DetectedDamageResponse(
                                        DamageType.Bumper_Damage,
                                        25000
                                )
                        ),

                        25000,

                        AssessmentStatus.COMPLETED,

                        true
                );

        mockResponse(response);

        submit(VALID_REQUEST)

                .andExpect(status().isOk())

                .andExpect(jsonPath("$.assessmentId")
                        .value(ASSESSMENT_ID.toString()))

                .andExpect(jsonPath("$.claimId")
                        .value(CLAIM_ID))

                .andExpect(jsonPath("$.vehicleType")
                        .value("CAR"))

                .andExpect(jsonPath(
                        "$.detected_damages[0].damage_type"
                ).value("Bumper_Damage"))

                .andExpect(jsonPath(
                        "$.detected_damages[0].rate_lkr"
                ).value(25000))

                .andExpect(jsonPath(
                        "$.total_estimated_lkr"
                ).value(25000))

                .andExpect(jsonPath(
                        "$.assessmentStatus"
                ).value("COMPLETED"))

                .andExpect(jsonPath(
                        "$.reviewRequired"
                ).value(true))

                .andExpect(jsonPath(
                        "$.confidence"
                ).doesNotExist());

        verify(persistenceService, times(1))
                .processAndSave(
                        JOB_ID,
                        CLAIM_ID,
                        IMAGE_ID,
                        BUCKET,
                        OBJECT_KEY
                );
    }

    // Test 02:
    // Uncertain assessment must return null cost.

    @Test
    void shouldReturnManualReviewAssessment()
            throws Exception {

        AssessmentResponse response =
                new AssessmentResponse(

                        ASSESSMENT_ID,

                        CLAIM_ID,

                        "CAR",

                        List.of(),

                        null,

                        AssessmentStatus.REVIEW_REQUIRED,

                        true
                );

        mockResponse(response);

        submit(VALID_REQUEST)

                .andExpect(status().isOk())

                .andExpect(jsonPath(
                        "$.assessmentStatus"
                ).value("REVIEW_REQUIRED"))

                .andExpect(jsonPath(
                        "$.total_estimated_lkr"
                ).value(nullValue()))

                .andExpect(jsonPath(
                        "$.detected_damages"
                ).isEmpty())

                .andExpect(jsonPath(
                        "$.reviewRequired"
                ).value(true));
    }

    // Test 03:
    // Accepted no-target damage returns zero cost.

    @Test
    void shouldReturnAcceptedNoTargetAssessment()
            throws Exception {

        AssessmentResponse response =
                new AssessmentResponse(

                        ASSESSMENT_ID,

                        CLAIM_ID,

                        "CAR",

                        List.of(),

                        0,

                        AssessmentStatus.COMPLETED,

                        true
                );

        mockResponse(response);

        submit(VALID_REQUEST)

                .andExpect(status().isOk())

                .andExpect(jsonPath(
                        "$.assessmentStatus"
                ).value("COMPLETED"))

                .andExpect(jsonPath(
                        "$.total_estimated_lkr"
                ).value(0))

                .andExpect(jsonPath(
                        "$.detected_damages"
                ).isEmpty());
    }

    // Test 04:
    // Reject a blank job ID.

    @Test
    void shouldRejectBlankJobId()
            throws Exception {

        String invalidRequest =
                VALID_REQUEST.replace(
                        "\"JOB-API-001\"",
                        "\"\""
                );

        submit(invalidRequest)

                .andExpect(status().isBadRequest());

        verifyNoInteractions(
                persistenceService
        );
    }

    // Test 05:
    // Reject malformed JSON.

    @Test
    void shouldRejectMalformedJson()
            throws Exception {

        submit("{ invalid json")

                .andExpect(status().isBadRequest());

        verifyNoInteractions(
                persistenceService
        );
    }

    // Test 06:
    // Reject conflicting duplicate jobs.

    @Test
    void shouldReturnConflictForDuplicateJob()
            throws Exception {

        when(persistenceService.processAndSave(
                JOB_ID,
                CLAIM_ID,
                IMAGE_ID,
                BUCKET,
                OBJECT_KEY
        )).thenThrow(
                new IllegalStateException(
                        "Conflicting assessment job."
                )
        );

        submit(VALID_REQUEST)

                .andExpect(status().isConflict());
    }

    // Test 07:
    // Handle AWS classification failure.

    @Test
    void shouldReturnServiceUnavailableForAwsFailure()
            throws Exception {

        when(persistenceService.processAndSave(
                JOB_ID,
                CLAIM_ID,
                IMAGE_ID,
                BUCKET,
                OBJECT_KEY
        )).thenThrow(
                new AiClassificationException(
                        "Simulated AWS failure."
                )
        );

        submit(VALID_REQUEST)

                .andExpect(
                        status().isServiceUnavailable()
                )

                .andExpect(jsonPath(
                        "$.status"
                ).value(503))

                .andExpect(jsonPath(
                        "$.error"
                ).value("Service Unavailable"))

                .andExpect(jsonPath(
                        "$.message"
                ).value(
                        "AI assessment could not be performed. "
                        + "Check the image and AWS service availability."
                ))

                .andExpect(jsonPath(
                        "$.trace"
                ).doesNotExist());
    }

    // Test 08:
    // Reject a prohibited S3 image location.

    @Test
    void shouldRejectProhibitedImageLocation()
            throws Exception {

        when(persistenceService.processAndSave(
                JOB_ID,
                CLAIM_ID,
                IMAGE_ID,
                BUCKET,
                OBJECT_KEY
        )).thenThrow(
                new IllegalArgumentException(
                        "The supplied S3 bucket is not allowed."
                )
        );

        submit(VALID_REQUEST)

                .andExpect(status().isBadRequest());
    }

    // Helper method:
    // Configure a successful service response.

    private void mockResponse(
            AssessmentResponse response) {

        when(persistenceService.processAndSave(
                JOB_ID,
                CLAIM_ID,
                IMAGE_ID,
                BUCKET,
                OBJECT_KEY
        )).thenReturn(response);
    }

    // Helper method:
    // Submit a simulated HTTP POST request.

    private ResultActions submit(String json)
            throws Exception {

        return mockMvc.perform(

                post(ENDPOINT)

                        .contentType(
                                MediaType.APPLICATION_JSON
                        )

                        .content(json)
        );
    }
}
