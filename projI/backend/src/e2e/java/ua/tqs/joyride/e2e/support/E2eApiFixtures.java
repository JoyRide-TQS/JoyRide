package ua.tqs.joyride.e2e.support;

import static java.nio.charset.StandardCharsets.UTF_8;
import static io.restassured.RestAssured.given;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.e2e.pages.KeycloakAuthPage;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Arranges isolated synthetic test data through JoyRide's public REST API and OIDC Authorization Code + PKCE flow,
 * without touching the database directly or modifying the Keycloak realm.
 */
public final class E2eApiFixtures {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicInteger SEQUENCE = new AtomicInteger(100_000_000 + RANDOM.nextInt(700_000_000));

    private final Supplier<BrowserContext> authContextFactory;
    private final String baseUrl;
    private final int port;
    private final String hostHeader;
    private String cachedAdminToken;

    public E2eApiFixtures(Supplier<BrowserContext> authContextFactory, String baseUrl) {
        this.authContextFactory = authContextFactory;
        this.baseUrl = baseUrl;
        URI parsed = URI.create(baseUrl);
        this.port = parsed.getPort() != -1
                ? parsed.getPort()
                : ("https".equalsIgnoreCase(parsed.getScheme()) ? 443 : 80);
        this.hostHeader = parsed.getAuthority();
    }

    /**
     * Request targeting {@code baseUrl} on its actual HTTP(S) port instead of REST Assured's default {@code 8080} for
     * {@code http://localhost}.
     */
    private RequestSpecification request() {
        return given()
                .baseUri(baseUrl)
                .port(port)
                .header("Host", hostHeader);
    }

    /** A newly registered company and its operator with a permanent password ready for browser login. */
    public record SeededCompany(
            UUID companyId,
            String companyName,
            String operatorEmail,
            String operatorPassword,
            String operatorToken) {
    }

    public record SeededHub(UUID id, String name) {
    }

    public record SeededVehicle(UUID id, String code) {
    }

    public record SeededDriver(UUID id, String fullName) {
    }

    public record SeededTrip(
            UUID id,
            String title,
            Instant scheduledStart,
            Instant scheduledEnd,
            BigDecimal pricePerSeat) {
    }

    /** Unique 9-digit synthetic NIF for a company. */
    public static String uniqueNif() {
        return Integer.toString(SEQUENCE.incrementAndGet());
    }

    /** Unique synthetic email in the reserved {@code .test} TLD. */
    public static String uniqueEmail(String prefix) {
        return prefix + "." + shortId() + "@example.test";
    }

    /** Ephemeral runtime password (never hardcoded). */
    public static String randomPassword() {
        return "Jr!" + UUID.randomUUID();
    }

