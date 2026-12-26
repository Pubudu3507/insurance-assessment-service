package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.dto.AssessmentResponse;
import com.ousl.insurance.assessment.dto.DetectedDamageResponse;
import com.ousl.insurance.assessment.dto.SimulateAssessmentRequest;

import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.AssessmentStatus;
import com.ousl.insurance.assessment.model.DamageType;
import com.ousl.insurance.assessment.model.DetectedDamage;

import com.ousl.insurance.assessment.repository.AssessmentRepository;

import jakarta.persistence.EntityNotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AssessmentService {

    private final AssessmentRepository assessmentRepository;

    private final DamageRateService damageRateService;

    public AssessmentService(
            AssessmentRepository assessmentRepository,
            DamageRateService damageRateService) {

        this.assessmentRepository = assessmentRepository;
        this.damageRateService = damageRateService;
    }

    // Create assessment using simulated AI labels
    @Transactional
    public AssessmentResponse createSimulatedAssessment(
            SimulateAssessmentRequest request) {

        // Convert incoming labels to supported damage types
        List<DamageType> damageTypes = request.damageTypes()
                .stream()
                .map(DamageType::valueOf)
                .toList();

        // Check whether this job has already been processed
        var existingAssessment =
                assessmentRepository.findByJobId(
                        request.jobId()
                );

        if (existingAssessment.isPresent()) {

            Assessment existing = existingAssessment.get();

            Set<DamageType> existingTypes =
                    existing.getDetectedDamages()
                            .stream()
                            .map(DetectedDamage::getDamageType)
                            .collect(Collectors.toSet());

            if (!Objects.equals(
                        existing.getClaimId(),
                        request.claimId()
                )
                || !Objects.equals(
                        existing.getImageId(),
                        request.imageId()
                )
                || !existingTypes.equals(
                        Set.copyOf(damageTypes)
                )
                || existing.getAssessmentStatus()
                        != AssessmentStatus.COMPLETED) {

                throw new IllegalStateException(
                        "Job ID already exists with different data"
                );
            }

            return toResponse(existing);
        }

        // Create a new assessment
        Assessment assessment = new Assessment(
                request.jobId(),
                request.claimId(),
                request.imageId()
        );

        // Apply predefined repair prices
        damageRateService.applyDamageRates(
                assessment,
                damageTypes
        );

        // Mark assessment as completed
        assessment.markCompleted();

        // Save the assessment and detected damage records
        Assessment savedAssessment =
                assessmentRepository.saveAndFlush(assessment);

        return toResponse(savedAssessment);
    }

    // Retrieve all assessments
    @Transactional(readOnly = true)
    public List<AssessmentResponse> getAllAssessments() {

        return assessmentRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // Retrieve assessment by assessment ID
    @Transactional(readOnly = true)
    public AssessmentResponse getAssessmentById(
            UUID assessmentId) {

        Assessment assessment = assessmentRepository
                .findById(assessmentId)
                .orElseThrow(() ->
                        new EntityNotFoundException(
                                "Assessment not found"
                        )
                );

        return toResponse(assessment);
    }

    // Retrieve assessments for a specific insurance claim
    @Transactional(readOnly = true)
    public List<AssessmentResponse> getAssessmentsByClaimId(
            String claimId) {

        return assessmentRepository
                .findByClaimId(claimId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // Convert database entity into API response DTO
    private AssessmentResponse toResponse(
            Assessment assessment) {

        List<DetectedDamageResponse> damages =
                assessment.getDetectedDamages()
                        .stream()
                        .map(damage ->
                                new DetectedDamageResponse(
                                        damage.getDamageType(),
                                        damage.getRateLkr()
                                )
                        )
                        .toList();

        return new AssessmentResponse(
                assessment.getAssessmentId(),
                assessment.getClaimId(),
                "CAR",
                damages,
                assessment.getTotalEstimatedLkr(),
                assessment.getAssessmentStatus(),
                assessment.isReviewRequired(),
                assessment.getVersion()
        );
    }
}
