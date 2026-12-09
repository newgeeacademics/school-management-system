package com.classroom.backend;

import com.classroom.backend.model.Room;
import com.classroom.backend.repository.RoomRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Courses, rooms, timetable slots, events and canteen menus belong to one school. */
@SpringBootTest
@AutoConfigureMockMvc
class TimetableSchoolScopeTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RoomRepository roomRepository;

    private JsonNode send(MockHttpServletRequestBuilder request, String token, Object body, int expected) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        String response = mockMvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return response.isEmpty() ? null : objectMapper.readTree(response);
    }

    private String registerSchool(String name) throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 8);
        return send(post("/api/auth/register-school"), null, Map.of(
                "name", "Directeur", "email", "dir." + u + "@example.com", "password", "secret123",
                "school", Map.of("name", name + " " + u, "type", "LYCEE")), 201).get("token").asText();
    }

    private Set<String> ids(String path, String token) throws Exception {
        Set<String> ids = new HashSet<>();
        send(get(path), token, null, 200).forEach(node -> ids.add(node.get("id").asText()));
        return ids;
    }

    @Test
    void schoolsOnlySeeAndDeleteTheirOwnItems() throws Exception {
        String a = registerSchool("Lycée A");
        String b = registerSchool("Lycée B");

        String clazz = send(post("/api/classes"), a, Map.of("name", "6e A", "level", "Collège - 6ème", "studentsCount", 30), 201).get("id").asText();
        String course = send(post("/api/courses"), a, Map.of("name", "Histoire", "level", "Collège"), 201).get("id").asText();
        Map<String, String> items = Map.of(
                "/api/courses", course,
                "/api/rooms", send(post("/api/rooms"), a, Map.of("name", "Salle A1", "type", "Salle de classe", "capacity", 30), 201).get("id").asText(),
                "/api/schedule", send(post("/api/schedule"), a, Map.of("classId", clazz, "courseId", course, "day", "Lundi", "time", "8h00 – 9h00", "room", "Salle A1"), 201).get("id").asText(),
                "/api/calendar", send(post("/api/calendar"), a, Map.of("label", "Kermesse", "date", "2026-12-19", "type", "REUNION"), 201).get("id").asText(),
                "/api/canteen", send(post("/api/canteen"), a, Map.of("day", "Lundi", "mealType", "DEJEUNER", "dish", "Garba"), 201).get("id").asText());

        for (Map.Entry<String, String> item : items.entrySet()) {
            String path = item.getKey();
            String id = item.getValue();
            assertTrue(ids(path, a).contains(id), path + " visible to its school");
            assertFalse(ids(path, b).contains(id), path + " hidden from another school");
            send(get(path + "/" + id), b, null, 404);
            send(delete(path + "/" + id), b, null, 404);
            assertTrue(ids(path, a).contains(id), path + " survives another school's delete");
        }

        // School B cannot timetable school A's class.
        send(post("/api/schedule"), b, Map.of("classId", clazz, "day", "Mardi", "time", "8h00 – 9h00"), 404);

        // Each school deletes its own items (slot first: deleting the course would take it along).
        for (String path : new String[] {"/api/schedule", "/api/courses", "/api/rooms", "/api/calendar", "/api/canteen"}) {
            send(delete(path + "/" + items.get(path)), a, null, 204);
            assertFalse(ids(path, a).contains(items.get(path)), path + " deleted");
        }
    }

    @Test
    void legacyItemsWithoutSchoolAreSharedAndReadOnly() throws Exception {
        String a = registerSchool("Lycée C");
        String legacy = roomRepository.save(Room.builder().name("Préau").type("Salle polyvalente").capacity(80).build()).getId();

        assertTrue(ids("/api/rooms", a).contains(legacy));
        send(put("/api/rooms/" + legacy), a, Map.of("name", "Préau 2", "type", "Salle polyvalente", "capacity", 80), 403);
        send(delete("/api/rooms/" + legacy), a, null, 403);
        assertTrue(roomRepository.findById(legacy).isPresent());
        roomRepository.deleteById(legacy);
    }
}
