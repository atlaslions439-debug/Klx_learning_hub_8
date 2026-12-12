package pt.klx.learninghub.ifcam;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.ifcam.IfcamService.RunSummary;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

/** IFCAM directory synchronization (FD §2.4, §3.5, AT04): Training only; no live upload. */
@RestController
@RequestMapping("/api/v1/ifcam")
public class IfcamController {

    private final IfcamService ifcam;

    public IfcamController(IfcamService ifcam) {
        this.ifcam = ifcam;
    }

    @PostMapping("/runs")
    public RunSummary run() {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        return ifcam.run(u.actor(), u.role().name());
    }

    @GetMapping("/runs")
    public List<RunSummary> runs() {
        CurrentUser.get().require(AppRole.TRAINING);
        return ifcam.runs();
    }

    @GetMapping("/runs/{id}")
    public RunSummary run(@PathVariable long id) {
        CurrentUser.get().require(AppRole.TRAINING);
        return ifcam.summary(id);
    }

    @GetMapping("/runs/{id}/exceptions")
    public List<Map<String, Object>> exceptions(@PathVariable long id) {
        CurrentUser.get().require(AppRole.TRAINING);
        return ifcam.exceptions(id);
    }

    @GetMapping("/runs/{id}/directory.csv")
    public ResponseEntity<byte[]> directory(@PathVariable long id) {
        CurrentUser.get().require(AppRole.TRAINING);
        return csv(ifcam.file(id, true), "IFCAM_Directory_" + stamp(id) + ".csv");
    }

    @GetMapping("/runs/{id}/change-report.csv")
    public ResponseEntity<byte[]> changeReport(@PathVariable long id) {
        CurrentUser.get().require(AppRole.TRAINING);
        return csv(ifcam.file(id, false), "IFCAM_Change_Report_" + stamp(id) + ".csv");
    }

    private String stamp(long id) {
        String ref = ifcam.summary(id).referenceDate();
        return LocalDate.parse(ref).toString().replace("-", "") + "_run" + id;
    }

    private static ResponseEntity<byte[]> csv(byte[] body, String name) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
            .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).body(body);
    }
}
