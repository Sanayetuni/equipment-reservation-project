package fi.tamk.reservation.service;

import fi.tamk.reservation.dto.EquipmentRequest;
import fi.tamk.reservation.model.Equipment;
import fi.tamk.reservation.repository.EquipmentRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class EquipmentService {

    private final EquipmentRepository equipmentRepository;

    public EquipmentService(EquipmentRepository equipmentRepository) {
        this.equipmentRepository = equipmentRepository;
    }

    @Transactional
    public Equipment create(EquipmentRequest request) {
        Equipment equipment = new Equipment(
                request.name().trim(),
                request.category().trim()
        );

        return equipmentRepository.save(equipment);
    }

    @Transactional(readOnly = true)
    public List<Equipment> findAll() {
        return equipmentRepository.findAll();
    }
}