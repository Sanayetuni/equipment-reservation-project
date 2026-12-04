package fi.tamk.reservation.service;

import fi.tamk.reservation.dto.ReservationRequest;
import fi.tamk.reservation.dto.ReservationResponse;
import fi.tamk.reservation.event.ReservationCreatedEvent;
import fi.tamk.reservation.model.Equipment;
import fi.tamk.reservation.model.OutboxEvent;
import fi.tamk.reservation.model.Reservation;
import fi.tamk.reservation.repository.EquipmentRepository;
import fi.tamk.reservation.repository.OutboxEventRepository;
import fi.tamk.reservation.repository.ReservationRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

@Service
public class ReservationService {

    private final EquipmentRepository equipmentRepository;
    private final ReservationRepository reservationRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;

    public ReservationService(
            EquipmentRepository equipmentRepository,
            ReservationRepository reservationRepository,
            OutboxEventRepository outboxEventRepository,
            JsonMapper jsonMapper) {
        this.equipmentRepository = equipmentRepository;
        this.reservationRepository = reservationRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional
    public ReservationResponse create(ReservationRequest request) {

        if (request.endDate().isBefore(request.startDate())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "End date cannot be before start date"
            );
        }

        Equipment equipment = equipmentRepository
                .findByIdForUpdate(request.equipmentId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Equipment not found"
                ));

        boolean alreadyBooked =
                reservationRepository.hasOverlappingReservation(
                        equipment.getId(),
                        request.startDate(),
                        request.endDate()
                );

        if (alreadyBooked) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Equipment is already booked for these dates"
            );
        }

        Reservation reservation = new Reservation(
                equipment,
                request.studentEmail().trim(),
                request.startDate(),
                request.endDate()
        );

        Reservation saved = reservationRepository.save(reservation);

        ReservationCreatedEvent event = new ReservationCreatedEvent(
                UUID.randomUUID().toString(),
                "ReservationCreated",
                saved.getId(),
                equipment.getId(),
                equipment.getName(),
                saved.getStudentEmail(),
                saved.getStartDate(),
                saved.getEndDate()
        );

        String payload = jsonMapper.writeValueAsString(event);

        outboxEventRepository.save(
                new OutboxEvent(event.eventId(), payload)
        );

        return ReservationResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<ReservationResponse> findAll() {
        return reservationRepository.findAll()
                .stream()
                .map(ReservationResponse::from)
                .toList();
    }
}