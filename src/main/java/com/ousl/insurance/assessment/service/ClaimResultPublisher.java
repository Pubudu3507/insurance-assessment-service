package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.config.AwsProperties;
import com.ousl.insurance.assessment.dto.AiResultToClaimManager;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import tools.jackson.databind.json.JsonMapper;
import java.time.Duration;

@Component
@EnableScheduling
@Profile("aws-ai & results & !local")
public class ClaimResultPublisher {
    private static final Logger log = LoggerFactory.getLogger(ClaimResultPublisher.class);
    private final ResultOutboxService outbox;
    private final JsonMapper mapper;
    private final SqsClient client;
    private final String queueUrl;

    public ClaimResultPublisher(ResultOutboxService outbox, JsonMapper mapper,
            AwsProperties aws, AwsCredentialsProvider credentials,
            @Value("${app.aws.results.queue-url}") String queueUrl,
            @Value("${app.aws.results.region}") String resultRegion) {
        if (queueUrl.isBlank() || !queueUrl.startsWith("https://") || queueUrl.endsWith(".fifo")) {
            throw new IllegalArgumentException("A standard HTTPS result queue URL is required.");
        }
        this.outbox = outbox;
        this.mapper = mapper;
        this.queueUrl = queueUrl;
        this.client = SqsClient.builder()
                .region(Region.of(resultRegion.isBlank() ? aws.region() : resultRegion))
                .credentialsProvider(credentials)
                .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(15))
                        .apiCallAttemptTimeout(Duration.ofSeconds(8)))
                .build();
    }

    @Scheduled(fixedDelayString = "${app.aws.results.poll-delay-ms:3000}", initialDelay = 3000)
    public void publishPending() {
        for (var id : outbox.pendingIds()) {
            try {
                outbox.deliver(id, this::send);
            } catch (RuntimeException ex) {
                log.warn("Result delivery failed; will retry. Outbox ID: {}, error: {}",
                        id, ex.getClass().getSimpleName());
                // Avoid hammering an unavailable queue; retry next scheduled cycle.
                break;
            }
        }
    }

    private void send(AiResultToClaimManager event) {
        client.sendMessage(SendMessageRequest.builder().queueUrl(queueUrl)
                .messageBody(mapper.writeValueAsString(event)).build());
        log.info("Published assessment {} revision {}", event.assessmentId(), event.version());
    }

    @PreDestroy
    public void close() { client.close(); }
}
