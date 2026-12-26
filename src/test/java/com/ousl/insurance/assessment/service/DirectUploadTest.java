package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.config.AwsProperties;
import com.ousl.insurance.assessment.controller.DirectAssessmentController;
import com.ousl.insurance.assessment.exception.*;
import com.ousl.insurance.assessment.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import software.amazon.awssdk.services.rekognition.RekognitionClient;
import software.amazon.awssdk.services.rekognition.model.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:direct_test","spring.jpa.hibernate.ddl-auto=create-drop"})
@ActiveProfiles("local")
class DirectUploadTest {
    static final String TOKEN = "mock-only".repeat(5);
    @Autowired AssessmentRepository assessments;
    @Autowired ResultOutboxService outbox;
    @Autowired ResultOutboxRepository events;
    @Autowired PlatformTransactionManager tx;
    MockMvc mvc;
    RekognitionClient client;
    byte[] photo;
    @BeforeEach void setup() throws Exception {
        events.deleteAll();
        assessments.deleteAll();
        client = mock(RekognitionClient.class);
        var properties = new AwsProperties("ap-southeast-2","test",new AwsProperties.Rekognition("test"),
                new AwsProperties.S3("unused","unused/"));
        var ai = new AiAssessmentService(new RekognitionClassificationService(client,properties),
                new AiConfidenceValidationService(),new ManualReviewService(),new DamageRateService());
        var persistence = new AiAssessmentPersistenceService(assessments,ai,tx,outbox);
        mvc = MockMvcBuilders.standaloneSetup(new DirectAssessmentController(persistence,TOKEN))
                .setControllerAdvice(new GlobalExceptionHandler(),new AiAssessmentExceptionHandler()).build();
        photo = sample("jpg");
    }
    byte[] sample(String format) throws Exception {
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(100,100,BufferedImage.TYPE_INT_RGB),format,buffer);
        return buffer.toByteArray();
    }
    ResultActions send(String secret, byte[] bytes) throws Exception {
        return mvc.perform(multipart("/api/assessments/analyze-image")
                .file(new MockMultipartFile("image",bytes)).header("X-Upload-Token",secret)
                .param("jobId","job-1").param("claimId","CLM-001").param("imageId","img-1"));
    }
    void predict(float b,float w,float n) {
        when(client.detectCustomLabels(any(DetectCustomLabelsRequest.class))).thenAnswer(call -> {
            Image img = call.<DetectCustomLabelsRequest>getArgument(0).image();
            assertNull(img.s3Object());
            assertArrayEquals(photo,img.bytes().asByteArray());
            return DetectCustomLabelsResponse.builder().customLabels(
                CustomLabel.builder().name("Bumper_Damage").confidence(b).build(),
                CustomLabel.builder().name("Windscreen_Damage").confidence(w).build(),
                CustomLabel.builder().name("No_Target_Damage").confidence(n).build()).build();
        });
    }
    @Test void replayAndConflict() throws Exception {
        predict(95,2,3);
        send(TOKEN,photo).andExpect(status().isOk()).andExpect(jsonPath("$.total_estimated_lkr").value(25000));
        send(TOKEN,photo).andExpect(status().isOk());
        send(TOKEN,sample("png")).andExpect(status().isConflict());
        verify(client,times(1)).detectCustomLabels(any(DetectCustomLabelsRequest.class));
        assertEquals(1,events.count());
        assertEquals(1,assessments.count());
    }
    @Test void windscreen() throws Exception {
        photo=sample("png");
        predict(2,95,3);
        send(TOKEN,photo).andExpect(jsonPath("$.total_estimated_lkr").value(65000));
    }
    @Test void noTarget() throws Exception {
        predict(2,3,95);
        send(TOKEN,photo).andExpect(jsonPath("$.total_estimated_lkr").value(0));
    }
    @Test void uncertain() throws Exception {
        predict(40,35,25);
        send(TOKEN,photo).andExpect(jsonPath("$.assessmentStatus").value("REVIEW_REQUIRED"))
                .andExpect(jsonPath("$.total_estimated_lkr").doesNotExist());
    }
    @Test void rejectsInvalidRequests() throws Exception {
        send("",photo).andExpect(status().isUnauthorized());
        send(TOKEN,new byte[]{1,2}).andExpect(status().isUnsupportedMediaType());
        send(TOKEN,new byte[4194305]).andExpect(status().is(413));
        verifyNoInteractions(client);
    }
}
