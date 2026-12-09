package com.classroom.backend.service;

import com.classroom.backend.dto.response.PortalFeedResponse;
import com.classroom.backend.dto.response.PortalFeedResponse.*;
import com.classroom.backend.model.*;
import com.classroom.backend.model.enums.UserRole;
import com.classroom.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PortalService {

    private final PortalScopeResolver portalScopeResolver;
    private final TeacherClassScopeService teacherClassScopeService;
    private final ScheduleItemRepository scheduleItemRepository;
    private final StudentGradeRepository studentGradeRepository;
    private final CanteenMenuItemRepository canteenMenuItemRepository;
    private final TransportRouteRepository transportRouteRepository;
    private final CalendarEventRepository calendarEventRepository;
    private final SchoolRepository schoolRepository;

    @Transactional(readOnly = true)
    public PortalFeedResponse getFeedForCurrentUser() {
        PortalScopeResolver.PortalScope scope = portalScopeResolver.resolveForCurrentUser();
        AppUser user = scope.user();
        UserRole role = scope.role();
        List<ClassItem> classes = scope.classes();
        List<Student> students = scope.students();
        Teacher scopedTeacher = role == UserRole.TEACHER
                ? teacherClassScopeService.requireTeacherForUser(user)
                : null;

        Set<String> classIds = classes.stream().map(ClassItem::getId).collect(Collectors.toSet());
        Set<String> studentIds = students.stream().map(Student::getId).collect(Collectors.toSet());

        Map<String, String> classNames = classes.stream()
                .collect(Collectors.toMap(ClassItem::getId, ClassItem::getName, (a, b) -> a));

        List<PortalScheduleDto> schedule = role == UserRole.TEACHER
                ? filterScheduleForTeacher(scopedTeacher, classIds)
                : filterSchedule(classIds);

        return PortalFeedResponse.builder()
                .role(role.name())
                .profileName(user.getName())
                .classes(classes.stream().map(this::toClassDto).toList())
                .students(students.stream().map(s -> toStudentDto(s, classNames)).toList())
                .schedule(schedule)
                .grades(filterGrades(studentIds))
                .canteen(canteenMenuItemRepository.findAll().stream()
                        .filter(item -> inSchools(item.getSchoolId(), portalSchoolIds(user, classes, students)))
                        .map(this::toCanteenDto).toList())
                .transport(filterTransport(studentIds))
                .events(calendarEventRepository.findAll().stream()
                        .filter(event -> inSchools(event.getSchoolId(), portalSchoolIds(user, classes, students)))
                        .map(this::toEventDto).toList())
                .schools(resolveSchoolsForPortal(scopedTeacher, classes, students))
                .build();
    }

    /** Schools the portal user belongs to: their account's, their classes' and their children's. */
    static Set<String> portalSchoolIds(AppUser user, List<ClassItem> classes, List<Student> students) {
        Set<String> ids = new LinkedHashSet<>();
        if (user.getSchoolId() != null && !user.getSchoolId().isBlank()) {
            ids.add(user.getSchoolId());
        }
        classes.stream().map(ClassItem::getSchoolId).filter(id -> id != null && !id.isBlank()).forEach(ids::add);
        students.stream().map(Student::getSchoolId).filter(id -> id != null && !id.isBlank()).forEach(ids::add);
        return ids;
    }

    /** Shared legacy records (no school) stay visible to everyone. */
    static boolean inSchools(String schoolId, Set<String> schoolIds) {
        return schoolId == null || schoolId.isBlank() || schoolIds.contains(schoolId);
    }

    private List<PortalSchoolDto> resolveSchoolsForPortal(
            Teacher teacher, List<ClassItem> classes, List<Student> students) {
        Set<String> schoolIds = new LinkedHashSet<>();
        if (teacher != null && teacher.getSchoolId() != null && !teacher.getSchoolId().isBlank()) {
            schoolIds.add(teacher.getSchoolId());
        }
        for (ClassItem clazz : classes) {
            if (clazz.getSchoolId() != null && !clazz.getSchoolId().isBlank()) {
                schoolIds.add(clazz.getSchoolId());
            }
        }
        for (Student student : students) {
            if (student.getSchoolId() != null && !student.getSchoolId().isBlank()) {
                schoolIds.add(student.getSchoolId());
            }
        }
        if (schoolIds.isEmpty()) {
            return List.of();
        }
        return schoolRepository.findAllById(schoolIds).stream().map(this::toSchoolDto).toList();
    }

    private static final List<String> DAY_ORDER = List.of(
            "Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche");

    private List<PortalScheduleDto> filterSchedule(Set<String> classIds) {
        if (classIds.isEmpty()) {
            return List.of();
        }
        return scheduleItemRepository.findByClassItemIdIn(classIds).stream()
                .map(this::toScheduleDto)
                .sorted(this::compareSchedule)
                .toList();
    }

    private List<PortalScheduleDto> filterScheduleForTeacher(Teacher teacher, Set<String> classIds) {
        if (classIds.isEmpty()) {
            return List.of();
        }
        return scheduleItemRepository.findByClassItemIdIn(classIds).stream()
                .filter(item -> teacherClassScopeService.scheduleItemBelongsToTeacher(item, teacher))
                .map(this::toScheduleDto)
                .sorted(this::compareSchedule)
                .toList();
    }

    private PortalScheduleDto toScheduleDto(ScheduleItem item) {
        return PortalScheduleDto.builder()
                .id(item.getId())
                .day(item.getDay())
                .time(item.getTime())
                .room(item.getRoom())
                .className(item.getClassItem() != null ? item.getClassItem().getName() : null)
                .courseName(item.getCourse() != null ? item.getCourse().getName() : null)
                .build();
    }

    private int compareSchedule(PortalScheduleDto a, PortalScheduleDto b) {
        int dayCmp = Integer.compare(dayIndex(a.getDay()), dayIndex(b.getDay()));
        if (dayCmp != 0) {
            return dayCmp;
        }
        return timeSortKey(a.getTime()).compareTo(timeSortKey(b.getTime()));
    }

    private int dayIndex(String day) {
        if (day == null) {
            return 999;
        }
        int idx = DAY_ORDER.indexOf(day.trim());
        return idx >= 0 ? idx : 999;
    }

    private String timeSortKey(String time) {
        if (time == null || time.isBlank()) {
            return "99:99";
        }
        String normalized = time.trim().replace('h', ':');
        if (normalized.matches("\\d{1,2}:\\d{2}")) {
            String[] parts = normalized.split(":");
            return String.format("%02d:%02d", Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
        }
        return normalized;
    }

    private List<PortalGradeDto> filterGrades(Set<String> studentIds) {
        if (studentIds.isEmpty()) {
            return List.of();
        }
        return studentGradeRepository.findByStudentIdIn(studentIds).stream()
                .map(g -> PortalGradeDto.builder()
                        .id(g.getId())
                        .score(g.getScore())
                        .studentName(g.getStudent().getName())
                        .evaluationLabel(g.getEvaluation() != null ? g.getEvaluation().getLabel() : null)
                        .build())
                .toList();
    }

    private List<PortalTransportDto> filterTransport(Set<String> studentIds) {
        if (studentIds.isEmpty()) {
            return List.of();
        }
        return transportRouteRepository.findAll().stream()
                .filter(route -> route.getStudents() != null && route.getStudents().stream()
                        .anyMatch(s -> studentIds.contains(s.getId())))
                .map(route -> PortalTransportDto.builder()
                        .id(route.getId())
                        .name(route.getName())
                        .driverName(route.getDriverName())
                        .departureTime(route.getDepartureTime())
                        .returnTime(route.getReturnTime())
                        .build())
                .toList();
    }

    private PortalClassDto toClassDto(ClassItem c) {
        Teacher teacher = c.getHomeroomTeacher();
        return PortalClassDto.builder()
                .id(c.getId())
                .name(c.getName())
                .level(c.getLevel())
                .studentsCount(c.getStudentsCount())
                .homeroomTeacherId(teacher != null ? teacher.getId() : null)
                .homeroomTeacherName(teacher != null ? teacher.getName() : null)
                .homeroomTeacherSubject(teacher != null ? teacher.getSubject() : null)
                .homeroomTeacherPhone(teacher != null ? teacher.getPhone() : null)
                .homeroomTeacherEmail(teacher != null ? teacher.getEmail() : null)
                .build();
    }

    private PortalStudentDto toStudentDto(Student s, Map<String, String> classNames) {
        String classId = s.getClassItem() != null ? s.getClassItem().getId() : null;
        return PortalStudentDto.builder()
                .id(s.getId())
                .name(s.getName())
                .classId(classId)
                .className(classId != null ? classNames.getOrDefault(classId,
                        s.getClassItem() != null ? s.getClassItem().getName() : null) : null)
                .build();
    }

    private PortalCanteenDto toCanteenDto(CanteenMenuItem item) {
        return PortalCanteenDto.builder()
                .id(item.getId())
                .day(item.getDay())
                .mealType(item.getMealType() != null ? item.getMealType().name() : null)
                .dish(item.getDish())
                .note(item.getNote())
                .build();
    }

    private PortalEventDto toEventDto(CalendarEvent event) {
        return PortalEventDto.builder()
                .id(event.getId())
                .label(event.getLabel())
                .date(event.getDate())
                .time(event.getTime())
                .location(event.getLocation())
                .build();
    }

    private PortalSchoolDto toSchoolDto(School school) {
        return PortalSchoolDto.builder()
                .id(school.getId())
                .name(school.getName())
                .city(school.getCity())
                .country(school.getCountry())
                .officialEmail(school.getOfficialEmail())
                .build();
    }
}
