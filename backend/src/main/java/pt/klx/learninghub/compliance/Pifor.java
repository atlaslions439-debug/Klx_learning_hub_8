package pt.klx.learninghub.compliance;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.regex.Pattern;

import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Model.PiforRule;

/** PIFOR applicability (FD §3.9): first matching rule by ascending priority wins. */
public final class Pifor {

    public record Match(String targetGroup, List<String> codes) {
    }

    private Pifor() {
    }

    /** Returns null when no rule matches (empty PIFOR list with a diagnostic). */
    public static Match resolve(Employee e, String primaryBu, List<PiforRule> rules, Map<String, String> groupCodes) {
        String category = e.category();
        String role = e.role() == null ? "" : e.role();
        for (PiforRule r : rules) {
            if (!r.category().equals(category)) {
                continue;
            }
            if (!"*".equals(r.primaryBu()) && !r.primaryBu().equals(primaryBu)) {
                continue;
            }
            if (!Pattern.compile(r.roleRegex(), Pattern.CASE_INSENSITIVE).matcher(role).find()) {
                continue;
            }
            return new Match(r.targetGroup(), normalize(groupCodes.get(r.targetGroup())));
        }
        return null;
    }

    /** Trim, de-duplicate and sort pipe-separated codes. */
    public static List<String> normalize(String codes) {
        if (codes == null) {
            return List.of();
        }
        return List.copyOf(new TreeSet<>(Arrays.stream(codes.split("\\|")).map(String::trim)
            .filter(s -> !s.isEmpty()).filter(Objects::nonNull).toList()));
    }

    public static String join(List<String> codes) {
        return String.join("|", codes);
    }
}
