package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.dto.*;
import com.ousl.insurance.assessment.model.*;
import com.ousl.insurance.assessment.repository.AssessmentRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

@Service
public class ManualAssessmentService {
    private final AssessmentRepository repository;
    private final DamageRateService rates;
    private final ResultOutboxService outbox;

    public ManualAssessmentService(AssessmentRepository repository, DamageRateService rates,
                                   ResultOutboxService outbox) {
        this.repository = repository;
        this.rates = rates;
        this.outbox = outbox;
    }

    @Transactional
    public AssessmentResponse add(ManualAssessmentRequest request) {
        DamageType selected = parse(request.damageType());
        var existing = repository.findByJobId(request.jobId());
        if (existing.isPresent()) {
            Assessment a = existing.get();
            if (a.getClaimId().equals(request.claimId()) && a.getImageId().equals(request.imageId())
                    && alreadyReviewed(a, selected)) return response(a);
            throw new IllegalStateException("Job ID already exists with different data.");
        }
        if (!repository.findByImageId(request.imageId()).isEmpty()) {
            throw new IllegalStateException("Image already assessed; use edit_result.");
        }
        Assessment a = new Assessment(request.jobId(), request.claimId(), request.imageId());
        complete(a, selected);
        Assessment saved = repository.saveAndFlush(a);
        outbox.enqueue(saved);
        return response(saved);
    }

    @Transactional
    public AssessmentResponse edit(UUID id, ManualCorrectionRequest request) {
        DamageType selected = parse(request.damageType());
        Assessment a = repository.findForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Assessment not found"));
        if (request.expectedVersion() != null && request.expectedVersion() != a.getVersion()) {
            throw new IllegalStateException("Assessment version is stale.");
        }
        if (alreadyReviewed(a, selected)) return response(a);
        a.prepareManualCorrection(selected);
        complete(a, selected);
        Assessment saved = repository.saveAndFlush(a);
        outbox.enqueue(saved);
        return response(saved);
    }

    // Null represents an explicit No_Target_Damage decision, NOT uncertainty.
    // Preserve the existing DamageType enum and zero-cost handling.
    private DamageType parse(String label) {
        if ("No_Target_Damage".equals(label)) return null;
        return DamageType.valueOf(label);
    }

    private void complete(Assessment a, DamageType selected) {
        if (selected != null) rates.applyDamageRates(a, List.of(selected));
        a.markCompleted();
        a.markManuallyReviewed();
    }

    private boolean alreadyReviewed(Assessment a, DamageType selected) {
        return a.getStatus() == AssessmentStatus.COMPLETED && !a.isReviewRequired()
                && (selected == null ? a.getDetectedDamages().isEmpty()
                    : a.getDetectedDamages().size() == 1
                      && a.getDetectedDamages().get(0).getDamageType() == selected);
    }

    private AssessmentResponse response(Assessment a) {
        return new AssessmentResponse(a.getAssessmentId(), a.getClaimId(), "CAR",
                a.getDetectedDamages().stream().map(d -> new DetectedDamageResponse(
                        d.getDamageType(), d.getRateLkr())).toList(),
                a.getTotalEstimatedLkr(), a.getStatus(), a.isReviewRequired(), a.getVersion());
    }
}
