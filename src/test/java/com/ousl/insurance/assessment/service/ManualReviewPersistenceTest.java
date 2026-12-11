
package com.ousl.insurance.assessment.service;

import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.model.ManualReviewReason;
import com.ousl.insurance.assessment.repository.AssessmentRepository;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {

        "spring.datasource.url=jdbc:h2:mem:manual_review_test",

        "spring.jpa.hibernate.ddl-auto=create-drop"

})
@ActiveProfiles("local")
@Transactional
class ManualReviewPersistenceTest {

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private EntityManager entityManager;

    // Test 08: Save and retrieve a manual-review assessment.
    @Test
    void shouldPersistManualReviewAssessment() {

        Assessment assessment = new Assessment(
                "JOB-REVIEW-DB-001",
                "CLM-REVIEW-001",
                "IMG-REVIEW-001"
        );

        assessment.markReviewRequired(
                ManualReviewReason.LOW_CONFIDENCE
        );

        Assessment saved =
                assessmentRepository.saveAndFlush(
                        assessment
                );

        UUID assessmentId =
                saved.getAssessmentId();

        assertNotNull(assessmentId);

        // Clear the persistence context to force
        // the next read to retrieve database data.
        entityManager.clear();

        Assessment retrieved =
                assessmentRepository.findById(
                        assessmentId
                ).orElseThrow();

        assertEquals(
                AssessmentStatus.REVIEW_REQUIRED,
                retrieved.getStatus()
        );

        assertEquals(
                ManualReviewReason.LOW_CONFIDENCE,
                retrieved.getManualReviewReason()
        );

        assertNull(
                retrieved.getTotalEstimatedLkr()
        );

        assertTrue(
                retrieved.getDetectedDamages().isEmpty()
        );

        assertTrue(
                retrieved.isReviewRequired()
        );
    }
}
