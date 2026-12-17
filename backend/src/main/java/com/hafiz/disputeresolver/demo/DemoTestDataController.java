package com.hafiz.disputeresolver.demo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

import com.hafiz.disputeresolver.demo.DemoTestDataCleaner.Removed;
import jakarta.validation.constraints.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Demo-only cleanup for browser test runs (see frontend/e2e). "E2ERUN" on its own matches
// every run, which is how a new run sweeps up after one that was killed before its
// teardown. Nothing else can be deleted through this endpoint.
@Profile("demo")
@RestController
public class DemoTestDataController {

    public static final String RUN_LABEL_PATTERN = "E2ERUN([0-9]{14})?";

    public record Response(String runLabel, int disputes, int evidence, int approvals, int tillOrders, int payments) {
    }

    private static final Logger log = LoggerFactory.getLogger(DemoTestDataController.class);

    private final DemoTestDataCleaner cleaner;
    private final Path uploadDir;

    public DemoTestDataController(DemoTestDataCleaner cleaner, @Value("${app.evidence.upload-dir}") String uploadDir) {
        this.cleaner = cleaner;
        this.uploadDir = Path.of(uploadDir);
    }

    @DeleteMapping("/api/demo/test-data")
    public Response delete(@RequestParam @Pattern(regexp = RUN_LABEL_PATTERN,
            message = "must be E2ERUN, optionally followed by a 14-digit run timestamp") String runLabel) {
        Removed removed = cleaner.remove(runLabel);
        // Files go only after the rows are committed, so a failed delete never leaves
        // evidence records pointing at missing files.
        removed.disputeIds().forEach(this::deleteUploads);
        return new Response(runLabel, removed.disputeIds().size(), removed.evidence(), removed.approvals(),
                removed.tillOrders(), removed.payments());
    }

    private void deleteUploads(UUID disputeId) {
        Path directory = uploadDir.resolve(disputeId.toString());
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(this::deleteQuietly);
        } catch (IOException ex) {
            log.warn("Could not remove uploads for test dispute {}", disputeId, ex);
        }
    }

    private void deleteQuietly(Path path) {
        try {
            Files.delete(path);
        } catch (IOException ex) {
            log.warn("Could not remove {}", path, ex);
        }
    }
}
