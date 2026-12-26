package com.ousl.insurance.assessment.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.ousl.insurance.assessment.dto.*;
import com.ousl.insurance.assessment.config.Member03Properties;
import tools.jackson.databind.json.JsonMapper;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.*;

class Phase30JobPublisherTest {
    private final SqsClient sqs = mock(SqsClient.class);
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final Member03Properties props = new Member03Properties("https://example.invalid","test-only-token-01234567890123456789","bucket","us-east-1","claims");
    private final AssessmentJobPublisher publisher = new AssessmentJobPublisher(sqs,mapper,"test-queue",props);
    @Test void sendsFiveFields() {
        var job = new QueuedAssessmentRequest("job1","claim1","img1","bucket","claims/claim1/img1.jpg");
        when(sqs.sendMessage(any(SendMessageRequest.class))).thenReturn(SendMessageResponse.builder().messageId("msg1").build());
        assertEquals("QUEUED",publisher.publish(job).status());
        var captor = org.mockito.ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqs).sendMessage(captor.capture());
        assertEquals("test-queue",captor.getValue().queueUrl());
        assertEquals(job,mapper.readValue(captor.getValue().messageBody(),QueuedAssessmentRequest.class));
        assertEquals(5,mapper.readTree(captor.getValue().messageBody()).size());
    }
    @Test void rejectsWrongBucket() {
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(new QueuedAssessmentRequest("job1","claim1","img1","other","claims/claim1/img1.jpg")));
        verifyNoInteractions(sqs);
    }
}
