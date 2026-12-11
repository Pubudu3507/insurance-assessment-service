
package com.ousl.insurance.assessment.controller;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.model.ManualReviewReason;
import com.ousl.insurance.assessment.repository.AssessmentRepository;

import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.rekognition.RekognitionClient;
import software.amazon.awssdk.services.rekognition.model.CustomLabel;
import software.amazon.awssdk.services.rekognition.model.DetectCustomLabelsRequest;
import software.amazon.awssdk.services.rekognition.model.DetectCustomLabelsResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {

        "spring.datasource.url=jdbc:h2:mem:ai_integration_test",

        "spring.jpa.hibernate.ddl-auto=create-drop",

        "spring.cloud.discovery.enabled=false",

        "eureka.client.enabled=false",

        "app.aws.s3.bucket=test-assessment-bucket",

        "app.aws.s3.image-prefix=member04-ai-dataset/Inference-Demo/",

        "app.aws.rekognition.project-version-arn="
                + "arn:aws:rekognition:ap-southeast-2:"
                + "123456789012:project/test-model/"
                + "version/test-version/1234567890"

})
@AutoConfigureMockMvc
@ActiveProfiles("aws-ai")
class AiAssessmentIntegrationTest {

    private static final String ENDPOINT =
            "/api/assessments/ai";

    private static final String BUCKET =
            "test-assessment-bucket";

    private static final String OBJECT_KEY =
            "member04-ai-dataset/Inference-Demo/car.jpg";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AssessmentRepository assessmentRepository;

    // Replace the real AWS SDK client with Mockito.
    // No actual AWS requests will be sent.

    @MockitoBean(enforceOverride = true)
    private RekognitionClient rekognitionClient;

    // Test 01:
    // Complete AI assessment, database persistence,
    // GET endpoint and duplicate job prevention.

    @Test
    void shouldProcessSaveRetrieveAndPreventDuplicate()
            throws Exception {

        String jobId = "JOB-INTEGRATION-001";

        mockPredictions(
                93.0f,
                10.0f,
                25.0f
        );

        String body = requestBody(
                jobId,
                "CLM-INTEGRATION-001",
                "IMG-INTEGRATION-001"
        );

        // Send the first POST request.

        submit(body)

                .andExpect(status().isOk())

                .andExpect(jsonPath(
                        "$.assessmentStatus"
                ).value("COMPLETED"))

                .andExpect(jsonPath(
                        "$.total_estimated_lkr"
                ).value(25000))

                .andExpect(jsonPath(
                        "$.detected_damages[0].damage_type"
                ).value("Bumper_Damage"))

                .andExpect(jsonPath(
                        "$.detected_damages[0].rate_lkr"
                ).value(25000));

        // Verify that the result was saved.

        Assessment saved = assessmentRepository
                .findByJobId(jobId)
                .orElseThrow();

        assertNotNull(saved.getAssessmentId());

        assertEquals(
                AssessmentStatus.COMPLETED,
                saved.getStatus()
        );

        assertEquals(
                Integer.valueOf(25000),
                saved.getTotalEstimatedLkr()
        );

        assertEquals(
                BUCKET,
                saved.getAiSourceBucket()
        );

        assertEquals(
                OBJECT_KEY,
                saved.getAiSourceObjectKey()
        );

        // Verify the existing GET endpoint.

        mockMvc.perform(
                get(
                        "/api/assessments/{id}",
                        saved.getAssessmentId()
                )
        )

                .andExpect(status().isOk())

                .andExpect(jsonPath(
                        "$.assessmentId"
                ).value(
                        saved.getAssessmentId().toString()
                ))

                .andExpect(jsonPath(
                        "$.total_estimated_lkr"
                ).value(25000));

        // Repeat the identical POST request.

        submit(body)

                .andExpect(status().isOk())

                .andExpect(jsonPath(
                        "$.assessmentId"
                ).value(
                        saved.getAssessmentId().toString()
                ));

        // AWS client must be called only once.

        verify(rekognitionClient, times(1))
                .detectCustomLabels(
                        any(DetectCustomLabelsRequest.class)
                );
    }

    // Test 02:
    // Uncertain prediction must be saved
    // without calculating a repair estimate.

