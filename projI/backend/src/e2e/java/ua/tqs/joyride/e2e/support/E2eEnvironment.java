package ua.tqs.joyride.e2e.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runtime configuration for Playwright end-to-end tests against a running JoyRide stack.
 * <p>
 * Values come from JVM system properties ({@code -De2e.baseUrl=...}, {@code -De2e.headless=...}) and environment
 * variables, falling back to {@code projI/.env} when running locally from {@code projI/backend/}. No credentials or
 * secrets are hardcoded in source code.
 */
public final class E2eEnvironment {

    private static final String DEFAULT_BASE_URL = "http://localhost";
    private static final Map<String, String> DOTENV = loadDotEnv();

    private E2eEnvironment() {
    }

    /** Public origin of the reverse proxy (e.g. {@code http://localhost}), without a trailing slash. */
    public static String baseUrl() {
        String configured = System.getProperty("e2e.baseUrl", DEFAULT_BASE_URL).trim();
        return configured.replaceAll("/+$", "");
    }

    /** Headless Chromium by default; pass {@code -De2e.headless=false} to watch the browser locally. */
    public static boolean headless() {
        return Boolean.parseBoolean(System.getProperty("e2e.headless", "true"));
    }

    public static String adminEmail() {
        return required("JOYRIDE_ADMIN_EMAIL");
    }

    public static String adminPassword() {
        return required("JOYRIDE_ADMIN_PASSWORD");
    }

    public static String stripeWebhookSecret() {
        return required("STRIPE_WEBHOOK_SECRET");
    }

    private static String required(String key) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String fromDotEnv = DOTENV.get(key);
        if (fromDotEnv != null && !fromDotEnv.isBlank()) {
            return fromDotEnv;
        }
        throw new IllegalStateException(
                key + " must be set in the environment or in projI/.env before running E2E tests.");
    }

    private static Map<String, String> loadDotEnv() {
        for (Path candidate : List.of(Path.of("../.env"), Path.of("projI/.env"), Path.of(".env"))) {
            if (Files.isRegularFile(candidate)) {
                return parseDotEnv(candidate);
            }
        }
        return Collections.emptyMap();
    }

    static Map<String, String> parseDotEnv(Path file) {
        Map<String, String> values = new HashMap<>();
        try {
            for (String rawLine : Files.readAllLines(file)) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int separator = line.indexOf('=');
                if (separator <= 0) {
                    continue;
                }
                String key = line.substring(0, separator).trim();
                String value = parseValue(line.substring(separator + 1).trim());
                if (!value.isEmpty()) {
                    values.put(key, value);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + file + ": " + e.getMessage(), e);
        }
        return Collections.unmodifiableMap(values);
    }

    /**
     * Parses a {@code .env} value following Docker Compose rules: quoted values preserve {@code #} and ignore any
     * trailing inline comment after the closing quote; unquoted values treat {@code #} at the start or after whitespace
     * as an inline comment.
     */
    static String parseValue(String rawValue) {
        if (rawValue.isEmpty() || rawValue.startsWith("#")) {
            return "";
        }
        if (rawValue.startsWith("'")) {
            int closing = rawValue.indexOf('\'', 1);
            if (closing > 0) {
                return rawValue.substring(1, closing);
            }
        }
        if (rawValue.startsWith("\"")) {
            StringBuilder unescaped = new StringBuilder();
            boolean escaped = false;
            for (int i = 1; i < rawValue.length(); i++) {
                char c = rawValue.charAt(i);
                if (escaped) {
                    unescaped.append(c);
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    return unescaped.toString();
                } else {
                    unescaped.append(c);
                }
            }
        }
        for (int i = 1; i < rawValue.length(); i++) {
            if (rawValue.charAt(i) == '#' && Character.isWhitespace(rawValue.charAt(i - 1))) {
                return rawValue.substring(0, i).trim();
            }
        }
        return rawValue;
    }
}
