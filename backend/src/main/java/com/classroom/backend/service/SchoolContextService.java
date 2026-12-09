package com.classroom.backend.service;

import com.classroom.backend.model.AppUser;
import com.classroom.backend.model.enums.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class SchoolContextService {

    private final AccountIdentifierService accountIdentifierService;

    /** School id of the logged-in establishment admin, if any. */
    public Optional<String> getCurrentSchoolId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return Optional.empty();
        }
        try {
            AppUser user = accountIdentifierService.requireByPrincipalName(auth.getName());
            if (user.getRole() == UserRole.ADMIN
                    && user.getSchoolId() != null
                    && !user.getSchoolId().isBlank()) {
                return Optional.of(user.getSchoolId());
            }
        } catch (Exception ignored) {
            // Unauthenticated or unknown principal — no school scope.
        }
        return Optional.empty();
    }

    /** School id of the logged-in user, whatever their role (admin, staff, teacher…). */
    public Optional<String> getCurrentUserSchoolId() {
        return getCurrentUser()
                .map(AppUser::getSchoolId)
                .filter(schoolId -> !schoolId.isBlank());
    }

    /** The logged-in user, if the request is authenticated. */
    public Optional<AppUser> getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(accountIdentifierService.requireByPrincipalName(auth.getName()));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    /** Required for dashboard mutations and listings scoped to one establishment. */
    public String requireCurrentSchoolId() {
        return getCurrentSchoolId().orElseThrow(() -> new IllegalStateException(
                "Aucun établissement associé à ce compte. Connectez-vous avec le compte administrateur de l'école."));
    }

    public <T> List<T> findAllForCurrentSchool(Function<String, List<T>> bySchoolId) {
        return bySchoolId.apply(requireCurrentSchoolId());
    }

    public void assertSchoolAccess(String entitySchoolId) {
        getCurrentSchoolId().ifPresent(schoolId -> {
            if (entitySchoolId == null || !entitySchoolId.equals(schoolId)) {
                throw new RuntimeException("Access denied for this school");
            }
        });
    }

    static final String NO_SCHOOL =
            "Aucun établissement associé à ce compte. Connectez-vous avec un compte de l'établissement.";
    static final String SHARED_RECORD =
            "Cet élément date d'avant la séparation par établissement et est partagé : il ne peut être ni modifié ni supprimé.";

    /**
     * Records the signed-in user can read: those of their school plus shared legacy ones (no school,
     * created before per-school scoping). An account without a school sees everything, as for subjects.
     */
    public <T> List<T> ownOrShared(Function<String, List<T>> bySchoolOrShared, Supplier<List<T>> all) {
        return getCurrentUserSchoolId().map(bySchoolOrShared).orElseGet(all);
    }

    /** Whether the signed-in user may read a record of this school (null = shared legacy record). */
    public boolean isVisible(String entitySchoolId) {
        if (entitySchoolId == null || entitySchoolId.isBlank()) {
            return true;
        }
        return getCurrentUserSchoolId().map(entitySchoolId::equals).orElse(true);
    }

    /** A record of another school reads as missing, so ids from elsewhere reveal nothing. */
    public void assertVisible(String entitySchoolId, String notFoundMessage) {
        if (!isVisible(entitySchoolId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, notFoundMessage);
        }
    }

    /** School of the signed-in user, required to create records. */
    public String requireUserSchoolId() {
        return getCurrentUserSchoolId()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, NO_SCHOOL));
    }

    /** Only records of the user's own school can be changed; shared legacy ones are read-only. */
    public void assertEditable(String entitySchoolId, String notFoundMessage) {
        String schoolId = requireUserSchoolId();
        if (entitySchoolId == null || entitySchoolId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, SHARED_RECORD);
        }
        if (!entitySchoolId.equals(schoolId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, notFoundMessage);
        }
    }

    /** Ensures two records belong to the same establishment (and to the logged-in admin's school). */
    public void assertSameSchool(String leftSchoolId, String rightSchoolId, String message) {
        if (leftSchoolId == null || leftSchoolId.isBlank()
                || rightSchoolId == null || rightSchoolId.isBlank()
                || !leftSchoolId.equals(rightSchoolId)) {
            throw new IllegalStateException(message);
        }
        assertSchoolAccess(leftSchoolId);
    }
}
