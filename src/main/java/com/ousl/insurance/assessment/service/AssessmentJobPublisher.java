package com.ousl.insurance.assessment.service;
import com.ousl.insurance.assessment.dto.QueuedAssessmentRequest;
import com.ousl.insurance.assessment.dto.QueuedAssessmentResponse;
import com.ousl.insurance.assessment.config.Member03Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import tools.jackson.databind.json.JsonMapper;

@Service
@Profile("jobs & aws-ai & !local")
@EnableConfigurationProperties(Member03Properties.class)
public class AssessmentJobPublisher {
    private final SqsClient sqs;
    private final JsonMapper mapper;
    private final String queue;
    private final Member03Properties properties;
    public AssessmentJobPublisher(SqsClient sqs, JsonMapper mapper,
            @Value("${app.aws.sqs.queue-url}") String queue, Member03Properties properties) {
        if (queue.isBlank()) throw new IllegalArgumentException("Queue URL required");
        this.sqs=sqs; this.mapper=mapper; this.queue=queue; this.properties=properties;
    }
    public QueuedAssessmentResponse publish(QueuedAssessmentRequest job) {
        Member03ImageClient.validateReference(properties, job.jobId(), job.claimId(),
                job.imageId(), job.bucket(), job.objectKey());
        var result=sqs.sendMessage(SendMessageRequest.builder().queueUrl(queue)
                .messageBody(mapper.writeValueAsString(job)).build());
        if (result.messageId()==null || result.messageId().isBlank())
            throw new IllegalStateException("Queue submission unconfirmed");
        return new QueuedAssessmentResponse(job.jobId(), result.messageId(), "QUEUED");
    }
}
