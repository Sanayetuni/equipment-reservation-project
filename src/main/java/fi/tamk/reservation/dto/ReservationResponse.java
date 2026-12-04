package fi.tamk.reservation.dto;

import fi.tamk.reservation.model.Reservation;
import java.time.LocalDate;

public record ReservationResponse(
        Long id,
        Long equipmentId,
        String equipmentName,
        String studentEmail,
        LocalDate startDate,
        LocalDate endDate
) {

    public static ReservationResponse from(Reservation reservation) {
        return new ReservationResponse(
                reservation.getId(),
                reservation.getEquipment().getId(),
                reservation.getEquipment().getName(),
                reservation.getStudentEmail(),
                reservation.getStartDate(),
                reservation.getEndDate()
        );
    }
}