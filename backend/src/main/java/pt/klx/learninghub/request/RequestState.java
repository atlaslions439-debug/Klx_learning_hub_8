package pt.klx.learninghub.request;

import java.util.ArrayList;
import java.util.List;

import pt.klx.learninghub.shared.model.Model.Decision;
import pt.klx.learninghub.shared.model.Model.Request;

/**
 * Approval state derived from decisions, never stored (FD §2.9, ADR-08): Manager, then Training, then Finance
 * only when paid. Every applicable stage must approve; any rejection ends the request.
 */
public final class RequestState {

    public enum State { PENDING, APPROVED, REJECTED }

    /**
     * @param nextRole the role whose decision is awaited (null when final)
     */
    public record Derived(State state, String nextRole, int nextSequence, List<String> stages) {
    }

    private RequestState() {
    }

    public static List<String> stages(Request r) {
        List<String> stages = new ArrayList<>(List.of("MANAGER", "TRAINING"));
        if (r.paid()) {
            stages.add("FINANCE");
        }
        return stages;
    }

    public static Derived derive(Request r) {
        List<String> stages = stages(r);
        List<Decision> ds = r.decisions().stream().sorted((a, b) -> Integer.compare(a.sequence(), b.sequence())).toList();
        int i = 0;
        for (Decision d : ds) {
            if (i >= stages.size() || d.sequence() != i + 1 || !stages.get(i).equals(d.role())) {
                break;  // out-of-order history is ignored past this point (diagnosed at load)
            }
            if ("REJECTED".equals(d.decision())) {
                return new Derived(State.REJECTED, null, 0, stages);
            }
            i++;
        }
        if (i >= stages.size()) {
            return new Derived(State.APPROVED, null, 0, stages);
        }
        return new Derived(State.PENDING, stages.get(i), i + 1, stages);
    }
}
