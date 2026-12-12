package pt.klx.learninghub.org;

import java.util.Set;

import org.springframework.stereotype.Component;

import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.security.CurrentUser;

/**
 * Server-side data scope (ADR-04, FD §2.15). Never derived from request parameters:
 * Employee = self; Manager = current direct reports in the HR hierarchy; Training = everyone;
 * Finance = no learning records (only paid approvals, handled by the request module).
 */
@Component
public class ScopeResolver {

    public record Scope(boolean all, Set<Long> employeeIds) {

        public boolean contains(long id) {
            return all || employeeIds.contains(id);
        }
    }

    public Scope peopleScope(CurrentUser u, Snapshot s) {
        return switch (u.role()) {
            case EMPLOYEE -> new Scope(false, Set.of(u.employeeId()));
            case MANAGER -> new Scope(false, s.directReportsOf(u.employeeId()));
            case TRAINING -> new Scope(true, Set.of());
            case FINANCE -> new Scope(false, Set.of());
        };
    }

    /** Throws 403 when the employee is outside the caller's scope (same answer whether or not it exists). */
    public void requireInScope(CurrentUser u, Snapshot s, long employeeId) {
        if (!peopleScope(u, s).contains(employeeId) || !s.employees.containsKey(employeeId)) {
            throw ApiException.forbidden();
        }
    }
}
