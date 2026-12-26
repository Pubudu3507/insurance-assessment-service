package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.repository.AssessmentRepository;
import com.ousl.insurance.assessment.repository.ResultOutboxRepository;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.*;
import software.amazon.awssdk.services.rekognition.RekognitionClient;
import software.amazon.awssdk.services.rekognition.model.*;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles({"aws-ai","jobs","sqs"})
@AutoConfigureMockMvc
@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:queue_test","spring.jpa.hibernate.ddl-auto=create-drop",
        "ASSESSMENT_JOB_TOKEN=only-for-test-12345678901234567890",
        "MEMBER03_API_TOKEN=only-for-test-12345678901234567891","MEMBER03_BUCKET=demo",
        "MEMBER03_BASE_URL=http://127.0.0.1:8083",
        "MEMBER03_REGION=ap-southeast-2",
        "ASSESSMENT_SQS_QUEUE_URL=https://sqs.ap-southeast-2.amazonaws.com/111111111111/test",
        "app.aws.sqs.initial-delay-ms=600000"})
class QueuedJobsTest {
    static final String TOKEN="only-for-test-12345678901234567890";
    static final String PATH="/api/assessments/jobs";
    static final String BODY="""
            {"jobId":"job-1","claimId":"CLM-001","imageId":"img-1","bucket":"demo","objectKey":"claims/CLM-001/a.jpg"}
            """;
    @Autowired MockMvc mvc;
    @Autowired SqsAssessmentConsumer consumer;
    @Autowired AssessmentRepository assessments;
    @Autowired ResultOutboxRepository events;
    @Autowired JsonMapper json;
    @MockitoBean SqsClient sqs;
    @MockitoBean RekognitionClient ai;
    @MockitoSpyBean Member03ImageClient images;

    @Test void rejectsMissingToken() throws Exception {
        mvc.perform(post(PATH).contentType("application/json").content(BODY)).andExpect(status().isUnauthorized());
        verifyNoInteractions(sqs);
    }
    @Test void rejectsBadJobs() throws Exception {
        for (String body : new String[]{BODY.replace("demo","other"),BODY.replace("/CLM-001/","/other/"),
                BODY.replace("a.jpg","../a.jpg"),BODY.replace("}",",\"url\":\"secret\"}"),BODY.replace("\"job-1\"","1")}) {
            mvc.perform(post(PATH).header("X-Job-Token",TOKEN).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(sqs);
    }
    @Test void failedSend() throws Exception {
        when(sqs.sendMessage(any(SendMessageRequest.class))).thenThrow(SqsException.builder().message("denied").build());
        mvc.perform(post(PATH).header("X-Job-Token",TOKEN).contentType("application/json").content(BODY))
                .andExpect(status().isServiceUnavailable());
    }
    void deliver(String body) {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder()
                .messages(Message.builder().body(body).receiptHandle("receipt").messageId("m1").build()).build());
    }
    @Test void wrongHostOrKeyNeverDownloaded() throws Exception {
        deliver(BODY.replace("job-1","job-2"));
        for (String url : new String[]{"https://other.example/claims/CLM-001/a.jpg?X-Amz-Signature=test",
                "https://demo.s3.ap-southeast-2.amazonaws.com/claims/CLM-001/b.jpg?X-Amz-Signature=test"}) {
            doReturn(json.writeValueAsBytes(Map.of("url",url))).when(images).get(any(),anyString(),anyInt());
            consumer.pollMessages();
        }
        verify(images,never()).get(any(),isNull(),anyInt());
        verify(sqs,never()).deleteMessage(any(DeleteMessageRequest.class));
        verifyNoInteractions(ai);
    }
    @Test void jobThroughQueueAndReplay() throws Exception {
        var sent = org.mockito.ArgumentCaptor.forClass(SendMessageRequest.class);
        when(sqs.sendMessage(any(SendMessageRequest.class))).thenReturn(SendMessageResponse.builder().messageId("m1").build());
        mvc.perform(post(PATH).header("X-Job-Token",TOKEN).contentType("application/json").content(BODY))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.messageId").value("m1"));
        verify(sqs).sendMessage(sent.capture());
        assertEquals(json.readTree(BODY),json.readTree(sent.getValue().messageBody()));
        deliver(sent.getValue().messageBody());
        String url="https://demo.s3.ap-southeast-2.amazonaws.com/claims/CLM-001/a.jpg?X-Amz-Signature=test";
        doReturn(json.writeValueAsBytes(Map.of("url",url))).when(images).get(
                URI.create("http://127.0.0.1:8083/api/images/img-1/presigned-url"),"only-for-test-12345678901234567891",16384);
        byte[] data = {-1,-40,-1,1,2};
        doReturn(data).when(images).get(URI.create(url),null,4194304);
        when(ai.detectCustomLabels(any(DetectCustomLabelsRequest.class))).thenReturn(DetectCustomLabelsResponse.builder()
                .customLabels(CustomLabel.builder().name("Bumper_Damage").confidence(98f).build()).build());
        consumer.pollMessages();
        consumer.pollMessages();
        verify(ai).detectCustomLabels(argThat((DetectCustomLabelsRequest req) ->
                java.util.Arrays.equals(data,req.image().bytes().asByteArray())));
        verify(sqs,times(2)).deleteMessage(any(DeleteMessageRequest.class));
        assertEquals(1,assessments.count());
        assertEquals(1,events.count());
    }
}
