package fi.tamk.reservation.event;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

@Component
public class ReservationEventPublisher {

    private final JmsTemplate jmsTemplate;
    private final JsonMapper jsonMapper;
    private final String queueName;

    public ReservationEventPublisher(
            JmsTemplate jmsTemplate,
            JsonMapper jsonMapper,
            @Value("${app.reservation-queue}") String queueName) {
        this.jmsTemplate = jmsTemplate;
        this.jsonMapper = jsonMapper;
        this.queueName = queueName;
    }

    public void publish(ReservationCreatedEvent event) {
        String json = jsonMapper.writeValueAsString(event);
        jmsTemplate.convertAndSend(queueName, json);
    }
}