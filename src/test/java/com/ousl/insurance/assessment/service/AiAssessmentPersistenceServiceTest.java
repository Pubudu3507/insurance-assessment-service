package com.ousl.insurance.assessment.service;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;

import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.exception.AiClassificationException;
import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.model.ManualReviewReason;
import com.ousl.insurance.assessment.repository.AssessmentRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {

        "spring.datasource.url=jdbc:h2:mem:ai_persistence_test",

        "spring.jpa.hibernate.ddl-auto=create-drop"

})
@ActiveProfiles("local")
class AiAssessmentPersistenceServiceTest {

    private static final String JOB_ID =
            "JOB-DB-001";

    private static final String CLAIM_ID =
            "CLM-DB-001";

    private static final String IMAGE_ID =
            "IMG-DB-001";

    private static final String BUCKET =
            "test-assessment-bucket";

    private static final String OBJECT_KEY =
            "member04-ai-dataset/Inference-Demo/car.jpg";

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ResultOutboxService resultOutbox;

    @Autowired
    private com.ousl.insurance.assessment.repository.ResultOutboxRepository outboxRepository;

    private RekognitionClassificationService
            classificationService;

    private AiAssessmentPersistenceService
            persistenceService;

    @BeforeEach
    void setUp() {

        // Clear only the isolated test database.

        outboxRepository.deleteAll();
        assessmentRepository.deleteAll();

        classificationService = mock(
                RekognitionClassificationService.class
        );

        AiAssessmentService aiAssessmentService =
                new AiAssessmentService(

                        classificationService,

                        new AiConfidenceValidationService(),

                        new ManualReviewService(),

                        new DamageRateService()
                );

        persistenceService =
                new AiAssessmentPersistenceService(

                        assessmentRepository,

                        aiAssessmentService,

                        transactionManager,
                        resultOutbox
                );
    }

    @Test
    void shouldQueueOneEventForDuplicateAiJob() {
        mockPredictions(93.0f, 10.0f, 25.0f);
        AssessmentResponse first = process();
        assertEquals(first.assessmentId(), process().assessmentId());
        assertEquals(1, outboxRepository.count());
        var event = outboxRepository.findAll().get(0).toEvent();
        assertEquals(first.assessmentId(), event.assessmentId());
        assertEquals(1, event.version());
        assertEquals(AssessmentStatus.COMPLETED, event.assessmentStatus());
    }

    @Test
    void shouldQueueUncertainAiResult() {
        mockPredictions(40.0f, 40.0f, 40.0f);
        AssessmentResponse result = process();
        assertEquals(AssessmentStatus.REVIEW_REQUIRED, result.assessmentStatus());
        assertNull(result.totalEstimatedLkr());
        assertEquals(1, outboxRepository.count());
        var event = outboxRepository.findAll().get(0).toEvent();
        assertEquals(AssessmentStatus.REVIEW_REQUIRED, event.assessmentStatus());
        assertTrue(event.reviewRequired());
    }

    // Test 01:
    // Save an accepted bumper assessment.

    @Test
    void shouldSaveBumperAssessment() {

        mockPredictions(
                93.0f,
                10.0f,
                25.0f
        );

        AssessmentResponse response = process();

        assertNotNull(response.assessmentId());

        assertEquals(
                AssessmentStatus.COMPLETED,
                response.assessmentStatus()
        );

        assertEquals(
                Integer.valueOf(25000),
                response.totalEstimatedLkr()
        );

        assertEquals(
                1,
                response.detectedDamages().size()
        );

        assertEquals(
                DamageType.Bumper_Damage,
                response.detectedDamages()
                        .get(0)
                        .damageType()
        );

        Assessment saved = findSavedAssessment();

        assertEquals(
                response.assessmentId(),
                saved.getAssessmentId()
        );

        assertEquals(
                BUCKET,
                saved.getAiSourceBucket()
        );

        assertEquals(
                OBJECT_KEY,
                saved.getAiSourceObjectKey()
        );

        assertEquals(
                Integer.valueOf(25000),
                saved.getTotalEstimatedLkr()
        );

        assertEquals(
                1L,
                assessmentRepository.count()
        );
    }

