
package com.ousl.insurance.assessment.service;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.exception.AiClassificationException;
import com.ousl.insurance.assessment.model.AssessmentStatus;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;

import tools.jackson.databind.json.JsonMapper;

import static org.mockito.Mockito.*;

class SqsAssessmentConsumerTest {

    private static final String QUEUE_URL =
            "https://sqs.ap-southeast-2.amazonaws.com/"
            + "123456789012/test-queue";

    private static final String VALID_MESSAGE = """
            {
                "jobId": "JOB-SQS-001",
                "claimId": "CLM-SQS-001",
                "imageId": "IMG-SQS-001",
                "bucket": "test-bucket",
                "objectKey": "claims/car.jpg"
            }
            """;

    private SqsClient sqsClient;

    private AiAssessmentPersistenceService
            persistenceService;

    private SqsAssessmentConsumer consumer;

    @BeforeEach
    void setUp() {

        sqsClient = mock(SqsClient.class);

        persistenceService = mock(
                AiAssessmentPersistenceService.class
        );

        consumer = new SqsAssessmentConsumer(

                sqsClient,

                JsonMapper.builder().build(),

                persistenceService,

                QUEUE_URL
        );
    }

    // Test 01:
    // Successfully processed messages must be deleted.

    @Test
    void shouldProcessAndDeleteSuccessfulMessage() {

        mockMessage(VALID_MESSAGE);

        AssessmentResponse response =
                new AssessmentResponse(

                        UUID.randomUUID(),

                        "CLM-SQS-001",

                        "CAR",

                        List.of(),

                        0,

                        AssessmentStatus.COMPLETED,

                        true
                );

        when(persistenceService.processAndSave(

                "JOB-SQS-001",

                "CLM-SQS-001",

                "IMG-SQS-001",

                "test-bucket",

                "claims/car.jpg"

        )).thenReturn(response);

        consumer.pollMessages();

        var order = inOrder(
                persistenceService,
                sqsClient
        );

        order.verify(persistenceService)
                .processAndSave(

                        "JOB-SQS-001",

                        "CLM-SQS-001",

                        "IMG-SQS-001",

                        "test-bucket",

                        "claims/car.jpg"
                );

        order.verify(sqsClient)
                .deleteMessage(

                        DeleteMessageRequest.builder()

                                .queueUrl(QUEUE_URL)

                                .receiptHandle("receipt-001")

                                .build()
                );
    }

    // Test 02:
    // Failed processing must not delete the message.

    @Test
    void shouldRetainMessageWhenProcessingFails() {

        mockMessage(VALID_MESSAGE);

        when(persistenceService.processAndSave(

                anyString(),

                anyString(),

                anyString(),

                anyString(),

                anyString()

        )).thenThrow(
                new AiClassificationException(
                        "Simulated AWS failure."
                )
        );

        consumer.pollMessages();

        verify(sqsClient, never())
                .deleteMessage(
                        any(DeleteMessageRequest.class)
                );
    }

    // Test 03:
    // Invalid JSON must not call the AI service.

    @Test
    void shouldRetainInvalidJsonMessage() {

        mockMessage("{ invalid json");

        consumer.pollMessages();

        verifyNoInteractions(
                persistenceService
        );

        verify(sqsClient, never())
                .deleteMessage(
                        any(DeleteMessageRequest.class)
                );
    }

    // Test 04:
    // Empty queues must not trigger processing.

    @Test
    void shouldHandleEmptyQueue() {

        when(sqsClient.receiveMessage(
                any(ReceiveMessageRequest.class)
        )).thenReturn(

                ReceiveMessageResponse.builder()
                        .build()
        );

        consumer.pollMessages();

        verifyNoInteractions(
                persistenceService
        );

        verify(sqsClient, never())
                .deleteMessage(
                        any(DeleteMessageRequest.class)
                );
    }

    private void mockMessage(String body) {

        Message message = Message.builder()

                .messageId("message-001")

                .receiptHandle("receipt-001")

                .body(body)

                .build();

        when(sqsClient.receiveMessage(
                any(ReceiveMessageRequest.class)
        )).thenReturn(

                ReceiveMessageResponse.builder()

                        .messages(message)

                        .build()
        );
    }
}
