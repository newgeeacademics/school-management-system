package com.classroom.backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.classroom.backend.model.enums.SchoolType;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Keeps the schools table in line with SchoolType, and assigns legacy rows to a school.
 * <p>
 * Messages and announcements created before school scoping have no school_id.
 * When the database holds a single establishment they clearly belong to it; with several
 * establishments they stay unassigned (hidden) rather than being shown to every school.
 * Legacy subjects are backfilled the same way; with several establishments they stay shared
 * (visible to every school) because existing courses still point at them.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SchoolScopeMigration {

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;

    /** Hibernate does not refresh the enum CHECK constraint, so new SchoolType values would be rejected. */
    @EventListener(ApplicationReadyEvent.class)
    public void allowAllSchoolTypes() {
        if (!isPostgres()) {
            return;
        }
        try {
            String allowed = Arrays.stream(SchoolType.values())
                    .map(type -> "'" + type.name() + "'")
                    .collect(Collectors.joining(", "));
            jdbcTemplate.execute("ALTER TABLE schools DROP CONSTRAINT IF EXISTS schools_type_check");
            jdbcTemplate.execute("ALTER TABLE schools ADD CONSTRAINT schools_type_check CHECK (type IN (" + allowed + "))");
        } catch (Exception e) {
            log.warn("Could not refresh schools.type constraint: {}", e.getMessage());
        }
    }

    private boolean isPostgres() {
        try (Connection connection = dataSource.getConnection()) {
            return "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName());
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Subject names used to be unique across the whole platform, so a second school could not
     * create "Mathématiques". Names are now unique per school (checked in MatiereService).
     */
    @EventListener(ApplicationReadyEvent.class)
    public void dropPlatformWideSubjectNameUnique() {
        if (!isPostgres()) {
            return;
        }
        try {
            List<String> constraints = jdbcTemplate.queryForList(
                    "SELECT tc.constraint_name FROM information_schema.table_constraints tc "
                            + "JOIN information_schema.constraint_column_usage ccu "
                            + "ON tc.constraint_name = ccu.constraint_name AND tc.table_name = ccu.table_name "
                            + "WHERE tc.table_name = 'matieres' AND tc.constraint_type = 'UNIQUE' "
                            + "AND ccu.column_name = 'name'",
                    String.class);
            for (String constraint : constraints) {
                jdbcTemplate.execute("ALTER TABLE matieres DROP CONSTRAINT IF EXISTS \"" + constraint.replace("\"", "") + "\"");
                log.info("Dropped platform-wide unique constraint {} on matieres.name", constraint);
            }
        } catch (Exception e) {
            log.warn("Could not drop unique constraint on matieres.name: {}", e.getMessage());
        }
    }

    /**
     * Transport routes and drivers were not tied to a school. Existing rows get one from what
     * they are linked to: a driver from their login account, a route from its driver or students.
     * Rows with no clear link stay unassigned (hidden) unless the database holds a single school.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void backfillTransportSchoolIds() {
        try {
            int drivers = jdbcTemplate.update(
                    "UPDATE drivers SET school_id = (SELECT u.school_id FROM app_users u WHERE u.id = drivers.app_user_id) "
                            + "WHERE school_id IS NULL AND app_user_id IS NOT NULL");
            int byDriver = jdbcTemplate.update(
                    "UPDATE transport_routes SET school_id = (SELECT d.school_id FROM drivers d WHERE d.id = transport_routes.driver_id) "
                            + "WHERE school_id IS NULL AND driver_id IS NOT NULL");
            int byStudents = jdbcTemplate.update(
                    "UPDATE transport_routes SET school_id = (SELECT MIN(s.school_id) FROM transport_route_students rs "
                            + "JOIN students s ON s.id = rs.student_id WHERE rs.route_id = transport_routes.id) "
                            // Only when every student on the route belongs to the same school.
                            + "WHERE school_id IS NULL AND (SELECT COUNT(DISTINCT s.school_id) FROM transport_route_students rs "
                            + "JOIN students s ON s.id = rs.student_id WHERE rs.route_id = transport_routes.id) = 1");
            List<String> schoolIds = jdbcTemplate.queryForList("SELECT id FROM schools", String.class);
            if (schoolIds.size() == 1) {
                jdbcTemplate.update("UPDATE drivers SET school_id = ? WHERE school_id IS NULL", schoolIds.get(0));
                jdbcTemplate.update("UPDATE transport_routes SET school_id = ? WHERE school_id IS NULL", schoolIds.get(0));
            }
            if (drivers + byDriver + byStudents > 0) {
                log.info("Assigned a school to {} driver(s) and {} transport route(s)", drivers, byDriver + byStudents);
            }
        } catch (Exception e) {
            log.warn("Could not backfill school_id on drivers/transport routes: {}", e.getMessage());
        }
    }

    /**
     * Courses, rooms, calendar events and canteen menus were not tied to a school, so every school
     * saw (and could delete) the others'. A course takes its school from its subject or from the
     * classes it is timetabled for; anything else only when the database holds a single school.
     * Rows still unassigned stay shared and read-only (see SchoolContextService#assertEditable).
     */
    @EventListener(ApplicationReadyEvent.class)
    public void backfillTimetableSchoolIds() {
        try {
            int bySubject = jdbcTemplate.update(
                    "UPDATE courses SET school_id = (SELECT m.school_id FROM matieres m WHERE m.id = courses.matiere_id) "
                            + "WHERE school_id IS NULL AND matiere_id IS NOT NULL");
            int bySlots = jdbcTemplate.update(
                    "UPDATE courses SET school_id = (SELECT MIN(c.school_id) FROM schedule_items si "
                            + "JOIN classes c ON c.id = si.class_id WHERE si.course_id = courses.id) "
                            // Only when every class the course is timetabled for belongs to the same school.
                            + "WHERE school_id IS NULL AND (SELECT COUNT(DISTINCT c.school_id) FROM schedule_items si "
                            + "JOIN classes c ON c.id = si.class_id WHERE si.course_id = courses.id) = 1");
            List<String> schoolIds = jdbcTemplate.queryForList("SELECT id FROM schools", String.class);
            if (schoolIds.size() == 1) {
                for (String table : List.of("courses", "rooms", "calendar_events", "canteen_menu_items")) {
                    jdbcTemplate.update("UPDATE " + table + " SET school_id = ? WHERE school_id IS NULL", schoolIds.get(0));
                }
            }
            if (bySubject + bySlots > 0) {
                log.info("Assigned a school to {} course(s)", bySubject + bySlots);
            }
        } catch (Exception e) {
            log.warn("Could not backfill school_id on courses/rooms/events/menus: {}", e.getMessage());
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void backfillLegacySchoolIds() {
        try {
            List<String> schoolIds = jdbcTemplate.queryForList("SELECT id FROM schools", String.class);
            if (schoolIds.size() != 1) {
                return;
            }
            String schoolId = schoolIds.get(0);
            int messages = jdbcTemplate.update(
                    "UPDATE school_messages SET school_id = ? WHERE school_id IS NULL", schoolId);
            int announcements = jdbcTemplate.update(
                    "UPDATE announcements SET school_id = ? WHERE school_id IS NULL", schoolId);
            jdbcTemplate.update("UPDATE matieres SET school_id = ? WHERE school_id IS NULL", schoolId);
            if (messages + announcements > 0) {
                log.info("Assigned {} message(s) and {} announcement(s) to school {}", messages, announcements, schoolId);
            }
        } catch (Exception e) {
            log.warn("Could not backfill school_id on messages/announcements: {}", e.getMessage());
        }
    }
}