    // Test 02:
    // Save an accepted windscreen assessment.

    @Test
    void shouldSaveWindscreenAssessment() {

        mockPredictions(
                15.0f,
                96.0f,
                20.0f
        );

        AssessmentResponse response = process();

        assertEquals(
                Integer.valueOf(65000),
                response.totalEstimatedLkr()
        );

        assertEquals(
                AssessmentStatus.COMPLETED,
                response.assessmentStatus()
        );

        assertEquals(
                DamageType.Windscreen_Damage,
                response.detectedDamages()
                        .get(0)
                        .damageType()
        );

        assertEquals(
                Integer.valueOf(65000),
                findSavedAssessment()
                        .getTotalEstimatedLkr()
        );
    }

    // Test 03:
    // Save an accepted no-target assessment.

    @Test
    void shouldSaveNoTargetAssessment() {

        mockPredictions(
                15.0f,
                10.0f,
                92.0f
        );

        AssessmentResponse response = process();

        assertEquals(
                AssessmentStatus.COMPLETED,
                response.assessmentStatus()
        );

        assertEquals(
                Integer.valueOf(0),
                response.totalEstimatedLkr()
        );

        assertTrue(
                response.detectedDamages().isEmpty()
        );

        assertEquals(
                Integer.valueOf(0),
                findSavedAssessment()
                        .getTotalEstimatedLkr()
        );
    }

    // Test 04:
    // Save an uncertain AI assessment.

    @Test
    void shouldSaveManualReviewAssessment() {

        mockPredictions(
                20.0f,
                30.0f,
                40.393f
        );

        AssessmentResponse response = process();

        assertEquals(
                AssessmentStatus.REVIEW_REQUIRED,
                response.assessmentStatus()
        );

        assertNull(
                response.totalEstimatedLkr()
        );

        assertTrue(
                response.detectedDamages().isEmpty()
        );

        Assessment saved = findSavedAssessment();

        assertEquals(
                ManualReviewReason.LOW_CONFIDENCE,
                saved.getManualReviewReason()
        );

        assertNull(
                saved.getTotalEstimatedLkr()
        );

        // Repeated uncertain jobs must also
        // return the original saved assessment.

        AssessmentResponse repeated = process();

        assertEquals(
                response.assessmentId(),
                repeated.assessmentId()
        );

        verify(classificationService, times(1))
                .classify(BUCKET, OBJECT_KEY);

        assertEquals(
                1L,
                assessmentRepository.count()
        );
    }

    // Test 05:
    // Prevent repeated processing of the same job.

    @Test
    void shouldReturnExistingAssessmentForDuplicateJob() {

        mockPredictions(
                93.0f,
                10.0f,
                25.0f
        );

        AssessmentResponse first = process();

        AssessmentResponse second = process();

        assertEquals(
                first.assessmentId(),
                second.assessmentId()
        );

        assertEquals(
                first.totalEstimatedLkr(),
                second.totalEstimatedLkr()
        );

        assertEquals(
                1L,
                assessmentRepository.count()
        );

        // AWS must be contacted only once.

        verify(classificationService, times(1))
                .classify(BUCKET, OBJECT_KEY);
    }

    // Test 06:
    // Reject the same job ID with different details.

    @Test
    void shouldRejectConflictingDuplicateJob() {

        mockPredictions(
                93.0f,
                10.0f,
                25.0f
        );

        process();

        // Different claim ID.

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.processAndSave(
                        JOB_ID,
                        "OTHER-CLAIM",
                        IMAGE_ID,
                        BUCKET,
                        OBJECT_KEY
                )
        );

