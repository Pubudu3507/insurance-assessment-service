package com.ousl.insurance.assessment.repository;

import com.ousl.insurance.assessment.model.ResultOutbox;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResultOutboxRepository extends JpaRepository<ResultOutbox, UUID> {
    List<ResultOutbox> findTop20ByOrderByCreatedAtAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ResultOutbox e where e.id = :id")
    Optional<ResultOutbox> findForDelivery(@Param("id") UUID id);
}
