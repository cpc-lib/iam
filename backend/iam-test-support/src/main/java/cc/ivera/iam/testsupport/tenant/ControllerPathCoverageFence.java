package cc.ivera.iam.testsupport.tenant;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Build-time fence requiring every service controller route to have an explicit security mode. */
public final class ControllerPathCoverageFence {

    private static final Pattern CLASS_DECLARATION = Pattern.compile("\\b(?:class|record)\\s+[A-Za-z0-9_]+");
    private static final Pattern STRING_CONSTANT = Pattern.compile(
            "static\\s+final\\s+String\\s+([A-Z][A-Z0-9_]*)\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern HTTP_MAPPING = Pattern.compile(
            "@(RequestMapping|GetMapping|PostMapping|PutMapping|DeleteMapping|PatchMapping)\\s*(?:\\((.*?)\\))?",
            Pattern.DOTALL);
    private static final Pattern NAMED_PATH = Pattern.compile(
            "(?:path|value)\\s*=\\s*(\\{[^}]*}|\"[^\"]*\"|[A-Za-z0-9_.]+)");
    private static final Pattern PATH_TOKEN = Pattern.compile("\"([^\"]*)\"|\\b([A-Z][A-Z0-9_]*)\\b");

    private ControllerPathCoverageFence() {
    }

    public static List<String> violations(Path serviceModule) {
        return violations(
                serviceModule.resolve("src/main/java"),
                serviceModule.resolve("src/main/resources/application.yml"));
    }

