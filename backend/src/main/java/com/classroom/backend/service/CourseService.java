package com.classroom.backend.service;

import com.classroom.backend.dto.request.CourseRequest;
import com.classroom.backend.model.Course;
import com.classroom.backend.model.Matiere;
import com.classroom.backend.repository.CourseRepository;
import com.classroom.backend.repository.MatiereRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CourseService {

    private static final String NOT_FOUND = "Cours introuvable.";

    private final DependentRecordsService dependentRecordsService;
    private final CourseRepository courseRepository;
    private final MatiereRepository matiereRepository;
    private final SchoolContextService schoolContextService;

    public List<Course> findAll() {
        return schoolContextService.ownOrShared(
                courseRepository::findBySchoolIdOrSchoolIdIsNull, courseRepository::findAll);
    }

    public Course findById(String id) {
        Course course = courseRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Course not found: " + id));
        schoolContextService.assertVisible(course.getSchoolId(), NOT_FOUND);
        return course;
    }

    public List<Course> findByMatiereId(String matiereId) {
        return courseRepository.findByMatiereId(matiereId).stream()
                .filter(course -> schoolContextService.isVisible(course.getSchoolId()))
                .toList();
    }

    @Transactional
    public Course create(CourseRequest request) {
        String schoolId = schoolContextService.requireUserSchoolId();
        Matiere matiere = null;
        String courseName = request.getName();

        if (request.getMatiereId() != null && !request.getMatiereId().isBlank()) {
            matiere = visibleMatiere(request.getMatiereId());
            if (matiere != null && (courseName == null || courseName.isBlank())) {
                courseName = matiere.getName();
            }
        }

        Course course = Course.builder()
                .name(courseName != null ? courseName : "Unnamed Course")
                .matiere(matiere)
                .level(request.getLevel())
                .schoolId(schoolId)
                .build();

        return courseRepository.save(course);
    }

    @Transactional
    public Course update(String id, CourseRequest request) {
        Course course = findById(id);
        schoolContextService.assertEditable(course.getSchoolId(), NOT_FOUND);
        course.setLevel(request.getLevel());

        if (request.getName() != null && !request.getName().isBlank()) {
            course.setName(request.getName());
        }

        if (request.getMatiereId() != null && !request.getMatiereId().isBlank()) {
            course.setMatiere(visibleMatiere(request.getMatiereId()));
        }

        return courseRepository.save(course);
    }

    @Transactional
    public void delete(String id) {
        schoolContextService.assertEditable(findById(id).getSchoolId(), NOT_FOUND);
        dependentRecordsService.releaseCourse(id);
        courseRepository.deleteById(id);
    }

    /** A subject of the user's school, or a shared one; another school's subject is ignored. */
    private Matiere visibleMatiere(String matiereId) {
        return matiereRepository.findById(matiereId)
                .filter(matiere -> schoolContextService.isVisible(matiere.getSchoolId()))
                .orElse(null);
    }
}
