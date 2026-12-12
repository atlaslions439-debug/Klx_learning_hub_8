package pt.klx.learninghub.shared.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Immutable read-model records shared by the deterministic calculators. */
public final class Model {

    private Model() {
    }

    public record Employee(long id, String personKey, String fullName, String employeeType, String internalCode,
                           String externalCode, String organization, String businessUnit, String primaryBu,
                           String otherBu, String team, String email, String emailKlx, String clientEmail,
                           String profile, String role, String jobTitle, String managerName, String managerEmail,
                           Long managerId, LocalDate entryDate, LocalDate internalizationDate, LocalDate leaveDate,
                           boolean activeFlag, String gender, LocalDate dateOfBirth, int sourceRow) {

        /** FD §3.3: Is Active, entry not after the reference date, leave absent or after it. */
        public boolean isActive(LocalDate ref) {
            return activeFlag && (entryDate == null || !entryDate.isAfter(ref))
                && (leaveDate == null || leaveDate.isAfter(ref));
        }

        public boolean internal() {
            return "Internal".equalsIgnoreCase(employeeType);
        }

        /** IFCAM / PIFOR category. */
        public String category() {
            return internal() ? "KLx_Int" : "KLx_Ext";
        }

        public String currentEmail() {
            if (emailKlx != null) {
                return emailKlx;
            }
            return email != null ? email : clientEmail;
        }

        public String code() {
            if (internal() && internalCode != null) {
                return internalCode;
            }
            return externalCode != null ? externalCode : internalCode;
        }
    }

    public record Course(String courseId, String provider, String providerContentId, String title, String description,
                         String category, BigDecimal durationHours, BigDecimal costEur, boolean active,
                         String externalUrl) {
    }

    public record Activity(long id, String provider, Long employeeId, String identityStatus, String sourceEmail,
                           String contentId, String contentName, String courseId, LocalDate registrationStart,
                           LocalDate registrationEnd, LocalDate completionDate, boolean completed, BigDecimal progress,
                           BigDecimal hours, BigDecimal estimatedHours, LocalDate activityDate, String requestId,
                           String sourceFile, int sourceRow) {

        /** Distinct-course identity: provider + provider content identity (FD §3.7). */
        public String contentKey() {
            if ("Supplementary".equals(provider)) {
                // Stored as "<original provider>|<provider content id>" at import.
                return contentId != null ? contentId : "Course|" + courseId;
            }
            return provider + "|" + (contentId != null ? contentId : courseId);
        }
    }

    public record Assignment(long id, String sourceId, long employeeId, String courseId, String type, String status,
                             LocalDate assignedDate, LocalDate targetDate, String assignedBy, String assignedByRole) {
    }

    public record Certification(String id, long employeeId, String name, String issuer, LocalDate obtainedDate,
                                LocalDate expiryDate, boolean roleRelevant, String validationState,
                                LocalDate validatedAt, String evidenceReference, BigDecimal costEur,
                                String replacesId) {
    }

    public record Decision(String requestId, int sequence, String role, String decision, LocalDate decisionDate,
                           String actor) {
    }

    public record Request(String id, long employeeId, String courseId, String certificationId, LocalDate requestDate,
                          BigDecimal costEur, BigDecimal durationHours, String justification, String costCentre,
                          String seededState, List<Decision> decisions) {

        public boolean paid() {
            return costEur != null && costEur.signum() > 0;
        }
    }

    public record PiforMapping(String code, String courseId, int initialDeadlineDays) {
    }

    public record PiforRule(int priority, String category, String primaryBu, String roleRegex, String targetGroup) {
    }

    public record PathModule(String pathId, String pathName, String moduleId, String courseId, boolean mandatory,
                             int sequence) {
    }

    public record PathAssignment(String id, long employeeId, String pathId, LocalDate assignedDate,
                                 LocalDate targetDate) {
    }

    public record PlatformAccess(String id, Long employeeId, String sourceEmail, String provider, String state,
                                 LocalDate renewalDate) {
    }
}
