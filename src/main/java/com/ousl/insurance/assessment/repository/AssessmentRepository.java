package com.ousl.insurance.assessment.repository;

import com.ousl.insurance.assessment.model.Assessment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AssessmentRepository
        extends JpaRepository<Assessment, UUID> {

    Optional<Assessment> findByJobId(String jobId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Assessment a where a.assessmentId = :id")
    Optional<Assessment> findForUpdate(@Param("id") UUID id);

    List<Assessment> findByClaimId(String claimId);

    List<Assessment> findByImageId(String imageId);

    boolean existsByJobId(String jobId);

}
