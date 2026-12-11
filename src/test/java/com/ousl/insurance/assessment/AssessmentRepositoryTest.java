package com.ousl.insurance.assessment;

import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.repository.AssessmentRepository;
import com.ousl.insurance.assessment.repository.DetectedDamageRepository;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class AssessmentRepositoryTest {

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private DetectedDamageRepository detectedDamageRepository;

    @Autowired
    private EntityManager entityManager;

    // Test 01 - Save and retrieve assessment
    @Test
    void shouldSaveAndRetrieveAssessment() {

        Assessment assessment = new Assessment(
                "JOB-001",
                "CLM-001",
                "IMG-001"
        );

        assessment.addDamage(
                DamageType.Bumper_Damage,
                25000
        );

        assessment.addDamage(
                DamageType.Windscreen_Damage,
                65000
        );

        assessment.markCompleted();

        Assessment saved =
                assessmentRepository.saveAndFlush(assessment);

        entityManager.clear();

        Assessment retrieved = assessmentRepository
                .findById(saved.getAssessmentId())
                .orElseThrow();

        assertNotNull(retrieved.getAssessmentId());

        assertNotNull(retrieved.getCreatedAt());

        assertEquals(
                "CLM-001",
                retrieved.getClaimId()
        );

        assertEquals(
                90000,
                retrieved.getTotalEstimatedLkr()
        );

        assertEquals(
                2,
                retrieved.getDetectedDamages().size()
        );

        assertEquals(
                AssessmentStatus.COMPLETED,
                retrieved.getAssessmentStatus()
        );

        assertTrue(retrieved.isReviewRequired());

        assertTrue(
                assessmentRepository.existsByJobId("JOB-001")
        );

        assertEquals(
                1,
                assessmentRepository
                        .findByClaimId("CLM-001").size()
        );

        assertEquals(
                2,
                detectedDamageRepository
                        .findByAssessment_AssessmentId(
                                retrieved.getAssessmentId()
                        ).size()
        );
    }

    // Test 02 - Prevent duplicate damage records
    @Test
    void shouldPreventDuplicateDamageTypes() {

        Assessment assessment = new Assessment(
                "JOB-002",
                "CLM-002",
                "IMG-002"
        );

        assessment.addDamage(
                DamageType.Bumper_Damage,
                25000
        );

        assessment.addDamage(
                DamageType.Bumper_Damage,
                25000
        );

        assessmentRepository.saveAndFlush(assessment);

        assertEquals(
                1,
                assessment.getDetectedDamages().size()
        );

        assertEquals(
                25000,
                assessment.getTotalEstimatedLkr()
        );
    }

    // Test 03 - No supported damage detected
    @Test
    void shouldSaveAssessmentWithoutDetectedDamage() {

        Assessment assessment = new Assessment(
                "JOB-003",
                "CLM-003",
                "IMG-003"
        );

        assessment.markCompleted();

        Assessment saved =
                assessmentRepository.saveAndFlush(assessment);

        entityManager.clear();

        Assessment retrieved = assessmentRepository
                .findById(saved.getAssessmentId())
                .orElseThrow();

        assertEquals(
                0,
                retrieved.getTotalEstimatedLkr()
        );

        assertTrue(
                retrieved.getDetectedDamages().isEmpty()
        );

        assertTrue(retrieved.isReviewRequired());
    }
}