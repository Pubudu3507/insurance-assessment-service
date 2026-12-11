package com.ousl.insurance.assessment.service;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.ousl.insurance.assessment.config.AwsProperties;
import com.ousl.insurance.assessment.exception.AiClassificationException;

import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.rekognition.RekognitionClient;
import software.amazon.awssdk.services.rekognition.model.CustomLabel;
import software.amazon.awssdk.services.rekognition.model.DetectCustomLabelsRequest;
import software.amazon.awssdk.services.rekognition.model.DetectCustomLabelsResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RekognitionClassificationServiceTest {

    private static final String BUCKET =
            "test-assessment-bucket";

    private static final String PREFIX =
            "member04-ai-dataset/Inference-Demo/";

    private static final String OBJECT_KEY =
            PREFIX + "bumper-demo.jpg";

    private static final String MODEL_ARN =
            "arn:aws:rekognition:ap-southeast-2:"
            + "123456789012:project/test-model/"
            + "version/test-version/1234567890";

    private RekognitionClient rekognitionClient;

    private RekognitionClassificationService service;

    @BeforeEach
    void setUp() {

        rekognitionClient =
                mock(RekognitionClient.class);

        AwsProperties properties = new AwsProperties(
                "ap-southeast-2",
                "ousl-assessment",
                new AwsProperties.Rekognition(
                        MODEL_ARN
                ),
                new AwsProperties.S3(
                        BUCKET,
                        PREFIX
                )
        );

        service = new RekognitionClassificationService(
                rekognitionClient,
                properties
        );
    }

    // Test 01: Verify request and sorted predictions
    @Test
    void shouldReturnSortedPredictions() {

        DetectCustomLabelsResponse response =
                DetectCustomLabelsResponse.builder()
                        .customLabels(
                                label("No_Target_Damage", 40.0f),
                                label("Bumper_Damage", 93.0f),
                                label("Windscreen_Damage", 15.0f)
                        )
                        .build();

        when(rekognitionClient.detectCustomLabels(
                any(DetectCustomLabelsRequest.class)
        )).thenReturn(response);

        List<AiLabelPrediction> result =
                service.classify(BUCKET, OBJECT_KEY);

        assertEquals(3, result.size());

        assertEquals(
                "Bumper_Damage",
                result.get(0).labelName()
        );

        assertEquals(
                93.0f,
                result.get(0).confidence(),
                0.001f
        );

        assertEquals(
                "No_Target_Damage",
                result.get(1).labelName()
        );

        assertEquals(
                "Windscreen_Damage",
                result.get(2).labelName()
        );

        ArgumentCaptor<DetectCustomLabelsRequest>
                captor = ArgumentCaptor.forClass(
                        DetectCustomLabelsRequest.class
                );

        verify(rekognitionClient)
                .detectCustomLabels(captor.capture());

        DetectCustomLabelsRequest request =
                captor.getValue();

        assertEquals(
                MODEL_ARN,
                request.projectVersionArn()
        );

        assertEquals(
                BUCKET,
                request.image().s3Object().bucket()
        );

        assertEquals(
                OBJECT_KEY,
                request.image().s3Object().name()
        );

        assertEquals(
                0.0f,
                request.minConfidence(),
                0.001f
        );
    }

    // Test 02: No labels returned
    @Test
    void shouldReturnEmptyListWhenNoLabelsDetected() {

        DetectCustomLabelsResponse response =
                DetectCustomLabelsResponse.builder()
                        .customLabels(
                                List.<CustomLabel>of()
                        )
                        .build();

        when(rekognitionClient.detectCustomLabels(
                any(DetectCustomLabelsRequest.class)
        )).thenReturn(response);

        List<AiLabelPrediction> result =
                service.classify(BUCKET, OBJECT_KEY);

        assertTrue(result.isEmpty());
    }

    // Test 03: Unauthorized bucket
    @Test
    void shouldRejectUnauthorizedBucket() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.classify(
                        "unauthorized-bucket",
                        OBJECT_KEY
                )
        );

        verifyNoInteractions(rekognitionClient);
    }

    // Test 04: Unauthorized image prefix
    @Test
    void shouldRejectUnauthorizedImagePrefix() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.classify(
                        BUCKET,
                        "member04-ai-dataset/Training/car.jpg"
                )
        );

        verifyNoInteractions(rekognitionClient);
    }

    // Test 05: Empty object key
    @Test
    void shouldRejectBlankObjectKey() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.classify(BUCKET, " ")
        );

        verifyNoInteractions(rekognitionClient);
    }

    // Test 06: AWS communication failure
    @Test
    void shouldHandleAwsCommunicationFailure() {

        SdkClientException awsException =
                SdkClientException.builder()
                        .message("Simulated AWS failure")
                        .build();

        when(rekognitionClient.detectCustomLabels(
                any(DetectCustomLabelsRequest.class)
        )).thenThrow(awsException);

        AiClassificationException exception =
                assertThrows(
                        AiClassificationException.class,
                        () -> service.classify(
                                BUCKET,
                                OBJECT_KEY
                        )
                );

        assertSame(
                awsException,
                exception.getCause()
        );
    }

    // Test 07: Invalid prediction from AWS
    @Test
    void shouldRejectInvalidPrediction() {

        CustomLabel invalidLabel =
                CustomLabel.builder()
                        .name("Bumper_Damage")
                        .build();

        DetectCustomLabelsResponse response =
                DetectCustomLabelsResponse.builder()
                        .customLabels(invalidLabel)
                        .build();

        when(rekognitionClient.detectCustomLabels(
                any(DetectCustomLabelsRequest.class)
        )).thenReturn(response);

        assertThrows(
                AiClassificationException.class,
                () -> service.classify(
                        BUCKET,
                        OBJECT_KEY
                )
        );
    }

    private CustomLabel label(
            String name,
            float confidence) {

        return CustomLabel.builder()
                .name(name)
                .confidence(confidence)
                .build();
    }
}
