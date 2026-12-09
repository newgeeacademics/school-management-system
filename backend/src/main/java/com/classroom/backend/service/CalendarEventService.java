package com.classroom.backend.service;

import com.classroom.backend.dto.request.CalendarEventRequest;
import com.classroom.backend.model.CalendarEvent;
import com.classroom.backend.repository.CalendarEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CalendarEventService {

    private static final String NOT_FOUND = "Évènement introuvable.";

    private final CalendarEventRepository calendarEventRepository;
    private final SchoolContextService schoolContextService;

    public List<CalendarEvent> findAll() {
        return schoolContextService.ownOrShared(
                calendarEventRepository::findBySchoolIdOrSchoolIdIsNull, calendarEventRepository::findAll);
    }

    public CalendarEvent findById(String id) {
        CalendarEvent item = calendarEventRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Calendar event not found: " + id));
        schoolContextService.assertVisible(item.getSchoolId(), NOT_FOUND);
        return item;
    }

    public List<CalendarEvent> findByDate(String date) {
        return calendarEventRepository.findByDate(date).stream()
                .filter(item -> schoolContextService.isVisible(item.getSchoolId()))
                .toList();
    }

    @Transactional
    public CalendarEvent create(CalendarEventRequest request) {
        CalendarEvent event = CalendarEvent.builder()
                .schoolId(schoolContextService.requireUserSchoolId())
                .label(request.getLabel())
                .date(request.getDate())
                .time(request.getTime())
                .location(request.getLocation())
                .type(request.getType())
                .build();
        return calendarEventRepository.save(event);
    }

    @Transactional
    public CalendarEvent update(String id, CalendarEventRequest request) {
        CalendarEvent event = findById(id);
        schoolContextService.assertEditable(event.getSchoolId(), NOT_FOUND);
        event.setLabel(request.getLabel());
        event.setDate(request.getDate());
        event.setTime(request.getTime());
        event.setLocation(request.getLocation());
        event.setType(request.getType());
        return calendarEventRepository.save(event);
    }

    @Transactional
    public void delete(String id) {
        schoolContextService.assertEditable(findById(id).getSchoolId(), NOT_FOUND);
        calendarEventRepository.deleteById(id);
    }
}
