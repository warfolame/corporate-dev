package io.github.warfolame.moveorder.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA over {@link MoveOrderEntity}: {@code save} / {@code saveAndFlush} store a new order,
 * {@link #countByBusinessKey} counts by the business key. Spring writes the implementation from the
 * method names; the reads with joins (the card, the list, the report) stay hand-written SQL in
 * {@link MoveOrderJdbc}.
 */
public interface MoveOrderRepository extends JpaRepository<MoveOrderEntity, UUID> {

    /** 0 or 1: {@code business_key} is UNIQUE. */
    long countByBusinessKey(String businessKey);
}
