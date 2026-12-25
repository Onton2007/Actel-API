package com.defenders.org.api.service;

import com.defenders.org.api.domain.OnboardingModels.Employee;
import com.defenders.org.api.domain.OnboardingModels.Principal;
import com.defenders.org.api.domain.OnboardingModels.StatusOption;
import com.defenders.org.api.domain.OnboardingModels.Task;
import com.defenders.org.api.domain.OnboardingModels.ViewConfig;
import com.defenders.org.api.domain.OnboardingModels.Warning;
import com.defenders.org.api.domain.OnboardingModels.WarningRequest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Servicio de onboarding respaldado por PostgreSQL (esquema onboarding_dam2.sql). */
@Service
public class OnboardingService {
    public static final Map<String, String> STATUSES = Map.of(
            "not_started", "No realizado",
            "in_progress", "En curso",
            "needs_review", "Requiere verificación",
            "verified", "Verificado");

    private static final String TASK_SELECT = """
            SELECT t.id::text AS id,
                   o.user_id::text AS employee_id,
                   COALESCE(op.name, 'Onboarding') AS group_name,
                   t.name,
                   t.description,
                   COALESCE(ats.frontend_status,
                       CASE t.status::text
                           WHEN 'done' THEN 'verified'
                           WHEN 'in_review' THEN 'needs_review'
                           ELSE 'not_started' END) AS status,
                   t.deadline_date::text AS due_date
            FROM onboarding_tasks t
            JOIN onboardings o ON o.id = t.onboarding_id
            LEFT JOIN onboarding_plans op ON op.id = o.plan_id
            LEFT JOIN actel_task_states ats ON ats.task_id = t.id
            """;

    private static final String WARNING_SELECT = """
            SELECT wl.id::text AS id,
                   wl.employee_id::text AS employee_id,
                   wl.warning_name AS title,
                   wl.text AS message,
                   CASE WHEN ow.warning_day > 0 THEN 'urgent' ELSE 'info' END AS severity,
                   'Sistema' AS created_by,
                   wl.created_at
            FROM warning_log wl
            LEFT JOIN onboarding_warnings ow ON ow.id = wl.warning_id
            WHERE wl.resolved_at IS NULL
            UNION ALL
            SELECT mw.id::text AS id,
                   mw.employee_id::text AS employee_id,
                   mw.title,
                   mw.message,
                   mw.severity,
                   mw.created_by,
                   mw.created_at
            FROM actel_mentor_warnings mw
            """;

    private final JdbcTemplate jdbc;

    public OnboardingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<StatusOption> getStatuses() {
        return STATUSES.entrySet().stream()
                .map(entry -> new StatusOption(entry.getKey(), entry.getValue()))
                .toList();
    }

    public List<Employee> getEmployees(Principal principal, String mentorIdFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT u.id::text AS id,
                       u.first_name || ' ' || u.last_name AS name,
                       COALESCE(jr.name || ' en ' || wp.name, 'Sin puesto') AS department,
                       COALESCE(m.first_name || ' ' || m.last_name, 'Sin mentor') AS mentor,
                       o.manager_id::text AS mentor_id,
                       u.national_id AS document_id
                FROM onboardings o
                JOIN users u ON u.id = o.user_id
                LEFT JOIN job_positions jp ON jp.id = u.job_position_id
                LEFT JOIN job_roles jr ON jr.id = jp.role_id
                LEFT JOIN workplaces wp ON wp.id = jp.workplace_id
                LEFT JOIN mentors m ON m.id = o.mentor_id
                WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();

        switch (principal.role()) {
            case "admin" -> {
                if (notBlank(mentorIdFilter)) {
                    sql.append(" AND o.manager_id = CAST(? AS uuid)");
                    args.add(mentorIdFilter);
                }
            }
            case "mentor" -> {
                if (notBlank(mentorIdFilter) && !mentorIdFilter.strip().equals(principal.mentorId())) {
                    throw forbidden("No puedes consultar empleados de otro mentor.");
                }
                sql.append(" AND o.manager_id = CAST(? AS uuid)");
                args.add(principal.mentorId());
            }
            case "employee" -> {
                if (notBlank(mentorIdFilter)) {
                    throw forbidden("No puedes consultar empleados por mentor.");
                }
                sql.append(" AND u.id = CAST(? AS uuid)");
                args.add(principal.userId());
            }
            default -> throw forbidden("Rol no autorizado.");
        }
        sql.append(" ORDER BY u.id");

        return jdbc.query(sql.toString(), (rs, rowNum) -> new Employee(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("department"),
                rs.getString("mentor"),
                rs.getString("mentor_id"),
                rs.getString("document_id")), args.toArray());
    }

    public List<Task> getTasks(Principal principal, String employeeId) {
        Set<String> allowed = allowedEmployeeIds(principal, employeeId);
        String sql = TASK_SELECT;
        List<Object> args = new ArrayList<>();
        if (allowed != null) {
            if (allowed.isEmpty()) return List.of();
            sql += " WHERE o.user_id::text IN (" + placeholders(allowed.size()) + ")";
            args.addAll(allowed);
        }
        sql += " ORDER BY t.deadline_date, t.sort_order, t.id";
        return jdbc.query(sql, (rs, rowNum) -> readTask(rs), args.toArray());
    }