        // Different image ID.

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.processAndSave(
                        JOB_ID,
                        CLAIM_ID,
                        "OTHER-IMAGE",
                        BUCKET,
                        OBJECT_KEY
                )
        );

        // Different S3 bucket.

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.processAndSave(
                        JOB_ID,
                        CLAIM_ID,
                        IMAGE_ID,
                        "other-bucket",
                        OBJECT_KEY
                )
        );

        // Different S3 object key.

        assertThrows(
                IllegalStateException.class,
                () -> persistenceService.processAndSave(
                        JOB_ID,
                        CLAIM_ID,
                        IMAGE_ID,
                        BUCKET,
                        "different-image.jpg"
                )
        );

        assertEquals(
                1L,
                assessmentRepository.count()
        );

        verify(classificationService, times(1))
                .classify(BUCKET, OBJECT_KEY);
    }

    // Test 07:
    // Prevent an existing simulated assessment
    // from being mistaken for an actual AI assessment.

    @Test
    void shouldRejectExistingSimulationJob() {

        Assessment simulated = new Assessment(
                JOB_ID,
                CLAIM_ID,
                IMAGE_ID
        );

        simulated.addDamage(
                DamageType.Bumper_Damage,
                25000
        );

        simulated.markCompleted();

        assessmentRepository.saveAndFlush(
                simulated
        );

        assertThrows(
                IllegalStateException.class,
                this::process
        );

        verifyNoInteractions(
                classificationService
        );

        assertEquals(
                1L,
                assessmentRepository.count()
        );
    }

    // Test 08:
    // AWS failure must not create a false assessment.
    // The same job can be retried successfully later.

    @Test
    void shouldAllowRetryAfterAwsFailure() {

        when(classificationService.classify(
                BUCKET,
                OBJECT_KEY
        )).thenThrow(
                new AiClassificationException(
                        "Simulated AWS failure."
                )
        );

        assertThrows(
                AiClassificationException.class,
                this::process
        );

        assertEquals(
                0L,
                assessmentRepository.count()
        );

        // Simulate a successful later AWS response.

        doReturn(
                predictions(
                        93.0f,
                        10.0f,
                        25.0f
                )
        ).when(classificationService)
                .classify(BUCKET, OBJECT_KEY);

        AssessmentResponse response = process();

        assertNotNull(
                response.assessmentId()
        );

        assertEquals(
                Integer.valueOf(25000),
                response.totalEstimatedLkr()
        );

        assertEquals(
                1L,
                assessmentRepository.count()
        );

        verify(classificationService, times(2))
                .classify(BUCKET, OBJECT_KEY);
    }

    // Test 09:
    // Reject invalid request information
    // before calling AWS.

    @Test
    void shouldRejectInvalidRequest() {

        assertThrows(
                IllegalArgumentException.class,
                () -> persistenceService.processAndSave(
                        "",
                        CLAIM_ID,
                        IMAGE_ID,
                        BUCKET,
                        OBJECT_KEY
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> persistenceService.processAndSave(
                        JOB_ID,
                        CLAIM_ID,
                        IMAGE_ID,
                        BUCKET,
                        ""
                )
        );

        verifyNoInteractions(
                classificationService
        );

        assertEquals(
                0L,
                assessmentRepository.count()
        );
    }

    // Helper: Execute the assessment workflow.

    private AssessmentResponse process() {

        return persistenceService.processAndSave(
                JOB_ID,
                CLAIM_ID,
                IMAGE_ID,
                BUCKET,
                OBJECT_KEY
        );
    }

    // Helper: Retrieve the saved database record.

    private Assessment findSavedAssessment() {

        return assessmentRepository
                .findByJobId(JOB_ID)
                .orElseThrow();
    }

    // Helper: Configure mock AI predictions.

    private void mockPredictions(
            float bumper,
            float windscreen,
            float noTarget) {

        when(classificationService.classify(
                BUCKET,
                OBJECT_KEY
        )).thenReturn(
                predictions(
                        bumper,
                        windscreen,
                        noTarget
                )
        );
    }

    // Helper: Create classification results.

    private List<AiLabelPrediction> predictions(
            float bumper,
            float windscreen,
            float noTarget) {

        return List.of(

                new AiLabelPrediction(
                        "Bumper_Damage",
                        bumper
                ),

                new AiLabelPrediction(
                        "Windscreen_Damage",
                        windscreen
                ),

                new AiLabelPrediction(
                        "No_Target_Damage",
                        noTarget
                )
        );
    }
}
