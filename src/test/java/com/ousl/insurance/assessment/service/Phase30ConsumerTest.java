package com.ousl.insurance.assessment.service;
import org.junit.jupiter.api.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import org.springframework.test.util.ReflectionTestUtils;
import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.*;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;

class Phase30ConsumerTest {
    private final SqsClient sqs = mock(SqsClient.class);
    private final AiAssessmentPersistenceService persistence = mock(AiAssessmentPersistenceService.class);
    private final Member03ImageClient images = mock(Member03ImageClient.class);
    private final SqsAssessmentConsumer consumer = new SqsAssessmentConsumer(sqs, JsonMapper.builder().build(), persistence, "test-queue");
    private static final String BODY = "{\"jobId\":\"job1\",\"claimId\":\"claim1\",\"imageId\":\"img1\",\"bucket\":\"bucket\",\"objectKey\":\"claims/claim1/img1.jpg\"}";
    @BeforeEach void setup() {
        ReflectionTestUtils.setField(consumer, "member03Images", images);
        message(BODY);
    }
    private void message(String body) {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder().messages(Message.builder().body(body).messageId("m1").receiptHandle("r1").build()).build());
    }
    @Test void deletesOnlyAfterPersistence() {
        when(persistence.processAndSaveFromMember03("job1","claim1","img1","bucket","claims/claim1/img1.jpg",images)).thenReturn(new AssessmentResponse(UUID.randomUUID(),"claim1","CAR",List.of(),0,AssessmentStatus.COMPLETED,false,1));
        consumer.pollMessages();
        var order = inOrder(images,persistence,sqs);
        order.verify(images).validateJob(any());
        order.verify(persistence).processAndSaveFromMember03("job1","claim1","img1","bucket","claims/claim1/img1.jpg",images);
        order.verify(sqs).deleteMessage(DeleteMessageRequest.builder().queueUrl("test-queue").receiptHandle("r1").build());
    }
    @Test void retainsOnProcessingFailure() {
        when(persistence.processAndSaveFromMember03(anyString(),anyString(),anyString(),anyString(),anyString(),same(images))).thenThrow(new IllegalStateException("simulated failure"));
        consumer.pollMessages();
        verify(persistence).processAndSaveFromMember03(anyString(),anyString(),anyString(),anyString(),anyString(),same(images));
        verify(sqs,never()).deleteMessage(any(DeleteMessageRequest.class));
    }
    @Test void retainsInvalidReference() {
        doThrow(new IllegalArgumentException()).when(images).validateJob(any());
        consumer.pollMessages();
        verifyNoInteractions(persistence);
        verify(sqs,never()).deleteMessage(any(DeleteMessageRequest.class));
    }
    @Test void retainsMalformedJson() {
        message("not-json");
        consumer.pollMessages();
        verifyNoInteractions(persistence,images);
        verify(sqs,never()).deleteMessage(any(DeleteMessageRequest.class));
    }
}
