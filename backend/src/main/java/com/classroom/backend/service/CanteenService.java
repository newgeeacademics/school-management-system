package com.classroom.backend.service;

import com.classroom.backend.dto.request.CanteenMenuItemRequest;
import com.classroom.backend.model.CanteenMenuItem;
import com.classroom.backend.repository.CanteenMenuItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CanteenService {

    private static final String NOT_FOUND = "Plat introuvable.";

    private final CanteenMenuItemRepository canteenMenuItemRepository;
    private final SchoolContextService schoolContextService;

    public List<CanteenMenuItem> findAll() {
        return schoolContextService.ownOrShared(
                canteenMenuItemRepository::findBySchoolIdOrSchoolIdIsNull, canteenMenuItemRepository::findAll);
    }

    public CanteenMenuItem findById(String id) {
        CanteenMenuItem item = canteenMenuItemRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Canteen menu item not found: " + id));
        schoolContextService.assertVisible(item.getSchoolId(), NOT_FOUND);
        return item;
    }

    public List<CanteenMenuItem> findByDay(String day) {
        return canteenMenuItemRepository.findByDay(day).stream()
                .filter(item -> schoolContextService.isVisible(item.getSchoolId()))
                .toList();
    }

    @Transactional
    public CanteenMenuItem create(CanteenMenuItemRequest request) {
        CanteenMenuItem item = CanteenMenuItem.builder()
                .schoolId(schoolContextService.requireUserSchoolId())
                .day(request.getDay())
                .mealType(request.getMealType())
                .dish(request.getDish())
                .note(request.getNote())
                .build();
        return canteenMenuItemRepository.save(item);
    }

    @Transactional
    public CanteenMenuItem update(String id, CanteenMenuItemRequest request) {
        CanteenMenuItem item = findById(id);
        schoolContextService.assertEditable(item.getSchoolId(), NOT_FOUND);
        item.setDay(request.getDay());
        item.setMealType(request.getMealType());
        item.setDish(request.getDish());
        item.setNote(request.getNote());
        return canteenMenuItemRepository.save(item);
    }

    @Transactional
    public void delete(String id) {
        schoolContextService.assertEditable(findById(id).getSchoolId(), NOT_FOUND);
        canteenMenuItemRepository.deleteById(id);
    }
}