    public List<Warning> getWarnings(Principal principal, String employeeId) {
        Set<String> allowed = allowedEmployeeIds(principal, employeeId);
        String sql = "SELECT * FROM (" + WARNING_SELECT + ") AS all_warnings";
        List<Object> args = new ArrayList<>();
        if (allowed != null) {
            if (allowed.isEmpty()) return List.of();
            sql += " WHERE employee_id IN (" + placeholders(allowed.size()) + ")";
            args.addAll(allowed);
        }
        sql += " ORDER BY created_at DESC, id";
        return jdbc.query(sql, (rs, rowNum) -> new Warning(
                rs.getString("id"),
                rs.getString("employee_id"),
                rs.getString("title"),
                rs.getString("message"),
                "urgent".equals(rs.getString("severity")) ? "urgent" : "info",
                rs.getString("created_by")), args.toArray());
    }

    public Task updateTaskStatus(Principal principal, String taskId, String status) {
        if (!"admin".equals(principal.role())) {
            throw forbidden("Solo la administración puede cambiar el estado de las actividades.");
        }
        if (!STATUSES.containsKey(status)) {
            throw badRequest("Estado de actividad no válido.");
        }
        requireUuid(taskId);
        if (!taskExists(taskId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la actividad.");
        }

        String completedExpr;
        String completedByExpr;
        String verifiedExpr;
        String verifiedByExpr;
        String eventType;
        switch (status) {
            case "verified" -> {
                completedExpr = "COALESCE(completed_at, now())";
                completedByExpr = "COALESCE(completed_by, CAST(? AS uuid))";
                verifiedExpr = "COALESCE(verified_at, now())";
                verifiedByExpr = "CAST(? AS uuid)";
                eventType = "verified";
            }
            case "needs_review" -> {
                completedExpr = "COALESCE(completed_at, now())";
                completedByExpr = "COALESCE(completed_by, CAST(? AS uuid))";
                verifiedExpr = "NULL";
                verifiedByExpr = "NULL";
                eventType = "completed";
            }
            default -> {
                completedExpr = "NULL";
                completedByExpr = "NULL";
                verifiedExpr = "NULL";
                verifiedByExpr = "NULL";
                eventType = "not_started".equals(status) ? "uncompleted" : "reopened";
            }
        }

        List<Object> args = new ArrayList<>();
        if ("verified".equals(status) || "needs_review".equals(status)) args.add(principal.userId());
        if ("verified".equals(status)) args.add(principal.userId());
        args.add(taskId);
        String updateSql = "UPDATE onboarding_tasks SET "
                + "completed_at = " + completedExpr + ", "
                + "completed_by = " + completedByExpr + ", "
                + "verified_at = " + verifiedExpr + ", "
                + "verified_by = " + verifiedByExpr + " "
                + "WHERE id = CAST(? AS uuid)";
        jdbc.update(updateSql, args.toArray());

        jdbc.update("""
                INSERT INTO actel_task_states (task_id, frontend_status, updated_at)
                VALUES (CAST(? AS uuid), ?, now())
                ON CONFLICT (task_id) DO UPDATE
                SET frontend_status = EXCLUDED.frontend_status, updated_at = now()
                """, taskId, status);

        jdbc.update("""
                INSERT INTO task_events (id, task_id, actor_id, event_type, payload, created_at)
                VALUES (CAST(? AS uuid), CAST(? AS uuid), CAST(? AS uuid), ?::task_event_type, ?::jsonb, now())
                """, UUID.randomUUID().toString(), taskId, principal.userId(), eventType,
                "{\"frontendStatus\":\"" + status + "\"}");

        return findTask(taskId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la actividad."));
    }

    public Warning createWarning(Principal principal, WarningRequest request) {
        if (!"mentor".equals(principal.role())) {
            throw forbidden("Solo los mentores pueden publicar avisos.");
        }
        if (request == null || isBlank(request.employeeId())
                || isBlank(request.title()) || isBlank(request.message())) {
            throw badRequest("Empleado, título y mensaje son obligatorios.");
        }
        requireUuid(request.employeeId());
        if (!assignedEmployeeIds(principal).contains(request.employeeId().strip())) {
            throw forbidden("Solo puedes publicar avisos para tus empleados asignados.");
        }
        String title = request.title().strip();
        String message = request.message().strip();
        if (title.length() > 100 || message.length() > 500) {
            throw badRequest("El título o mensaje supera la longitud permitida.");
        }
        String severity = isBlank(request.severity()) ? "info" : request.severity().strip();
        if (!List.of("info", "urgent").contains(severity)) {
            throw badRequest("La prioridad no es válida.");
        }

        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO actel_mentor_warnings (id, employee_id, title, message, severity, created_by)
                VALUES (CAST(? AS uuid), CAST(? AS uuid), ?, ?, ?, ?)
                """, id, request.employeeId().strip(), title, message, severity, principal.name());
        return new Warning(id, request.employeeId().strip(), title, message, severity, principal.name());
    }

    public void deleteWarning(Principal principal, String warningId) {
        if (!"mentor".equals(principal.role())) {
            throw forbidden("Solo los mentores pueden eliminar avisos.");
        }
        try {
            UUID.fromString(warningId);
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el aviso.");
        }
        Set<String> assigned = assignedEmployeeIds(principal);

        String manualEmployee = jdbc.query(
                "SELECT employee_id::text FROM actel_mentor_warnings WHERE id = CAST(? AS uuid)",
                (rs, rowNum) -> rs.getString(1), warningId).stream().findFirst().orElse(null);
        if (manualEmployee != null) {
            if (!assigned.contains(manualEmployee)) {
                throw forbidden("No puedes gestionar avisos de empleados no asignados.");
            }
            jdbc.update("DELETE FROM actel_mentor_warnings WHERE id = CAST(? AS uuid)", warningId);
            return;
        }

        String logEmployee = jdbc.query(
                "SELECT employee_id::text FROM warning_log WHERE id = CAST(? AS uuid) AND resolved_at IS NULL",
                (rs, rowNum) -> rs.getString(1), warningId).stream().findFirst().orElse(null);
        if (logEmployee != null) {
            if (!assigned.contains(logEmployee)) {
                throw forbidden("No puedes gestionar avisos de empleados no asignados.");
            }
            jdbc.update("""
                    UPDATE warning_log
                    SET resolved_at = now(), resolved_by = CAST(? AS uuid)
                    WHERE id = CAST(? AS uuid) AND resolved_at IS NULL
                    """, principal.userId(), warningId);
            return;
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el aviso.");
    }

    public ViewConfig getViewConfig() {
        return jdbc.query(
                "SELECT welcome_text, theme, show_warnings FROM actel_view_config WHERE id = 1",
                (rs, rowNum) -> new ViewConfig(
                        rs.getString("welcome_text"),
                        rs.getString("theme"),
                        rs.getBoolean("show_warnings")))
                .stream().findFirst().orElseGet(() ->
                        new ViewConfig("Un buen comienzo se construye paso a paso.", "red", true));
    }

    public ViewConfig updateViewConfig(ViewConfig update) {
        if (update == null || isBlank(update.welcomeText())) {
            throw badRequest("El texto de bienvenida es obligatorio.");
        }
        String welcomeText = update.welcomeText().strip();
        if (welcomeText.length() > 180) {
            throw badRequest("El texto de bienvenida supera los 180 caracteres.");
        }
        if (!List.of("red", "green", "teal").contains(update.theme())) {
            throw badRequest("El tema indicado no es válido.");
        }
        jdbc.update("""
                UPDATE actel_view_config
                SET welcome_text = ?, theme = ?, show_warnings = ?, updated_at = now()
                WHERE id = 1
                """, welcomeText, update.theme(), update.showWarnings());
        return new ViewConfig(welcomeText, update.theme(), update.showWarnings());
    }

    private Set<String> allowedEmployeeIds(Principal principal, String employeeId) {
        // null = sin filtro explicito; devuelve todos los permitidos para el rol.
        Set<String> assigned = switch (principal.role()) {
            case "admin" -> null;
            case "mentor" -> assignedEmployeeIds(principal);
            case "employee" -> Set.of(principal.userId());
            default -> throw forbidden("Rol no autorizado.");
        };
        if (!notBlank(employeeId)) return assigned;
        String requested = employeeId.strip();
        requireUuid(requested);
        if (assigned != null && !assigned.contains(requested)) {
            throw forbidden("No tienes acceso a los datos de este empleado.");
        }
        return Set.of(requested);
    }

    private Set<String> assignedEmployeeIds(Principal principal) {
        return new LinkedHashSet<>(jdbc.query(
                "SELECT user_id::text FROM onboardings WHERE manager_id = CAST(? AS uuid)",
                (rs, rowNum) -> rs.getString(1), principal.mentorId()));
    }

    private boolean taskExists(String taskId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM onboarding_tasks WHERE id = CAST(? AS uuid))",
                Boolean.class, taskId));
    }

    private java.util.Optional<Task> findTask(String taskId) {
        return jdbc.query(TASK_SELECT + " WHERE t.id = CAST(? AS uuid)",
                (rs, rowNum) -> readTask(rs), taskId).stream().findFirst();
    }

    private static Task readTask(ResultSet rs) throws SQLException {
        return new Task(
                rs.getString("id"),
                rs.getString("employee_id"),
                rs.getString("group_name"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getString("due_date"));
    }

    private static String placeholders(int count) {
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }

    private static void requireUuid(String value) {
        try {
            UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException error) {
            throw badRequest("Identificador no válido.");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean notBlank(String value) {
        return !isBlank(value);
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException forbidden(String message) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }
}
