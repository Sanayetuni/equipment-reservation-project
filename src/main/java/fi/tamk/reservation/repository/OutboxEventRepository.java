package fi.tamk.reservation.repository;

import fi.tamk.reservation.model.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutboxEventRepository
        extends JpaRepository<OutboxEvent, String> {

    List<OutboxEvent>
    findTop20ByPublishedFalseOrderByCreatedAtAsc();
}