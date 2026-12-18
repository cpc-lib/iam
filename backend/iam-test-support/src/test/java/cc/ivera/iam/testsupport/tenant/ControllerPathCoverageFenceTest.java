package cc.ivera.iam.testsupport.tenant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ControllerPathCoverageFenceTest {

    @Test
    void everyServiceControllerRouteHasExplicitSecurityCoverage() throws IOException {
        Path backendRoot = Path.of("").toAbsolutePath().getParent();
        List<Path> serviceModules;
        try (Stream<Path> stream = Files.list(backendRoot)) {
            serviceModules = stream
                    .filter(Files::isDirectory)
                    .filter(path -> path.getFileName().toString().matches("iam-(?!gateway$).*service"))
                    .sorted()
                    .toList();
        }
        assertThat(serviceModules).isNotEmpty();
        List<String> violations = new ArrayList<>();
        for (Path module : serviceModules) {
            violations.addAll(ControllerPathCoverageFence.violations(module));
        }
        assertThat(violations)
                .as("every controller route must be protected by delegation or explicitly excluded (DEF-160)")
                .isEmpty();
    }

    @Test
    void fenceFailsWhenNewControllerIsNotRegistered(@TempDir Path tempDir) throws IOException {
        Path sourceRoot = tempDir.resolve("src/main/java");
        Files.createDirectories(sourceRoot);
        Path yaml = tempDir.resolve("src/main/resources/application.yml");
        Files.createDirectories(yaml.getParent());
        Files.writeString(yaml, """
                iam:
                  security:
                    delegation:
                      protected-paths:
                        - /admin/v1/**
                      excluded-paths:
                        - /api/v1/auth/login
                """);
        Files.writeString(sourceRoot.resolve("SampleController.java"), """
                import org.springframework.web.bind.annotation.*;
                @RestController
                @RequestMapping("/admin/v1/samples")
                class SampleController {
                    @GetMapping("/{id}")
                    void get() {}
                }
                """);
        Files.writeString(sourceRoot.resolve("MissingController.java"), """
                import org.springframework.web.bind.annotation.*;
                @RestController
                @RequestMapping("/api/v1/missing")
                class MissingController {
                    @PostMapping
                    void create() {}
                }
                """);

        assertThat(ControllerPathCoverageFence.violations(sourceRoot, yaml))
                .containsExactly("MissingController.java /api/v1/missing -> "
                        + "missing protected-paths/excluded-paths coverage");
    }

    @Test
    void fenceSupportsMethodOnlyMappingsAndConstants(@TempDir Path tempDir) throws IOException {
        Path sourceRoot = tempDir.resolve("src/main/java");
        Files.createDirectories(sourceRoot);
        Path yaml = tempDir.resolve("src/main/resources/application.yml");
        Files.createDirectories(yaml.getParent());
        Files.writeString(yaml, """
                iam:
                  security:
                    delegation:
                      protected-paths:
                        - /internal/**
                      excluded-paths:
                        - /.well-known/jwks.json
                """);
        Files.writeString(sourceRoot.resolve("JwksController.java"), """
                import org.springframework.web.bind.annotation.*;
                @RestController
                class JwksController {
                    static final String JWKS_PATH = "/internal/v1/crypto/jwks.json";
                    static final String PUBLIC_PATH = "/.well-known/jwks.json";
                    @GetMapping(path = {JWKS_PATH, PUBLIC_PATH}, produces = "application/json")
                    void jwks() {}
                }
                """);

        assertThat(ControllerPathCoverageFence.violations(sourceRoot, yaml)).isEmpty();
    }
}
