package fi.tamk.reservation.event;

import java.time.LocalDate;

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
}