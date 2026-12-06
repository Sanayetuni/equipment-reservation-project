package fi.tamk.notification.event;

import fi.tamk.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Listens to the reservation queue on Artemis.
 *
 * The listener session is transacted (see application.properties):
 * if this method throws, for example because the database is down,
 * Artemis keeps the message and delivers it again later.
 * Messages that can never be processed (broken JSON, wrong type)
 * are logged and acknowledged so they do not block the queue.
 */
@Component
public class ReservationEventListener {

    private static final Logger log =
            LoggerFactory.getLogger(ReservationEventListener.class);

    private final JsonMapper jsonMapper;
    private final NotificationService notificationService;

    public ReservationEventListener(JsonMapper jsonMapper,
                                    NotificationService notificationService) {
        this.jsonMapper = jsonMapper;
        this.notificationService = notificationService;
    }

    @JmsListener(destination = "${app.reservation-queue}")
    public void onMessage(String json) {
        ReservationCreatedEvent event;
        try {
            event = jsonMapper.readValue(json, ReservationCreatedEvent.class);
        } catch (JacksonException invalidJson) {
            log.error("Discarding message that is not valid event JSON: {}", json);
            return;
        }

        String problem = event.validationError();
        if (problem != null) {
            log.error("Discarding event {}: {}", event.eventId(), problem);
            return;
        }

        notificationService.handle(event);
    }
}
