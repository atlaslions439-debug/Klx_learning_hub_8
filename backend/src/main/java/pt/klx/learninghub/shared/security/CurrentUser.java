package pt.klx.learninghub.shared.security;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import pt.klx.learninghub.shared.api.ApiException;

/**
 * Identity of the caller, taken only from the verified token: never from request parameters.
 *
 * @param employeeId the signed-in person
 * @param email      their current e-mail (display and audit)
 * @param role       the single role selected for this session
 */
public record CurrentUser(long employeeId, String email, AppRole role) {

    public static CurrentUser get() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
            Jwt jwt = token.getToken();
            Object emp = jwt.getClaim("emp");
            long id = emp instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(emp));
            return new CurrentUser(id, jwt.getClaimAsString("email"), AppRole.valueOf(jwt.getClaimAsString("role")));
        }
        throw ApiException.forbidden();
    }

    public boolean is(AppRole r) {
        return role == r;
    }

    public void require(AppRole... allowed) {
        for (AppRole r : allowed) {
            if (role == r) {
                return;
            }
        }
        throw ApiException.forbidden();
    }

    /** Audit actor label: e-mail plus role, e.g. "x@example.invalid (TRAINING)". */
    public String actor() {
        return email;
    }
}
