package pt.klx.learninghub.catalogue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.catalogue.CatalogueService.CourseDto;
import pt.klx.learninghub.catalogue.CatalogueService.CourseInput;
import pt.klx.learninghub.catalogue.CatalogueService.Page;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

@RestController
@RequestMapping("/api/v1/courses")
public class CatalogueController {

    public record CourseRequest(@NotBlank @Size(max = 300) String title, @Size(max = 4000) String description,
                                @Size(max = 100) String category, @DecimalMin("0") BigDecimal durationHours,
                                @NotNull @DecimalMin("0") BigDecimal costEur, @NotBlank @Size(max = 100) String provider,
                                @NotBlank @Size(max = 1000) String externalUrl, Integer version) {

        CourseInput input() {
            return new CourseInput(title, description, category, durationHours, costEur, provider, externalUrl);
        }
    }

    private final CatalogueService catalogue;

    public CatalogueController(CatalogueService catalogue) {
        this.catalogue = catalogue;
    }

    @GetMapping
    public Page<CourseDto> search(@RequestParam(required = false) String q,
                                  @RequestParam(required = false) String category,
                                  @RequestParam(required = false) String provider,
                                  @RequestParam(required = false) Boolean active,
                                  @RequestParam(required = false) Boolean free,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
        // Only Training sees deactivated entries in search; others browse what they can enrol in.
        Boolean onlyActive = u.is(AppRole.TRAINING) ? active : Boolean.TRUE;
        return catalogue.search(q, category, provider, onlyActive, free, page, size);
    }

    @GetMapping("/facets")
    public Map<String, List<String>> facets() {
        CurrentUser.get().require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
        return Map.of("categories", catalogue.categories(), "providers", catalogue.providers());
    }

    @GetMapping("/{id}")
    public CourseDto get(@PathVariable String id) {
        CurrentUser.get().require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
        return catalogue.get(id);
    }

    @PostMapping
    public CourseDto create(@Valid @RequestBody CourseRequest req) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        return catalogue.create(req.input(), u.actor(), u.role().name());
    }

    @PutMapping("/{id}")
    public CourseDto update(@PathVariable String id, @Valid @RequestBody CourseRequest req) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        return catalogue.update(id, req.input(), req.version() == null ? -1 : req.version(), u.actor(), u.role().name());
    }

    @PostMapping("/{id}/deactivate")
    public CourseDto deactivate(@PathVariable String id) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        return catalogue.setActive(id, false, u.actor(), u.role().name());
    }

    @PostMapping("/{id}/activate")
    public CourseDto activate(@PathVariable String id) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        return catalogue.setActive(id, true, u.actor(), u.role().name());
    }
}
