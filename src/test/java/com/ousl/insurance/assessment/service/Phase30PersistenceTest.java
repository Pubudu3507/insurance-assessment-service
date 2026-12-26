package com.ousl.insurance.assessment.service;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import com.ousl.insurance.assessment.repository.*;
import com.ousl.insurance.assessment.model.*;
import java.util.List;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:phase30_member03_test","spring.jpa.hibernate.ddl-auto=create-drop"})
@ActiveProfiles("local")
class Phase30PersistenceTest {
    @Autowired AssessmentRepository repository;
    @Autowired ResultOutboxRepository outboxRepository;
    @Autowired ResultOutboxService outbox;
    @Autowired PlatformTransactionManager transactions;
    private final Member03ImageClient images=mock(Member03ImageClient.class);
    private final RekognitionClassificationService classification=mock(RekognitionClassificationService.class);
    private final byte[] bytes={1,2,3};
    private AiAssessmentPersistenceService persistence;
    @BeforeEach void setup() {
        outboxRepository.deleteAll(); repository.deleteAll();
        persistence=new AiAssessmentPersistenceService(repository,new AiAssessmentService(classification,new AiConfidenceValidationService(),new ManualReviewService(),new DamageRateService()),transactions,outbox);
        when(images.downloadImage("img1","bucket","claims/claim1/img1.jpg")).thenReturn(bytes);
        when(classification.classifyBytes(bytes)).thenReturn(List.of(new AiLabelPrediction("Bumper_Damage",93f),new AiLabelPrediction("Windscreen_Damage",10f),new AiLabelPrediction("No_Target_Damage",25f)));
    }
    private com.ousl.insurance.assessment.dto.AssessmentResponse process() {
        return persistence.processAndSaveFromMember03("job1","claim1","img1","bucket","claims/claim1/img1.jpg",images);
    }
    @Test void savesOnceAndSkipsDuplicateDownload() {
        var first=process(); assertEquals(AssessmentStatus.COMPLETED,first.assessmentStatus());
        assertEquals(first.assessmentId(),process().assessmentId());
        assertEquals(1,repository.count()); assertEquals(1,outboxRepository.count());
        verify(images).downloadImage("img1","bucket","claims/claim1/img1.jpg"); verify(classification).classifyBytes(bytes);
    }
    @Test void rejectsConflictingJob() {
        process();
        assertThrows(IllegalStateException.class,()->persistence.processAndSaveFromMember03("job1","claim2","img1","bucket","claims/claim2/img1.jpg",images));
        verifyNoMoreInteractionsAfterDownload(); assertEquals(1,outboxRepository.count());
    }
    private void verifyNoMoreInteractionsAfterDownload() {
        verify(images).downloadImage("img1","bucket","claims/claim1/img1.jpg"); verifyNoMoreInteractions(images);
    }
    @Test void downloadFailureDoesNotPersist() {
        when(images.downloadImage("img1","bucket","claims/claim1/img1.jpg")).thenThrow(new IllegalStateException());
        assertThrows(IllegalStateException.class,()->process()); verifyNoInteractions(classification);
        assertEquals(0,repository.count()); assertEquals(0,outboxRepository.count());
    }
    @Test void classificationFailureDoesNotPersist() {
        when(classification.classifyBytes(bytes)).thenThrow(new IllegalStateException());
        assertThrows(IllegalStateException.class,()->process());
        assertEquals(0,repository.count()); assertEquals(0,outboxRepository.count());
    }
}