    @Test
    void shouldSaveUncertainAssessment()
            throws Exception {

        String jobId = "JOB-INTEGRATION-002";

        mockPredictions(
                20.0f,
                30.0f,
                40.393f
        );

        submit(
                requestBody(
                        jobId,
                        "CLM-INTEGRATION-002",
                        "IMG-INTEGRATION-002"
                )
        )

                .andExpect(status().isOk())

                .andExpect(jsonPath(
                        "$.assessmentStatus"
                ).value("REVIEW_REQUIRED"))

                .andExpect(jsonPath(
                        "$.total_estimated_lkr"
                ).value(nullValue()))

                .andExpect(jsonPath(
                        "$.detected_damages"
                ).isEmpty());

        Assessment saved = assessmentRepository
                .findByJobId(jobId)
                .orElseThrow();

        assertEquals(
                AssessmentStatus.REVIEW_REQUIRED,
                saved.getStatus()
        );

        assertEquals(
                ManualReviewReason.LOW_CONFIDENCE,
                saved.getManualReviewReason()
        );

        assertNull(
                saved.getTotalEstimatedLkr()
        );
    }

    // Test 03:
    // AWS failure must return HTTP 503
    // and must not create an assessment record.

    @Test
    void shouldHandleAwsFailureWithoutSaving()
            throws Exception {

        String jobId = "JOB-INTEGRATION-003";

        when(rekognitionClient.detectCustomLabels(
                any(DetectCustomLabelsRequest.class)
        )).thenThrow(
                SdkClientException.builder()
                        .message("Simulated AWS failure")
                        .build()
        );

        submit(
                requestBody(
                        jobId,
                        "CLM-INTEGRATION-003",
                        "IMG-INTEGRATION-003"
                )
        )

                .andExpect(
                        status().isServiceUnavailable()
                )

                .andExpect(jsonPath(
                        "$.status"
                ).value(503));

        assertTrue(
                assessmentRepository
                        .findByJobId(jobId)
                        .isEmpty()
        );
    }

    // Test 04:
    // Reject a duplicate job containing
    // different claim or image information.

    @Test
    void shouldRejectConflictingDuplicateJob()
            throws Exception {

        String jobId = "JOB-INTEGRATION-004";

        mockPredictions(
                15.0f,
                96.0f,
                20.0f
        );

        submit(
                requestBody(
                        jobId,
                        "CLM-INTEGRATION-004",
                        "IMG-INTEGRATION-004"
                )
        )

                .andExpect(status().isOk())

                .andExpect(jsonPath(
                        "$.total_estimated_lkr"
                ).value(65000));

        // Reuse the same job with a different image ID.

        submit(
                requestBody(
                        jobId,
                        "CLM-INTEGRATION-004",
                        "OTHER-IMAGE"
                )
        )

                .andExpect(status().isConflict());

        Assessment saved = assessmentRepository
                .findByJobId(jobId)
                .orElseThrow();

        assertEquals(
                "IMG-INTEGRATION-004",
                saved.getImageId()
        );

        assertEquals(
                Integer.valueOf(65000),
                saved.getTotalEstimatedLkr()
        );

        verify(rekognitionClient, times(1))
                .detectCustomLabels(
                        any(DetectCustomLabelsRequest.class)
                );
    }

    // Helper: Create mock AWS predictions.

    private void mockPredictions(
            float bumper,
            float windscreen,
            float noTarget) {

        DetectCustomLabelsResponse response =
                DetectCustomLabelsResponse.builder()
                        .customLabels(

                                label(
                                        "Bumper_Damage",
                                        bumper
                                ),

                                label(
                                        "Windscreen_Damage",
                                        windscreen
                                ),

                                label(
                                        "No_Target_Damage",
                                        noTarget
                                )

                        )
                        .build();

        when(rekognitionClient.detectCustomLabels(
                any(DetectCustomLabelsRequest.class)
        )).thenReturn(response);
    }

    // Helper: Create an individual AWS label.

    private CustomLabel label(
            String name,
            float confidence) {

        return CustomLabel.builder()
                .name(name)
                .confidence(confidence)
                .build();
    }

    // Helper: Create a JSON request body.

    private String requestBody(
            String jobId,
            String claimId,
            String imageId) {

        return """
                {
                    "jobId": "%s",
                    "claimId": "%s",
                    "imageId": "%s",
                    "bucket": "%s",
                    "objectKey": "%s"
                }
                """.formatted(
                        jobId,
                        claimId,
                        imageId,
                        BUCKET,
                        OBJECT_KEY
                );
    }

    // Helper: Submit the HTTP POST request.

    private ResultActions submit(String body)
            throws Exception {

        return mockMvc.perform(

                post(ENDPOINT)

                        .contentType(
                                MediaType.APPLICATION_JSON
                        )

                        .content(body)
        );
    }
}
