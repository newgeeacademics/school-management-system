package com.classroom.backend.service;

import com.classroom.backend.dto.request.RoomRequest;
import com.classroom.backend.model.Room;
import com.classroom.backend.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RoomService {

    private static final String NOT_FOUND = "Salle introuvable.";

    private final RoomRepository roomRepository;
    private final SchoolContextService schoolContextService;

    public List<Room> findAll() {
        return schoolContextService.ownOrShared(
                roomRepository::findBySchoolIdOrSchoolIdIsNull, roomRepository::findAll);
    }

    public Room findById(String id) {
        Room item = roomRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Room not found: " + id));
        schoolContextService.assertVisible(item.getSchoolId(), NOT_FOUND);
        return item;
    }

    @Transactional
    public Room create(RoomRequest request) {
        Room room = Room.builder()
                .schoolId(schoolContextService.requireUserSchoolId())
                .name(request.getName())
                .type(request.getType())
                .capacity(request.getCapacity())
                .build();
        return roomRepository.save(room);
    }

    @Transactional
    public Room update(String id, RoomRequest request) {
        Room room = findById(id);
        schoolContextService.assertEditable(room.getSchoolId(), NOT_FOUND);
        room.setName(request.getName());
        room.setType(request.getType());
        room.setCapacity(request.getCapacity());
        return roomRepository.save(room);
    }

    @Transactional
    public void delete(String id) {
        schoolContextService.assertEditable(findById(id).getSchoolId(), NOT_FOUND);
        roomRepository.deleteById(id);
    }
}
