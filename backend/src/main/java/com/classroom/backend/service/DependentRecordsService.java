package com.classroom.backend.service;

import com.classroom.backend.model.Evaluation;
import com.classroom.backend.model.Student;
import com.classroom.backend.model.TransportRoute;
import com.classroom.backend.repository.AttendanceRecordRepository;
import com.classroom.backend.repository.EvaluationRepository;
import com.classroom.backend.repository.GradeModificationRequestRepository;
import com.classroom.backend.repository.HomeworkAssignmentRepository;
import com.classroom.backend.repository.ParentContactRepository;
import com.classroom.backend.repository.RollCallSessionRepository;
import com.classroom.backend.repository.ScheduleItemRepository;
import com.classroom.backend.repository.StudentGradeRepository;
import com.classroom.backend.repository.StudentRepository;
import com.classroom.backend.repository.TeacherRepository;
import com.classroom.backend.repository.TransportRouteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Removes or unlinks the records that point at a student, class or course, so deleting it
 * from the console does not fail on a foreign key ("encore utilisé ailleurs").
 */
@Service
@RequiredArgsConstructor
public class DependentRecordsService {

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final StudentGradeRepository studentGradeRepository;
    private final GradeModificationRequestRepository gradeModificationRequestRepository;
    private final EvaluationRepository evaluationRepository;
    private final ParentContactRepository parentContactRepository;
    private final TransportRouteRepository transportRouteRepository;
    private final ScheduleItemRepository scheduleItemRepository;
    private final HomeworkAssignmentRepository homeworkAssignmentRepository;
    private final RollCallSessionRepository rollCallSessionRepository;
    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;

    /** Before deleting a student: their attendance, grades and grade requests go; parents and bus routes are unlinked. */
    @Transactional
    public void releaseStudent(String studentId) {
        attendanceRecordRepository.deleteAll(attendanceRecordRepository.findByStudentId(studentId));
        gradeModificationRequestRepository.deleteAll(gradeModificationRequestRepository.findByStudent_Id(studentId));
        studentGradeRepository.deleteAll(studentGradeRepository.findByStudentId(studentId));
        parentContactRepository.findByStudentId(studentId).forEach(parent -> {
            parent.setStudent(null);
            parentContactRepository.save(parent);
        });
        for (TransportRoute route : transportRouteRepository.findByStudentId(studentId)) {
            route.getStudents().removeIf(s -> studentId.equals(s.getId()));
            transportRouteRepository.save(route);
        }
    }

    /**
     * Before deleting a class: its students stay but no longer have a class; its timetable,
     * homework, roll calls, attendance, evaluations and grades go; teachers are unassigned.
     */
    @Transactional
    public void releaseClass(String classId) {
        for (Student student : studentRepository.findAll()) {
            if (student.getClassItem() != null && classId.equals(student.getClassItem().getId())) {
                student.setClassItem(null);
                studentRepository.save(student);
            }
        }
        teacherRepository.findByAssignedClassId(classId).forEach(teacher -> {
            teacher.getAssignedClasses().removeIf(c -> classId.equals(c.getId()));
            teacherRepository.save(teacher);
        });
        deleteEvaluations(evaluationRepository.findByClassItemId(classId));
        attendanceRecordRepository.deleteAll(attendanceRecordRepository.findByClassItemId(classId));
        rollCallSessionRepository.deleteAll(rollCallSessionRepository.findByClassItem_Id(classId));
        homeworkAssignmentRepository.deleteAll(homeworkAssignmentRepository.findByClassItemIdOrderByDueDateAsc(classId));
        scheduleItemRepository.deleteAll(scheduleItemRepository.findByClassItemId(classId));
    }

    /** Before deleting a course: its timetable slots, evaluations and their grades go. */
    @Transactional
    public void releaseCourse(String courseId) {
        deleteEvaluations(evaluationRepository.findByCourseId(courseId));
        scheduleItemRepository.deleteAll(scheduleItemRepository.findByCourseId(courseId));
    }

    private void deleteEvaluations(List<Evaluation> evaluations) {
        if (evaluations.isEmpty()) return;
        List<String> ids = evaluations.stream().map(Evaluation::getId).toList();
        gradeModificationRequestRepository.deleteAll(gradeModificationRequestRepository.findByEvaluation_IdIn(ids));
        for (String id : ids) {
            studentGradeRepository.deleteAll(studentGradeRepository.findByEvaluationId(id));
        }
        evaluationRepository.deleteAll(evaluations);
    }
}
