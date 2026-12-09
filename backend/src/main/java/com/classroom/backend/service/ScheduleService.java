package com.classroom.backend.service;

import com.classroom.backend.dto.request.ScheduleItemRequest;
import com.classroom.backend.model.ClassItem;
import com.classroom.backend.model.Course;
import com.classroom.backend.model.ScheduleItem;
import com.classroom.backend.model.Teacher;
import com.classroom.backend.repository.ClassItemRepository;
import com.classroom.backend.repository.CourseRepository;
import com.classroom.backend.repository.ScheduleItemRepository;
import com.classroom.backend.repository.TeacherRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ScheduleService {

    private static final String NOT_FOUND = "Créneau introuvable.";
    private static final String CLASS_NOT_FOUND = "Classe introuvable.";

    private final ScheduleItemRepository scheduleItemRepository;
    private final ClassItemRepository classItemRepository;
    private final CourseRepository courseRepository;
    private final TeacherRepository teacherRepository;
    private final SchoolContextService schoolContextService;

    public List<ScheduleItem> findAll() {
        // A slot belongs to the school of its class.
        return schoolContextService.getCurrentUserSchoolId()
                .map(scheduleItemRepository::findByClassItem_SchoolId)
                .orElseGet(scheduleItemRepository::findAll);
    }

    public ScheduleItem findById(String id) {
        ScheduleItem item = scheduleItemRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Schedule item not found: " + id));
        schoolContextService.assertVisible(schoolOf(item), NOT_FOUND);
        return item;
    }

    public List<ScheduleItem> findByClassId(String classId) {
        return visibleOnly(scheduleItemRepository.findByClassItemId(classId));
    }

    public List<ScheduleItem> findByDay(String day) {
        return visibleOnly(scheduleItemRepository.findByDay(day));
    }

    @Transactional
    public ScheduleItem create(ScheduleItemRequest request) {
        ClassItem classItem = ownClass(request.getClassId());

        Course course = null;
        if (request.getCourseId() != null && !request.getCourseId().isBlank()) {
            course = visibleCourse(request.getCourseId());
        }

        ScheduleItem item = ScheduleItem.builder()
                .classItem(classItem)
                .course(course)
                .teacher(resolveTeacher(request.getTeacherId()))
                .day(request.getDay())
                .time(request.getTime())
                .room(request.getRoom())
                .build();

        return scheduleItemRepository.save(item);
    }

    @Transactional
    public ScheduleItem update(String id, ScheduleItemRequest request) {
        ScheduleItem item = findById(id);
        schoolContextService.assertEditable(schoolOf(item), NOT_FOUND);

        item.setClassItem(ownClass(request.getClassId()));

        if (request.getCourseId() != null && !request.getCourseId().isBlank()) {
            item.setCourse(visibleCourse(request.getCourseId()));
        } else {
            item.setCourse(null);
        }

        item.setTeacher(resolveTeacher(request.getTeacherId()));

        item.setDay(request.getDay());
        item.setTime(request.getTime());
        item.setRoom(request.getRoom());

        return scheduleItemRepository.save(item);
    }

    @Transactional
    public void delete(String id) {
        schoolContextService.assertEditable(schoolOf(findById(id)), NOT_FOUND);
        scheduleItemRepository.deleteById(id);
    }

    private static String schoolOf(ScheduleItem item) {
        return item.getClassItem() != null ? item.getClassItem().getSchoolId() : null;
    }

    private List<ScheduleItem> visibleOnly(List<ScheduleItem> items) {
        return items.stream()
                .filter(item -> schoolContextService.isVisible(schoolOf(item)))
                .toList();
    }

    /** Slots can only be put on a class of the user's own school. */
    private ClassItem ownClass(String classId) {
        ClassItem classItem = classItemRepository.findById(classId)
                .orElseThrow(() -> new RuntimeException("Class not found: " + classId));
        schoolContextService.assertEditable(classItem.getSchoolId(), CLASS_NOT_FOUND);
        return classItem;
    }

    private Course visibleCourse(String courseId) {
        return courseRepository.findById(courseId)
                .filter(course -> schoolContextService.isVisible(course.getSchoolId()))
                .orElse(null);
    }

    private Teacher resolveTeacher(String teacherId) {
        if (teacherId == null || teacherId.isBlank()) {
            return null;
        }
        return teacherRepository.findById(teacherId).orElse(null);
    }
}
