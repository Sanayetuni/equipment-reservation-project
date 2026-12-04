package fi.tamk.reservation.event;

import fi.tamk.reservation.model.OutboxEvent;
import fi.tamk.reservation.repository.OutboxEventRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

@Component
public class OutboxEventSender {

    private static final Logger log =
            LoggerFactory.getLogger(OutboxEventSender.class);

    private final OutboxEventRepository outboxEventRepository;
    private final ReservationEventPublisher publisher;
    private final JsonMapper jsonMapper;

    public OutboxEventSender(
            OutboxEventRepository outboxEventRepository,
            ReservationEventPublisher publisher,
            JsonMapper jsonMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.publisher = publisher;
        this.jsonMapper = jsonMapper;
    }

    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    public void sendPendingEvents() {
        for (OutboxEvent pending : outboxEventRepository
                .findTop20ByPublishedFalseOrderByCreatedAtAsc()) {

            try {
                ReservationCreatedEvent event =
                        jsonMapper.readValue(
                                pending.getPayload(),
                                ReservationCreatedEvent.class
                        );

                publisher.publish(event);

                pending.markPublished();
                outboxEventRepository.save(pending);

                log.info("Published reservation event {}",
                        pending.getEventId());

            } catch (Exception exception) {
                log.warn("Event {} could not be sent; will retry: {}",
                        pending.getEventId(),
                        exception.getMessage());
            }
        }
    }
}