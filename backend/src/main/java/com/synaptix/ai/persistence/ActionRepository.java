package com.synaptix.ai.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ActionRepository extends JpaRepository<ActionRecord, Long> {
    long countByTypeAndSuccess(String type, boolean success);
}
