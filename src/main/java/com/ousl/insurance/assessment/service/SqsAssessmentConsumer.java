package com.ousl.insurance.assessment.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.ousl.insurance.assessment.dto.AiAssessmentRequest;
import com.ousl.insurance.assessment.dto.AssessmentResponse;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;

import tools.jackson.databind.json.JsonMapper;

@Service
@Profile("aws-ai & sqs & !local")
public class SqsAssessmentConsumer {

    private static final Logger log =
            LoggerFactory.getLogger(
                    SqsAssessmentConsumer.class
            );

    private final SqsClient sqsClient;

    private final JsonMapper jsonMapper;

    private final AiAssessmentPersistenceService
            persistenceService;

    private final String queueUrl;

    // Original sqs-only mode continues to use the AWS S3 reference.
    private final Member03ImageClient member03Images;

    public SqsAssessmentConsumer(SqsClient sqsClient, JsonMapper jsonMapper,
            AiAssessmentPersistenceService persistenceService, String queueUrl) {
        this(sqsClient, jsonMapper, persistenceService, queueUrl, Optional.empty());
    }

    @Autowired
    public SqsAssessmentConsumer(

            SqsClient sqsClient,

            JsonMapper jsonMapper,

            AiAssessmentPersistenceService persistenceService,

            @Value("${app.aws.sqs.queue-url}")
            String queueUrl,

            Optional<Member03ImageClient> member03Images) {

        if (queueUrl == null || queueUrl.isBlank()) {

            throw new IllegalArgumentException(
                    "SQS queue URL is required."
            );
        }

        this.sqsClient = sqsClient;

        this.jsonMapper = jsonMapper;

        this.persistenceService = persistenceService;

        this.queueUrl = queueUrl;
        this.member03Images = member03Images.orElse(null);
    }

    @Scheduled(
            fixedDelayString =
                    "${app.aws.sqs.poll-delay-ms:1000}",
            initialDelayString = "${app.aws.sqs.initial-delay-ms:1000}"
    )
    public void pollMessages() {

        try {

            ReceiveMessageRequest request =
                    ReceiveMessageRequest.builder()

                            .queueUrl(queueUrl)

                            .maxNumberOfMessages(1)

                            .waitTimeSeconds(20)

                            .visibilityTimeout(300)

                            .build();

            var response =
                    sqsClient.receiveMessage(request);

            for (Message message : response.messages()) {

                processMessage(message);
            }

        } catch (Exception exception) {

            log.error(
                    "SQS polling failed: {}",
                    exception.getClass().getSimpleName()
            );
        }
    }

    private void processMessage(Message message) {

        try {

            // Convert incoming JSON to our existing DTO.

            AiAssessmentRequest request =
                    jsonMapper.readValue(
                            message.body(),
                            AiAssessmentRequest.class
                    );

            if (request == null) {

                throw new IllegalArgumentException(
                        "Empty assessment message."
                );
            }

            if (member03Images != null) member03Images.validateJob(request);

            AssessmentResponse response = member03Images == null
                    ? persistenceService.processAndSave(request.jobId(), request.claimId(),
                            request.imageId(), request.bucket(), request.objectKey())
                    : persistenceService.processAndSaveFromMember03(request.jobId(), request.claimId(),
                            request.imageId(), request.bucket(), request.objectKey(), member03Images);

            // Delete only after successful database saving.

            DeleteMessageRequest deleteRequest =
                    DeleteMessageRequest.builder()

                            .queueUrl(queueUrl)

                            .receiptHandle(
                                    message.receiptHandle()
                            )

                            .build();

            sqsClient.deleteMessage(deleteRequest);

            log.info(
                    "SQS assessment processed. "
                    + "Job ID: {}, Status: {}, Estimate: {} LKR",

                    request.jobId(),

                    response.assessmentStatus(),

                    response.totalEstimatedLkr()
            );

        } catch (Exception exception) {

            // Do not delete failed messages.
            // SQS retries them and eventually uses the DLQ.

            log.error(
                    "SQS message processing failed. "
                    + "Message ID: {}, Error: {}",
                    message.messageId(),
                    exception.getClass().getSimpleName()
            );
        }
    }
}
