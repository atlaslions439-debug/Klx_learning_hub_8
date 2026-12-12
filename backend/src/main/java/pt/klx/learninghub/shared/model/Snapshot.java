package pt.klx.learninghub.shared.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Assignment;
import pt.klx.learninghub.shared.model.Model.Certification;
import pt.klx.learninghub.shared.model.Model.Course;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Model.PathAssignment;
import pt.klx.learninghub.shared.model.Model.PathModule;
import pt.klx.learninghub.shared.model.Model.PiforMapping;
import pt.klx.learninghub.shared.model.Model.PiforRule;
import pt.klx.learninghub.shared.model.Model.PlatformAccess;
import pt.klx.learninghub.shared.model.Model.Request;

/** One consistent, immutable view of all data used by the calculators for a given data version. */
public final class Snapshot {

    public final long version;
    public final Map<Long, Employee> employees;
    public final Map<String, Course> courses;
    public final List<Activity> activities;
    public final List<Assignment> assignments;
    public final List<Certification> certifications;
    public final List<Request> requests;
    public final Map<String, PiforMapping> piforMappings;
    public final List<PiforRule> piforRules;
    public final Map<String, String> targetGroupCodes;
    public final Map<String, String> structures;
    public final List<PathModule> pathModules;
    public final List<PathAssignment> pathAssignments;
    public final List<PlatformAccess> platformAccess;

    public final Map<Long, List<Long>> directReports;
    public final Map<Long, List<Activity>> activitiesByEmployee;

    public Snapshot(long version, List<Employee> employees, List<Course> courses, List<Activity> activities,
                    List<Assignment> assignments, List<Certification> certifications, List<Request> requests,
                    List<PiforMapping> piforMappings, List<PiforRule> piforRules, Map<String, String> targetGroupCodes,
                    Map<String, String> structures, List<PathModule> pathModules,
                    List<PathAssignment> pathAssignments, List<PlatformAccess> platformAccess) {
        this.version = version;
        Map<Long, Employee> em = new LinkedHashMap<>();
        employees.forEach(e -> em.put(e.id(), e));
        this.employees = Collections.unmodifiableMap(em);
        Map<String, Course> cm = new LinkedHashMap<>();
        courses.forEach(c -> cm.put(c.courseId(), c));
        this.courses = Collections.unmodifiableMap(cm);
        this.activities = List.copyOf(activities);
        this.assignments = List.copyOf(assignments);
        this.certifications = List.copyOf(certifications);
        this.requests = List.copyOf(requests);
        this.piforMappings = piforMappings.stream().collect(Collectors.toUnmodifiableMap(PiforMapping::code, p -> p));
        this.piforRules = List.copyOf(piforRules);
        this.targetGroupCodes = Map.copyOf(targetGroupCodes);
        this.structures = Map.copyOf(structures);
        this.pathModules = List.copyOf(pathModules);
        this.pathAssignments = List.copyOf(pathAssignments);
        this.platformAccess = List.copyOf(platformAccess);

        Map<Long, List<Long>> reports = new HashMap<>();
        for (Employee e : employees) {
            if (e.managerId() != null) {
                reports.computeIfAbsent(e.managerId(), k -> new ArrayList<>()).add(e.id());
            }
        }
        this.directReports = reports;
        this.activitiesByEmployee = activities.stream().filter(a -> a.employeeId() != null)
            .collect(Collectors.groupingBy(Activity::employeeId));
    }

    public boolean supportedBu(String bu) {
        return bu != null && structures.containsKey(bu);
    }

    public Set<Long> directReportsOf(long managerId) {
        return Set.copyOf(directReports.getOrDefault(managerId, List.of()));
    }
}
