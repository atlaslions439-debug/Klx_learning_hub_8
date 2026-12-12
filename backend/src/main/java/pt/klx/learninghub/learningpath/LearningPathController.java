package pt.klx.learninghub.learningpath;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Model.PathAssignment;
import pt.klx.learninghub.shared.model.Model.PathModule;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

/** Learning paths and module progress (FD §2.17, AT17). */
@RestController
@RequestMapping("/api/v1/paths")
public class LearningPathController {

    public record PathDefinition(String pathId, String pathName, List<PathModule> modules, int mandatoryModules,
                                 long assignedPeople) {
    }

    public record AssignedProgress(PathAssignment assignment, String employeeName, PathProgress.Result progress) {
    }

    public record NewPath(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{2,20}") String pathId,
                          @NotBlank @Size(max = 200) String pathName) {
    }

    public record NewModule(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,20}") String moduleId,
                            @NotBlank String courseId, @NotNull Boolean mandatory, @NotNull Integer sequence) {
    }

    public record NewAssignment(@NotNull Long employeeId, LocalDate targetDate) {
    }

    private final JdbcTemplate jdbc;
    private final SnapshotService snapshots;
    private final ScopeResolver scope;
    private final ConfigService config;
    private final AuditService audit;
    private final DataVersion version;

    public LearningPathController(JdbcTemplate jdbc, SnapshotService snapshots, ScopeResolver scope,
                                  ConfigService config, AuditService audit, DataVersion version) {
        this.jdbc = jdbc;
        this.snapshots = snapshots;
        this.scope = scope;
        this.config = config;
        this.audit = audit;
        this.version = version;
    }

    @GetMapping
    public List<PathDefinition> paths() {
        CurrentUser.get().require(AppRole.TRAINING, AppRole.MANAGER, AppRole.EMPLOYEE);
        Snapshot s = snapshots.get();
        Map<String, String> names = new LinkedHashMap<>();
        jdbc.query("SELECT path_id, path_name FROM learning_path ORDER BY path_id", rs -> {
            names.put(rs.getString(1), rs.getString(2));
        });
        List<PathDefinition> out = new ArrayList<>();
        names.forEach((id, name) -> {
            List<PathModule> modules = s.pathModules.stream().filter(m -> m.pathId().equals(id)).toList();
            out.add(new PathDefinition(id, name, modules, (int) modules.stream().filter(PathModule::mandatory).count(),
                s.pathAssignments.stream().filter(a -> a.pathId().equals(id)).count()));
        });
        return out;
    }

    /** Progress of every assignment the caller may see (self, direct reports, or all for Training). */
    @GetMapping("/{pathId}/progress")
    public List<AssignedProgress> progress(@PathVariable String pathId) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING, AppRole.MANAGER, AppRole.EMPLOYEE);
        Snapshot s = snapshots.get();
        ScopeResolver.Scope sc = scope.peopleScope(u, s);
        LocalDate ref = config.settings().referenceDate();
        List<PathModule> modules = s.pathModules.stream().filter(m -> m.pathId().equals(pathId)).toList();
        return s.pathAssignments.stream()
            .filter(a -> a.pathId().equals(pathId) && sc.contains(a.employeeId()))
            .map(a -> new AssignedProgress(a, s.employees.get(a.employeeId()).fullName(),
                PathProgress.calculate(pathId, a.employeeId(), modules,
                    s.activitiesByEmployee.getOrDefault(a.employeeId(), List.of()), ref)))
            .toList();
    }

    @PostMapping
    @Transactional
    public PathDefinition create(@Valid @RequestBody NewPath p) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        if (!jdbc.queryForList("SELECT 1 FROM learning_path WHERE path_id = ?", Integer.class, p.pathId()).isEmpty()) {
            throw ApiException.conflict("path.exists", "A path with this identifier already exists");
        }
        jdbc.update("INSERT INTO learning_path (path_id, path_name) VALUES (?,?)", p.pathId(), p.pathName().trim());
        audit.record(u.actor(), u.role().name(), "PATH_CREATED", "learning_path", p.pathId(), null, null, p);
        version.bump();
        return new PathDefinition(p.pathId(), p.pathName().trim(), List.of(), 0, 0);
    }

    @PostMapping("/{pathId}/modules")
    @Transactional
    public Map<String, Object> addModule(@PathVariable String pathId, @Valid @RequestBody NewModule m) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        requirePath(pathId);
        if (jdbc.queryForList("SELECT 1 FROM course WHERE course_id = ?", Integer.class, m.courseId()).isEmpty()) {
            throw ApiException.notFound("Course");
        }
        if (!jdbc.queryForList("SELECT 1 FROM learning_path_module WHERE path_id = ? AND module_id = ?", Integer.class,
            pathId, m.moduleId()).isEmpty()) {
            throw ApiException.conflict("path.moduleExists", "This module already exists in the path");
        }
        jdbc.update("INSERT INTO learning_path_module (path_id, module_id, course_id, mandatory, sequence) VALUES (?,?,?,?,?)",
            pathId, m.moduleId(), m.courseId(), m.mandatory(), m.sequence());
        audit.record(u.actor(), u.role().name(), "PATH_MODULE_ADDED", "learning_path", pathId, null, null, m);
        version.bump();
        return Map.of("added", true);
    }

    @PostMapping("/{pathId}/assignments")
    @Transactional
    public Map<String, Object> assign(@PathVariable String pathId, @Valid @RequestBody NewAssignment a) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        requirePath(pathId);
        Snapshot s = snapshots.get();
        scope.requireInScope(u, s, a.employeeId());
        if (!s.employees.get(a.employeeId()).isActive(config.settings().referenceDate())) {
            throw ApiException.invalid("assignment.inactiveEmployee", "Only active employees can be assigned");
        }
        if (!jdbc.queryForList("SELECT 1 FROM learning_path_assignment WHERE path_id = ? AND employee_id = ?", Integer.class,
            pathId, a.employeeId()).isEmpty()) {
            throw ApiException.conflict("path.alreadyAssigned", "This person already has this path");
        }
        String id = "LPA-" + pathId + "-" + a.employeeId();
        jdbc.update("INSERT INTO learning_path_assignment (id, employee_id, path_id, assigned_date, target_date) VALUES (?,?,?,?,?)",
            id, a.employeeId(), pathId, config.settings().referenceDate(), a.targetDate());
        audit.record(u.actor(), u.role().name(), "PATH_ASSIGNED", "learning_path_assignment", id, a.employeeId(), null,
            Map.of("pathId", pathId));
        version.bump();
        return Map.of("id", id);
    }

    private void requirePath(String pathId) {
        if (jdbc.queryForList("SELECT 1 FROM learning_path WHERE path_id = ?", Integer.class, pathId).isEmpty()) {
            throw ApiException.notFound("Learning path");
        }
    }
}
