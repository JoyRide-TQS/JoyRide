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

    private static Map<String, String> parseDotEnv(Path file) {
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
                String value = unquote(line.substring(separator + 1).trim());
                if (!value.isEmpty()) {
                    values.put(key, value);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + file + ": " + e.getMessage(), e);
        }
        return Collections.unmodifiableMap(values);
    }

    private static String unquote(String value) {
        if (value.length() >= 2
                && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'")))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }
}
