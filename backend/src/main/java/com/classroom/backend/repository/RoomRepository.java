package com.classroom.backend.repository;

import com.classroom.backend.model.Room;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RoomRepository extends JpaRepository<Room, String> {
    List<Room> findByType(String type);
    List<Room> findBySchoolIdOrSchoolIdIsNull(String schoolId);
}
