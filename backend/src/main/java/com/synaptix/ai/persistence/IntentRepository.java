package com.synaptix.ai.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface IntentRepository extends JpaRepository<IntentRecord, Long> {
    Optional<IntentRecord> findFirstByIntentIdOrderByVersionDesc(UUID intentId);
    long countByStatus(String status);
}
