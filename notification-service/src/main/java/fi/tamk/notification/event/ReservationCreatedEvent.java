package fi.tamk.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;

/**
 * The event published by the reservation application.
 * Field names must match the event contract in the root README.md.
 * Unknown fields are ignored so the producer can add fields later
 * without breaking this consumer.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReservationCreatedEvent(
        String eventId,
        String eventType,
        Long reservationId,
        Long equipmentId,
        String equipmentName,
        String studentEmail,
        LocalDate startDate,
        LocalDate endDate
) {

    public static final String TYPE = "ReservationCreated";

    /** Returns a reason why the event cannot be processed, or null if it is valid. */
    public String validationError() {
        if (eventId == null || eventId.isBlank()) {
            return "eventId is missing";
        }
        if (!TYPE.equals(eventType)) {
            return "unsupported eventType: " + eventType;
        }
        if (studentEmail == null || studentEmail.isBlank()) {
            return "studentEmail is missing";
        }
        if (startDate == null || endDate == null) {
            return "startDate or endDate is missing";
        }
        return null;
    }
}
