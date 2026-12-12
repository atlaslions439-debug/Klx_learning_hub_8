package pt.klx.learninghub.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class TabularTest {

    private static final Path REF = Path.of("../documentation/source/Participants/01_Reference_Datasets");

    @Test
    void readsHrWorkbookWhenDatasetPresent() throws Exception {
        Path hr = REF.resolve("KLx360_Employee_ 18 Nov 2026 15_15.xlsx");
        Assumptions.assumeTrue(Files.exists(hr), "dataset not available");
        Tabular.Table t = Tabular.xlsx(Files.readAllBytes(hr));
        assertThat(t.headers()).contains("Full Name", "Email K Lx", "Is Active");
        assertThat(t.rows().stream().filter(r -> !r.get("Full Name").isBlank()).count()).isEqualTo(2360);
    }
}