    public static List<String> violations(Path sourceRoot, Path applicationYaml) {
        if (!Files.isDirectory(sourceRoot)) {
            return List.of();
        }
        SecurityPaths securityPaths = readSecurityPaths(applicationYaml);
        List<Path> controllers;
        try (Stream<Path> stream = Files.walk(sourceRoot)) {
            controllers = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith("Controller.java"))
                    .sorted()
                    .toList();
        } catch (IOException ex) {
            throw new UncheckedIOException("unable to scan controllers below " + sourceRoot, ex);
        }
        List<String> violations = new ArrayList<>();
        for (Path controller : controllers) {
            String source = read(controller);
            List<String> routes = routes(source);
            if (routes.isEmpty()) {
                violations.add(controller.getFileName() + " -> no HTTP mappings discovered");
                continue;
            }
            for (String route : routes) {
                if (!securityPaths.covers(route)) {
                    violations.add(controller.getFileName() + " " + route
                            + " -> missing protected-paths/excluded-paths coverage");
                }
            }
        }
        return violations;
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("unable to read " + path, ex);
        }
    }

    private static List<String> routes(String source) {
        Map<String, String> constants = new LinkedHashMap<>();
        Matcher constantMatcher = STRING_CONSTANT.matcher(source);
        while (constantMatcher.find()) {
            constants.put(constantMatcher.group(1), constantMatcher.group(2));
        }
        Matcher classMatcher = CLASS_DECLARATION.matcher(source);
        int classStart = classMatcher.find() ? classMatcher.start() : source.length();
        List<String> classPaths = new ArrayList<>();
        List<String> methodPaths = new ArrayList<>();
        Matcher mappingMatcher = HTTP_MAPPING.matcher(source);
        while (mappingMatcher.find()) {
            List<String> paths = mappingPaths(mappingMatcher.group(2), constants);
            if (mappingMatcher.start() < classStart && "RequestMapping".equals(mappingMatcher.group(1))) {
                classPaths.addAll(paths);
            } else if (mappingMatcher.start() > classStart) {
                methodPaths.addAll(paths);
            }
        }
        if (classPaths.isEmpty()) {
            classPaths.add("");
        }
        if (methodPaths.isEmpty()) {
            methodPaths.add("");
        }
        List<String> routes = new ArrayList<>();
        for (String classPath : classPaths) {
            for (String methodPath : methodPaths) {
                routes.add(join(classPath, methodPath));
            }
        }
        return routes.stream().distinct().toList();
    }

    private static List<String> mappingPaths(String annotationBody, Map<String, String> constants) {
        if (annotationBody == null || annotationBody.isBlank()) {
            return List.of("");
        }
        String expression;
        Matcher named = NAMED_PATH.matcher(annotationBody);
        if (named.find()) {
            expression = named.group(1);
        } else {
            String trimmed = annotationBody.trim();
            if (!(trimmed.startsWith("\"") || trimmed.startsWith("{")
                    || trimmed.matches("[A-Z][A-Z0-9_]*(?:\\s*,.*)?"))) {
                return List.of("");
            }
            int comma = trimmed.indexOf(',');
            expression = trimmed.startsWith("{") || comma < 0 ? trimmed : trimmed.substring(0, comma);
        }
        List<String> paths = new ArrayList<>();
        Matcher tokenMatcher = PATH_TOKEN.matcher(expression);
        while (tokenMatcher.find()) {
            if (tokenMatcher.group(1) != null) {
                paths.add(tokenMatcher.group(1));
            } else {
                String value = constants.get(tokenMatcher.group(2));
                if (value != null) {
                    paths.add(value);
                }
            }
        }
        return paths.isEmpty() ? List.of("") : paths;
    }

    private static String join(String classPath, String methodPath) {
        String left = classPath == null ? "" : classPath.trim();
        String right = methodPath == null ? "" : methodPath.trim();
        String joined = left.isEmpty() ? right
                : right.isEmpty() ? left
                : left.replaceAll("/$", "") + "/" + right.replaceAll("^/", "");
        if (joined.isEmpty()) {
            return "/";
        }
        return joined.startsWith("/") ? joined : "/" + joined;
    }

    private static SecurityPaths readSecurityPaths(Path yaml) {
        List<String> lines;
        try {
            lines = Files.readAllLines(yaml, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("unable to read service configuration " + yaml, ex);
        }
        List<String> protectedPaths = new ArrayList<>();
        List<String> excludedPaths = new ArrayList<>();
        String activeList = null;
        for (String line : lines) {
            String trimmed = line.trim();
            int indentation = line.indexOf(line.stripLeading());
            if (indentation == 6 && trimmed.equals("protected-paths:")) {
                activeList = "protected";
                continue;
            }
            if (indentation == 6 && trimmed.equals("excluded-paths:")) {
                activeList = "excluded";
                continue;
            }
            if (activeList != null && indentation >= 8 && trimmed.startsWith("- ")) {
                String value = trimmed.substring(2).trim().replaceAll("^(['\"])|(['\"])$", "");
                (activeList.equals("protected") ? protectedPaths : excludedPaths).add(value);
                continue;
            }
            if (!trimmed.isEmpty() && !trimmed.startsWith("#") && indentation <= 6) {
                activeList = null;
            }
        }
        if (protectedPaths.isEmpty()) {
            throw new IllegalStateException("no delegation protected-paths configured in " + yaml);
        }
        return new SecurityPaths(protectedPaths, excludedPaths);
    }

    private record SecurityPaths(List<String> protectedPaths, List<String> excludedPaths) {
        boolean covers(String route) {
            return protectedPaths.stream().anyMatch(pattern -> covers(pattern, route))
                    || excludedPaths.stream().anyMatch(pattern -> covers(pattern, route));
        }

        private static boolean covers(String configured, String route) {
            String[] expected = configured.split("/");
            String[] actual = route.split("/");
            for (int index = 0; index < expected.length; index++) {
                String segment = expected[index];
                if (segment.equals("**")) {
                    return index == expected.length - 1 && actual.length >= index;
                }
                if (index >= actual.length) {
                    return false;
                }
                if (segment.equals("*") || (segment.startsWith("{") && segment.endsWith("}"))) {
                    continue;
                }
                if (!segment.equals(actual[index])) {
                    return false;
                }
            }
            return expected.length == actual.length;
        }
    }
}
