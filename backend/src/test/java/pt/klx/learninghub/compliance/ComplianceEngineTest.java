package pt.klx.learninghub.compliance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import pt.klx.learninghub.config.ConfigService.Settings;
import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Course;
import pt.klx.learninghub.shared.model.Model.Employee;

import static org.junit.jupiter.api.Assertions.*;
import static pt.klx.learninghub.compliance.ComplianceEngine.*;

class ComplianceEngineTest {

    static final LocalDate REF = LocalDate.of(2026, 12, 10);
    static final Settings CFG = new Settings(REF, REF.minusDays(365), REF, new BigDecimal("20"), 15, 30, 60, 90,
        "ifcam.example.com", "I9", "PT", "I9000035");

    static Employee emp(long id) {
        return new Employee(id, "K" + id, "Test Person " + id, "External", null, "E" + id,
            "KLX", "LCL", "LCL", null, null, "test" + id + "@example.invalid", null, null,
            "Dev", null, "Developer", null, null, null, LocalDate.of(2020, 1, 1), null, null,
            true, "M", null, 1);
    }

    static Course course(String id, BigDecimal hours) {
        return new Course(id, "IFCAM", id, "Test Course " + id, null, "MANDATORY", hours, BigDecimal.ZERO, true, null);
    }

    static Activity completed(long empId, String courseId, LocalDate when) {
        return new Activity(1, "IFCAM", empId, "RESOLVED", null, courseId, courseId, courseId,
            null, null, when, true, BigDecimal.ONE, new BigDecimal("2"), null, when, null, "test.csv", 1);
    }

    static Activity inProgress(long empId, String courseId) {
        return new Activity(2, "IFCAM", empId, "RESOLVED", null, courseId, courseId, courseId,
            null, null, null, false, new BigDecimal("0.5"), null, null, REF, null, "test.csv", 2);
    }

    // ---- deadlineState ----

    @Test void overdue_is_non_compliant() {
        assertEquals(NON_COMPLIANT, deadlineState(-1L, 15));
    }

    @Test void on_target_date_is_at_risk() {
        assertEquals(AT_RISK, deadlineState(0L, 15));
    }

    @Test void inside_window_is_at_risk() {
        assertEquals(AT_RISK, deadlineState(15L, 15));
    }

    @Test void outside_window_is_compliant() {
        assertEquals(COMPLIANT, deadlineState(16L, 15));
    }

    @Test void null_days_is_compliant() {
        assertEquals(COMPLIANT, deadlineState(null, 15));
    }

    // ---- windowFor ----

    @Test void short_course_gets_short_window() {
        assertEquals(15, windowFor(new BigDecimal("20"), CFG));
    }

    @Test void long_course_gets_long_window() {
        assertEquals(30, windowFor(new BigDecimal("20.01"), CFG));
    }

    @Test void null_duration_gets_short_window() {
        assertEquals(15, windowFor(null, CFG));
    }

    // ---- employeeStatus (precedence) ----

    @Test void nc_takes_precedence() {
        List<Obligation> obls = List.of(
            obligation(COMPLIANT), obligation(AT_RISK), obligation(NON_COMPLIANT));
        assertEquals(NON_COMPLIANT, employeeStatus(obls, true));
    }

    @Test void at_risk_over_compliant() {
        List<Obligation> obls = List.of(obligation(COMPLIANT), obligation(AT_RISK));
        assertEquals(AT_RISK, employeeStatus(obls, true));
    }

    @Test void all_compliant() {
        assertEquals(COMPLIANT, employeeStatus(List.of(obligation(COMPLIANT)), true));
    }

    @Test void no_obligations_is_not_applicable() {
        assertEquals(NOT_APPLICABLE, employeeStatus(List.of(), true));
    }

    @Test void unknown_eligibility_is_unresolved() {
        assertEquals(UNRESOLVED, employeeStatus(List.of(obligation(AT_RISK)), false));
    }

    // ---- trainingObligation ----

    @Test void completed_training_is_compliant() {
        Employee e = emp(1);
        Course c = course("C1", new BigDecimal("10"));
        List<Activity> acts = List.of(completed(1, "C1", REF.minusDays(5)));
        Obligation o = trainingObligation(e, c, REF.plusDays(30), "PIFOR", List.of("PIFOR"), acts, CFG);
        assertEquals(COMPLIANT, o.state());
        assertEquals(TS_COMPLETED, o.trainingStatus());
        assertFalse(o.evidenceIds().isEmpty());
    }

    @Test void overdue_incomplete_training_is_nc() {
        Employee e = emp(2);
        Course c = course("C2", new BigDecimal("10"));
        Obligation o = trainingObligation(e, c, REF.minusDays(1), "PIFOR", List.of("PIFOR"), List.of(), CFG);
        assertEquals(NON_COMPLIANT, o.state());
        assertEquals(TS_NOT_COMPLETED, o.trainingStatus());
    }

    @Test void in_progress_training_status() {
        Employee e = emp(3);
        Course c = course("C3", new BigDecimal("10"));
        List<Activity> acts = List.of(inProgress(3, "C3"));
        Obligation o = trainingObligation(e, c, REF.plusDays(100), "PIFOR", List.of("PIFOR"), acts, CFG);
        assertEquals(COMPLIANT, o.state());
        assertEquals(TS_IN_PROGRESS, o.trainingStatus());
    }

    // ---- helpers ----

    static Obligation obligation(String state) {
        return new Obligation("T:1:C1", 1, "TRAINING", "C1", null, List.of("PIFOR"),
            REF, null, TS_NOT_STARTED, state, 15, 0L, null, List.of(), "PIFOR");
    }
}
