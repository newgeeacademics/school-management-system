package com.classroom.backend;

import com.classroom.backend.repository.AttendanceRecordRepository;
import com.classroom.backend.repository.StudentGradeRepository;
import com.classroom.backend.repository.StudentRepository;
import com.classroom.backend.security.JwtTokenProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Students, classes, courses and subjects that are in use can be deleted from the console. */
@SpringBootTest
@AutoConfigureMockMvc
class DeleteLinkedRecordsTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private StudentRepository studentRepository;
    @Autowired private AttendanceRecordRepository attendanceRecordRepository;
    @Autowired private StudentGradeRepository studentGradeRepository;

    private JsonNode send(MockHttpServletRequestBuilder request, String token, Object body, int expected) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        String response = mockMvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return response.isEmpty() ? null : objectMapper.readTree(response);
    }

    private static String id(JsonNode node) {
        return node.get("id").asText();
    }

    @Test
    void schoolDataInUseCanBeDeleted() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 8);
        String admin = send(post("/api/auth/register-school"), null, Map.of(
                "name", "Directeur", "email", "dir." + u + "@example.com", "password", "secret123",
                "school", Map.of("name", "Lycée " + u, "type", "LYCEE")), 201).get("token").asText();
        String teacherEmail = "prof." + u + "@example.com";
        String teacher = id(send(post("/api/teachers"), admin, Map.of("name", "Prof Yao", "subject", "Maths", "email", teacherEmail), 201));
        String clazz = id(send(post("/api/classes"), admin, Map.of(
                "name", "6e B", "level", "Collège - 6ème", "studentsCount", 30, "homeroomTeacherId", teacher), 201));
        String student = id(send(post("/api/students"), admin, Map.of("name", "Aya Koné", "classId", clazz, "email", "aya." + u + "@example.com"), 201));
        String classmate = id(send(post("/api/students"), admin, Map.of("name", "Ibrahim", "classId", clazz, "email", "ibra." + u + "@example.com"), 201));
        String parent = id(send(post("/api/parents"), admin, Map.of("name", "Awa Koné", "email", "awa." + u + "@example.com", "studentId", student), 201));
        String subject = id(send(post("/api/matieres"), admin, Map.of("name", "Maths " + u), 201));
        String course = id(send(post("/api/courses"), admin, Map.of("name", "", "matiereId", subject, "level", "Collège"), 201));
        send(post("/api/schedule"), admin, Map.of("classId", clazz, "courseId", course, "day", "Lundi", "time", "8h00 – 9h00", "room", "Salle 1"), 201);
        String evaluation = id(send(post("/api/grades/evaluations"), admin, Map.of("classId", clazz, "courseId", course, "label", "Devoir 1",
                "date", "2026-12-01", "period", "TRIMESTRE_1", "type", "DEVOIR", "coefficient", 2, "maxScore", 20), 201));
        send(post("/api/grades"), admin, Map.of("evaluationId", evaluation, "studentId", student, "score", 15), 201);
        send(post("/api/grades"), admin, Map.of("evaluationId", evaluation, "studentId", classmate, "score", 12), 201);
        String teacherToken = jwtTokenProvider.generateTokenFromUsername(teacherEmail);
        for (String s : List.of(student, classmate)) {
            send(post("/api/attendance"), teacherToken, Map.of("date", "2026-12-08", "classId", clazz, "studentId", s, "status", "PRESENT"), 201);
        }

        // A student with attendance and a grade: deleted with those records; the parent stays.
        send(delete("/api/students/" + student), admin, null, 204);
        assertTrue(studentRepository.findById(student).isEmpty());
        assertEquals(0, attendanceRecordRepository.findByStudentId(student).size());
        assertEquals(0, studentGradeRepository.findByStudentId(student).size());
        send(get("/api/parents/" + parent), admin, null, 200);

        // A class that still has a student, a timetable, an evaluation and attendance.
        send(delete("/api/classes/" + clazz), admin, null, 204);
        assertNull(studentRepository.findById(classmate).orElseThrow().getClassItem());

        // A course and a subject that were in use.
        send(delete("/api/courses/" + course), admin, null, 204);
        send(delete("/api/matieres/" + subject), admin, null, 204);
    }
}
