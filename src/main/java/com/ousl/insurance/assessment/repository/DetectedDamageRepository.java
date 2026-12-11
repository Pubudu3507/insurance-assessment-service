package com.ousl.insurance.assessment.repository;

import com.ousl.insurance.assessment.model.DetectedDamage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DetectedDamageRepository
        extends JpaRepository<DetectedDamage, Long> {

    List<DetectedDamage> findByAssessment_AssessmentId(
            UUID assessmentId
    );

}