package pt.klx.learninghub.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import pt.klx.learninghub.shared.model.Model.Decision;
import pt.klx.learninghub.shared.model.Model.Request;

import static org.junit.jupiter.api.Assertions.*;

class RequestStateTest {

    static final LocalDate D = LocalDate.of(2026, 12, 10);

    static Decision approved(int seq, String role) {
        return new Decision("R1", seq, role, "APPROVED", D, role);
    }

    static Decision rejected(int seq, String role) {
        return new Decision("R1", seq, role, "REJECTED", D, role);
    }

    // ---- stages ----

    @Test void free_request_has_two_stages() {
        Request r = new Request("R1", 1, "C1", null, D, BigDecimal.ZERO, null, "test", null, null, List.of());
        assertEquals(List.of("MANAGER", "TRAINING"), RequestState.stages(r));
    }

    @Test void paid_request_has_three_stages() {
        Request r = new Request("R1", 1, "C1", null, D, new BigDecimal("100"), null, "test", null, null, List.of());
        assertEquals(List.of("MANAGER", "TRAINING", "FINANCE"), RequestState.stages(r));
    }

    // ---- derive ----

    @Test void no_decisions_is_pending_manager() {
        Request r = new Request("R1", 1, "C1", null, D, BigDecimal.ZERO, null, "test", null, null, List.of());
        RequestState.Derived d = RequestState.derive(r);
        assertEquals(RequestState.State.PENDING, d.state());
        assertEquals("MANAGER", d.nextRole());
        assertEquals(1, d.nextSequence());
    }

    @Test void manager_approved_pending_training() {
        Request r = new Request("R1", 1, "C1", null, D, BigDecimal.ZERO, null, "test", null, null,
            List.of(approved(1, "MANAGER")));
        RequestState.Derived d = RequestState.derive(r);
        assertEquals(RequestState.State.PENDING, d.state());
        assertEquals("TRAINING", d.nextRole());
    }

    @Test void all_free_stages_approved() {
        Request r = new Request("R1", 1, "C1", null, D, BigDecimal.ZERO, null, "test", null, null,
            List.of(approved(1, "MANAGER"), approved(2, "TRAINING")));
        RequestState.Derived d = RequestState.derive(r);
        assertEquals(RequestState.State.APPROVED, d.state());
        assertNull(d.nextRole());
    }

    @Test void paid_needs_finance_too() {
        Request r = new Request("R1", 1, "C1", null, D, new BigDecimal("50"), null, "test", null, null,
            List.of(approved(1, "MANAGER"), approved(2, "TRAINING")));
        RequestState.Derived d = RequestState.derive(r);
        assertEquals(RequestState.State.PENDING, d.state());
        assertEquals("FINANCE", d.nextRole());
    }

    @Test void paid_all_approved() {
        Request r = new Request("R1", 1, "C1", null, D, new BigDecimal("50"), null, "test", null, null,
            List.of(approved(1, "MANAGER"), approved(2, "TRAINING"), approved(3, "FINANCE")));
        assertEquals(RequestState.State.APPROVED, RequestState.derive(r).state());
    }

    @Test void manager_rejection_ends_it() {
        Request r = new Request("R1", 1, "C1", null, D, BigDecimal.ZERO, null, "test", null, null,
            List.of(rejected(1, "MANAGER")));
        assertEquals(RequestState.State.REJECTED, RequestState.derive(r).state());
    }

    @Test void training_rejection_after_manager_approval() {
        Request r = new Request("R1", 1, "C1", null, D, BigDecimal.ZERO, null, "test", null, null,
            List.of(approved(1, "MANAGER"), rejected(2, "TRAINING")));
        assertEquals(RequestState.State.REJECTED, RequestState.derive(r).state());
    }
}
