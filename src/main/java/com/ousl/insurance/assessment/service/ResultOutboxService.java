package com.ousl.insurance.assessment.service;

import com.ousl.insurance.assessment.dto.AiResultToClaimManager;
import com.ousl.insurance.assessment.model.Assessment;
import com.ousl.insurance.assessment.model.ResultOutbox;
import com.ousl.insurance.assessment.repository.ResultOutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

@Service
public class ResultOutboxService {
    private final ResultOutboxRepository repository;

    public ResultOutboxService(ResultOutboxRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Assessment assessment) {
        repository.save(new ResultOutbox(assessment));
    }

    @Transactional(readOnly = true)
    public List<UUID> pendingIds() {
        return repository.findTop20ByOrderByCreatedAtAsc().stream()
                .map(ResultOutbox::getId).toList();
    }

    // Row lock prevents simultaneous sends by two workers. A crash after send
    // but before commit can still cause a duplicate; Member 02 must deduplicate.
    @Transactional
    public void deliver(UUID id, Consumer<AiResultToClaimManager> sender) {
        repository.findForDelivery(id).ifPresent(event -> {
            sender.accept(event.toEvent());
            repository.delete(event);
        });
    }
}
