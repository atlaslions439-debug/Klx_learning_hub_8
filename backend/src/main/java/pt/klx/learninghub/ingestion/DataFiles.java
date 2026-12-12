package pt.klx.learninghub.ingestion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import pt.klx.learninghub.shared.api.ApiException;

/** Locates the official dataset files under {@code klx.data-dir} by their stable filename prefixes. */
@Component
public class DataFiles {

    public static final String REF = "01_Reference_Datasets";
    public static final String COMP = "02_Complementary_Datasets";

    private final Path root;

    public DataFiles(@Value("${klx.data-dir}") String dataDir) {
        this.root = Path.of(dataDir).toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public boolean available() {
        return Files.isDirectory(root.resolve(REF)) && Files.isDirectory(root.resolve(COMP));
    }

    public Path find(String folder, String prefix) {
        Path dir = root.resolve(folder);
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> p.getFileName().toString().startsWith(prefix)).sorted().findFirst()
                .orElseThrow(() -> missing(prefix));
        } catch (IOException e) {
            throw missing(prefix);
        }
    }

    public byte[] read(Path p) {
        try {
            return Files.readAllBytes(p);
        } catch (IOException e) {
            throw missing(p.getFileName().toString());
        }
    }

    private static ApiException missing(String what) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "baseline.datasetMissing",
            "Dataset not found: " + what);
    }
}