    public static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * Registers an isolated company as the platform admin, then completes the first operator's temporary-password
     * update so the operator can both seed domain entities via the API and log in cleanly in the browser.
     */
    public SeededCompany registerCompanyWithReadyOperator(String namePrefix) {
        String tag = shortId();
        String companyName = namePrefix + " " + tag;
        String companyEmail = "company." + tag + "@example.test";
        String operatorEmail = "operator." + tag + "@example.test";
        String temporaryPassword = randomPassword();
        String permanentPassword = randomPassword();

        Response response = request()
                .auth().oauth2(adminToken())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "name", companyName,
                        "email", companyEmail,
                        "nif", uniqueNif(),
                        "operator", Map.of(
                                "email", operatorEmail,
                                "firstName", "Alex",
                                "lastName", "Operator",
                                "temporaryPassword", temporaryPassword)))
                .post("/api/v1/companies")
                .then()
                .statusCode(201)
                .extract()
                .response();

        UUID companyId = UUID.fromString(response.path("id"));
        String operatorToken = obtainPkceAccessToken(operatorEmail, temporaryPassword, permanentPassword);
        return new SeededCompany(companyId, companyName, operatorEmail, permanentPassword, operatorToken);
    }

    /** Registers a hub open from 08:00 to 22:00 Lisbon time with room for 10 vehicles. */
    public SeededHub createHub(String operatorToken, String namePrefix) {
        return createHub(operatorToken, namePrefix, "08:00", "22:00");
    }

    /**
     * Registers a hub open from an hour ago to an hour from now, Lisbon time, with room for 10 vehicles: a trip in the
     * next minutes fits its hours whatever the time of day (a closing time before the opening is after midnight, BR31).
     */
    public SeededHub createHubOpenNow(String operatorToken, String namePrefix) {
        java.time.LocalTime now = java.time.LocalTime.now(LISBON).withSecond(0).withNano(0);
        return createHub(operatorToken, namePrefix, now.minusHours(1).toString(), now.plusHours(1).toString());
    }

    private SeededHub createHub(String operatorToken, String namePrefix, String opening, String closing) {
        String name = namePrefix + " " + shortId();
        Response response = request()
                .auth().oauth2(operatorToken)
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "name", name,
                        "address", "Cais Central 1, Aveiro",
                        "latitude", new BigDecimal("40.641200"),
                        "longitude", new BigDecimal("-8.653600"),
                        "maxVehicles", 10,
                        "openingHours", opening,
                        "closingHours", closing))
                .post("/api/v1/hubs")
                .then()
                .statusCode(201)
                .extract()
                .response();
        return new SeededHub(UUID.fromString(response.path("id")), name);
    }

    /**
     * Registers a petrol tuk-tuk (not subject to battery telemetry minimum, BR7) and activates it to {@code AVAILABLE}.
     */
    public SeededVehicle createAvailableVehicle(String operatorToken, UUID hubId, String codePrefix, int seats) {
        String code = (codePrefix + "-" + shortId()).toUpperCase();
        Response created = request()
                .auth().oauth2(operatorToken)
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "code", code,
                        "type", "TUKTUK",
                        "energyType", "PETROL",
                        "licenceCategory", "B",
                        "seatCapacity", seats,
                        "hubId", hubId.toString(),
                        "description", "Synthetic test tuk-tuk"))
                .post("/api/v1/vehicles")
                .then()
                .statusCode(201)
                .extract()
                .response();
        UUID vehicleId = UUID.fromString(created.path("id"));

        request()
                .auth().oauth2(operatorToken)
                .contentType(ContentType.JSON)
                .body(Map.of("state", "AVAILABLE"))
                .put("/api/v1/vehicles/{id}/state", vehicleId)
                .then()
                .statusCode(200);

        return new SeededVehicle(vehicleId, code);
    }

    /** Registers a driver holding category {@code B} valid for several years beyond any scheduled E2E trip. */
    public SeededDriver registerDriver(String operatorToken, String firstName, String lastName) {
        String licenceNumber = "LIC-" + shortId().toUpperCase();
        LocalDate expiry = LocalDate.now(LISBON).plusYears(3);
        Response response = request()
                .auth().oauth2(operatorToken)
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "firstName", firstName,
                        "lastName", lastName,
                        "licenceNumber", licenceNumber,
                        "licenceCategories", List.of("B"),
                        "licenceExpiry", expiry.toString()))
                .post("/api/v1/drivers")
                .then()
                .statusCode(201)
                .extract()
                .response();
        return new SeededDriver(UUID.fromString(response.path("id")), firstName + " " + lastName);
    }

    /**
     * Creates a 1-hour scheduled trip {@code daysAhead} days from today at 14:00 Lisbon time (inside hub hours and
     * more than 24 hours ahead so BR12 and BR16 full-refund rules hold).
     */
    public SeededTrip createScheduledTrip(
            String operatorToken, UUID hubId, String titlePrefix, int daysAhead, int capacity, BigDecimal price) {
        ZonedDateTime startLisbon = ZonedDateTime.now(LISBON)
                .plusDays(daysAhead)
                .withHour(14)
                .withMinute(0)
                .withSecond(0)
                .withNano(0);
        return createTripStartingAt(operatorToken, hubId, titlePrefix, startLisbon.toInstant(), Duration.ofHours(1),
                capacity, price);
    }

    /**
     * Creates a scheduled trip at an exact time, from Canal Central to Costa Nova (the route its vehicle rides when it
     * starts, SCRUM-432). The time must fit the company's rules and the hub's hours.
     */
    public SeededTrip createTripStartingAt(String operatorToken, UUID hubId, String titlePrefix, Instant start,
            Duration length, int capacity, BigDecimal price) {
        String title = titlePrefix + " " + shortId();
        Instant end = start.plus(length);

        Response response = request()
                .auth().oauth2(operatorToken)
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "title", title,
                        "hubId", hubId.toString(),
                        "route", List.of(
                                Map.of(
                                        "name", "Canal Central",
                                        "latitude", new BigDecimal("40.641200"),
                                        "longitude", new BigDecimal("-8.653600")),
                                Map.of(
                                        "name", "Costa Nova",
                                        "latitude", new BigDecimal("40.612500"),
                                        "longitude", new BigDecimal("-8.749200"))),
                        "scheduledStart", start.toString(),
                        "scheduledEnd", end.toString(),
                        "capacity", capacity,
                        "pricePerSeat", price))
                .post("/api/v1/company/trips")
                .then()
                .statusCode(201)
                .extract()
                .response();
        return new SeededTrip(UUID.fromString(response.path("id")), title, start, end, price);
    }

    /**
     * Sets the operator's company's rules of use (SCRUM-70): bookings close {@code bookingCutoffMinutes} before a trip
     * and trips last at least {@code minTripMinutes}; the rest keep their defaults.
     */
    public void setRules(String operatorToken, int bookingCutoffMinutes, int minTripMinutes) {
        request()
                .auth().oauth2(operatorToken)
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "minTripMinutes", minTripMinutes,
                        "maxTripMinutes", 480,
                        "bookingCutoffMinutes", bookingCutoffMinutes,
                        "paymentHoldMinutes", 15,
                        "minEnergyLevel", 30,
                        "turnaroundGapMinutes", 15))
                .put("/api/v1/company/rules")
                .then()
                .statusCode(200);
    }

    /** Assigns both vehicle and driver to a scheduled trip so tourists can find and book it (SCRUM-54 AC9). */
    public void assignTrip(String operatorToken, UUID tripId, UUID vehicleId, UUID driverId) {
        request()
                .auth().oauth2(operatorToken)
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "vehicleId", vehicleId.toString(),
                        "driverId", driverId.toString()))
                .put("/api/v1/company/trips/{id}/assignment", tripId)
                .then()
                .statusCode(200);
    }

    /**
     * Sends a signed {@code payment_intent.succeeded} webhook event to {@code POST /api/v1/payments/webhook} to confirm
     * a payment created against the {@code fake} payment gateway (SCRUM-62, BR24).
     */
    public void confirmFakePayment(UUID paymentId, long amountCents) {
        String payload = StripeWebhooks.paymentIntentEvent(
                StripeWebhooks.PAYMENT_SUCCEEDED, paymentId.toString(), amountCents);
        String signature = StripeWebhooks.signature(payload, E2eEnvironment.stripeWebhookSecret());

        request()
                .contentType(ContentType.JSON)
                .header("Stripe-Signature", signature)
                .body(payload)
                .post("/api/v1/payments/webhook")
                .then()
                .statusCode(200);
    }

    private String adminToken() {
        if (cachedAdminToken == null) {
            cachedAdminToken = obtainPkceAccessToken(
                    E2eEnvironment.adminEmail(), E2eEnvironment.adminPassword(), null);
        }
        return cachedAdminToken;
    }

    /**
     * Executes the real {@code joyride-frontend} OIDC Authorization Code + PKCE (S256) flow in a disposable browser
     * context, optionally completing Keycloak's {@code UPDATE_PASSWORD} prompt on first operator login, and exchanges
     * the authorization code for a signed access token.
     */
    private String obtainPkceAccessToken(String email, String currentPassword, String newPasswordIfTemporary) {
        String codeVerifier = generateCodeVerifier();
        String codeChallenge = s256Challenge(codeVerifier);
        String redirectUri = baseUrl + "/";
        String authUrl = baseUrl + "/auth/realms/joyride/protocol/openid-connect/auth"
                + "?client_id=joyride-frontend"
                + "&response_type=code"
                + "&scope=openid"
                + "&redirect_uri=" + URLEncoder.encode(redirectUri, UTF_8)
                + "&code_challenge=" + codeChallenge
                + "&code_challenge_method=S256";

        URI expectedRedirect = URI.create(redirectUri);
        AtomicReference<String> capturedCode = new AtomicReference<>();
        try (BrowserContext authContext = authContextFactory.get()) {
            Page authPage = authContext.newPage();
            // Block the React SPA bundle so keycloak-js never boots on the redirect target to consume or strip code=;
            // Keycloak's own login theme assets live under /auth/resources/ and are unaffected.
            authPage.route(baseUrl + "/assets/**", Route::abort);
            authPage.route(
                    url -> isPkceCallback(url, expectedRedirect),
                    route -> {
                        captureAuthorizationCode(route.request().url(), expectedRedirect, capturedCode);
                        route.fulfill(new Route.FulfillOptions()
                                .setStatus(200)
                                .setContentType("text/plain")
                                .setBody("OK"));
                    });
            // Playwright does not re-run page.route on HTTP 302 redirect targets from Keycloak's login POST, so also
            // capture code= as soon as the main frame commits the redirected callback URL.
            authPage.onFrameNavigated(frame -> {
                if (frame == authPage.mainFrame()) {
                    captureAuthorizationCode(frame.url(), expectedRedirect, capturedCode);
                }
            });

            KeycloakAuthPage keycloakAuth = new KeycloakAuthPage(authPage, baseUrl);
            authPage.navigate(authUrl);
            keycloakAuth.submitCredentials(email, currentPassword);

            if (newPasswordIfTemporary != null) {
                keycloakAuth.updateTemporaryPassword(newPasswordIfTemporary);
            }

            authPage.waitForURL(url -> isPkceCallback(url, expectedRedirect));
            captureAuthorizationCode(authPage.url(), expectedRedirect, capturedCode);
        }

        String authorizationCode = capturedCode.get();
        if (authorizationCode == null) {
            throw new IllegalStateException("PKCE callback did not provide an authorization code");
        }

        Response tokenResponse = request()
                .contentType(ContentType.URLENC)
                .formParam("grant_type", "authorization_code")
                .formParam("client_id", "joyride-frontend")
                .formParam("code", authorizationCode)
                .formParam("redirect_uri", redirectUri)
                .formParam("code_verifier", codeVerifier)
                .post("/auth/realms/joyride/protocol/openid-connect/token")
                .then()
                .statusCode(200)
                .extract()
                .response();
        return tokenResponse.path("access_token");
    }

    static void captureAuthorizationCode(
            String url, URI expectedRedirect, AtomicReference<String> capturedCode) {
        if (capturedCode.get() != null) {
            return;
        }
        String code = extractPkceCode(url, expectedRedirect);
        if (code != null) {
            capturedCode.compareAndSet(null, code);
        }
    }

    static String extractPkceCode(String url, URI expectedRedirect) {
        if (url == null || url.isBlank()) {
            return null;
        }
        URI candidate;
        try {
            candidate = URI.create(url);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (!expectedRedirect.getScheme().equalsIgnoreCase(candidate.getScheme())
                || !expectedRedirect.getAuthority().equalsIgnoreCase(candidate.getAuthority())
                || !expectedRedirect.getPath().equals(candidate.getPath())) {
            return null;
        }
        String fromQuery = findQueryParam(candidate.getRawQuery(), "code");
        if (fromQuery != null && !fromQuery.isBlank()) {
            return fromQuery;
        }
        String fromFragment = findQueryParam(candidate.getRawFragment(), "code");
        return (fromFragment != null && !fromFragment.isBlank()) ? fromFragment : null;
    }

    static boolean isPkceCallback(String url, URI expectedRedirect) {
        return extractPkceCode(url, expectedRedirect) != null;
    }

    private static String findQueryParam(String rawQuery, String key) {
        if (rawQuery != null) {
            for (String pair : rawQuery.split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && key.equals(pair.substring(0, eq))) {
                    return java.net.URLDecoder.decode(pair.substring(eq + 1), UTF_8);
                }
            }
        }
        return null;
    }

    private static String generateCodeVerifier() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String s256Challenge(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
