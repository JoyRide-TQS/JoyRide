package ua.tqs.joyride.identity.keycloak;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.IdentityProviderException;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.identity.AccountPage;
import ua.tqs.joyride.identity.DirectoryAccount;
import ua.tqs.joyride.identity.NewAccount;
import ua.tqs.joyride.security.Role;

/**
 * Adapter of {@link AccountDirectory} for Keycloak's admin REST API, called as the service account of the
 * {@code joyride-backend} client (realm-management roles {@code manage-users}, {@code view-users},
 * {@code query-users} and {@code view-realm}, given by {@code projI/keycloak/create-users.sh}).
 * <p>
 * Roles are realm roles. Everyone who signs up gets {@code TOURIST} through the realm's default roles
 * ({@code default-roles-joyride}); taking {@code TOURIST} away also removes the default roles, as the admin does in
 * the admin console for operators and admins.
 */
@Component
@EnableConfigurationProperties(KeycloakAdminProperties.class)
public class KeycloakAccountDirectory implements AccountDirectory {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT =
        new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<Map<String, Object>>> JSON_ARRAY =
        new ParameterizedTypeReference<>() { };
    private static final String DEFAULT_ROLES_PREFIX = "default-roles-";
    private static final String USER = "/admin/realms/{realm}/users/{id}";
    private static final String USERS = "/admin/realms/{realm}/users";
    private static final String REALM_ROLE_MAPPINGS = USER + "/role-mappings/realm";
    /** A token is renewed this many seconds before it expires, so it never expires on its way to Keycloak. */
    private static final long TOKEN_MARGIN_SECONDS = 30;

    private final KeycloakAdminProperties properties;
    /** Gets the backend's own tokens. */
    private final RestClient tokenHttp;
    /** Calls the admin API, with the backend's token on every request. */
    private final RestClient http;

    private String accessToken;
    private Instant accessTokenExpiry = Instant.MIN;

    public KeycloakAccountDirectory(KeycloakAdminProperties properties) {
        this.properties = properties;
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build());
        requestFactory.setReadTimeout(properties.readTimeout());
        this.tokenHttp = RestClient.builder()
            .baseUrl(properties.baseUrl())
            .requestFactory(requestFactory)
            .build();
        this.http = tokenHttp.mutate()
            .requestInterceptor((request, body, execution) -> {
                request.getHeaders().setBearerAuth(token());
                return execution.execute(request, body);
            })
            .build();
    }

    @Override
    public String createAccount(NewAccount account) {
        Map<String, Object> representation = new HashMap<>();
        representation.put("username", account.email());
        representation.put("email", account.email());
        representation.put("firstName", account.firstName());
        representation.put("lastName", account.lastName());
        representation.put("enabled", true);
        representation.put("emailVerified", true);
        // A temporary password: Keycloak asks for a new one at the first login (required action UPDATE_PASSWORD)
        representation.put("credentials",
            List.of(Map.of("type", "password", "value", account.temporaryPassword(), "temporary", true)));

        URI location = call("create the account", () -> (http.post().uri(USERS, realm()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(representation)
                .retrieve()
                .toBodilessEntity()
                .getHeaders().getLocation(),
            () -> duplicateEmail(account.email()));
        if (location == null) {
            throw new IdentityProviderException("Keycloak created the account but did not return its id.");
        }
        String path = location.getPath();
        String id = path.substring(path.lastIndexOf('/') + 1);
        try {
            setRoles(id, account.roles());
        } catch (RuntimeException e) {
            deleteAccount(id);
            throw e;
        }
        return id;
    }

    @Override
    public Optional<DirectoryAccount> findAccount(String id) {
        try {
            Map<String, Object> user = (http.get().uri(USER, realm(), id)).retrieve().body(JSON_OBJECT);
            return Optional.ofNullable(user).map(found -> toAccount(found, effectiveRoles(id)));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return Optional.empty();
            }
            throw failure("read the account", e);
        } catch (RestClientException e) {
            throw failure("read the account", e);
        }
    }

    @Override
    public AccountPage listAccounts(String search, int first, int max) {
        // Keycloak matches the start of the email or names; *text* matches anywhere in them
        String text = search == null || search.isBlank() ? "" : "*" + search.strip().replace("*", "") + "*";
        List<Map<String, Object>> users = call("list the accounts", () -> (http.get()
                .uri(uri -> uri.path(USERS)
                    .queryParam("search", text)
                    .queryParam("first", first)
                    .queryParam("max", max)
                    .queryParam("briefRepresentation", true)
                    .build(realm())))
            .retrieve()
            .body(JSON_ARRAY), null);
        Number total = call("count the accounts", () -> (http.get()
                .uri(uri -> uri.path(USERS + "/count").queryParam("search", text).build(realm())))
            .retrieve()
            .body(Integer.class), null);
        List<DirectoryAccount> accounts = new ArrayList<>();
        for (Map<String, Object> user : users == null ? List.<Map<String, Object>>of() : users) {
            String id = (String) user.get("id");
            accounts.add(toAccount(user, effectiveRoles(id)));
        }
        return new AccountPage(accounts, total == null ? accounts.size() : total.longValue());
    }

    @Override
    public void updateProfile(String id, String email, String firstName, String lastName) {
        Map<String, Object> user = fullRepresentation(id);
        user.put("username", email);
        user.put("email", email);
        user.put("firstName", firstName);
        user.put("lastName", lastName);
        replace(id, user, () -> duplicateEmail(email));
    }

    @Override
    public void setRoles(String id, Set<Role> roles) {
        List<Map<String, Object>> direct = directRoles(id);
        Set<Role> effective = effectiveRoles(id);
        List<Map<String, Object>> toAdd = new ArrayList<>();
        List<Map<String, Object>> toRemove = new ArrayList<>();
        for (Role role : Role.values()) {
            boolean wanted = roles.contains(role);
            if (wanted && !effective.contains(role)) {
                toAdd.add(realmRole(role.name()));
            }
            if (!wanted) {
                direct.stream().filter(mapping -> role.name().equals(mapping.get("name"))).forEach(toRemove::add);
            }
        }
        if (!roles.contains(Role.TOURIST)) {
            // TOURIST also comes with the realm's default roles: without them, the account is not a tourist
            direct.stream()
                .filter(mapping -> String.valueOf(mapping.get("name")).startsWith(DEFAULT_ROLES_PREFIX))
                .forEach(toRemove::add);
        }
        if (!toAdd.isEmpty()) {
            call("add roles", () -> (http.post().uri(REALM_ROLE_MAPPINGS, realm(), id))
                .contentType(MediaType.APPLICATION_JSON).body(toAdd).retrieve().toBodilessEntity(), null);
        }
        if (!toRemove.isEmpty()) {
            call("remove roles", () -> (http.method(HttpMethod.DELETE)
                    .uri(REALM_ROLE_MAPPINGS, realm(), id))
                .contentType(MediaType.APPLICATION_JSON).body(toRemove).retrieve().toBodilessEntity(), null);
        }
    }

    @Override
    public void setEnabled(String id, boolean enabled) {
        Map<String, Object> user = fullRepresentation(id);
        user.put("enabled", enabled);
        replace(id, user, null);
        if (!enabled) {
            // A disabled account cannot log in again; ending its sessions also stops its refresh tokens
            call("end the account's sessions", () -> (http.post().uri(USER + "/logout", realm(), id))
                .retrieve().toBodilessEntity(), null);
        }
    }

    @Override
    public void deleteAccount(String id) {
        try {
            (http.delete().uri(USER, realm(), id)).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != HttpStatus.NOT_FOUND.value()) {
                throw failure("delete the account", e);
            }
        } catch (RestClientException e) {
            throw failure("delete the account", e);
        }
    }

    private Map<String, Object> fullRepresentation(String id) {
        Map<String, Object> user = call("read the account",
            () -> (http.get().uri(USER, realm(), id)).retrieve().body(JSON_OBJECT), null);
        if (user == null) {
            throw new IdentityProviderException("Keycloak returned no account " + id + ".");
        }
        // The whole representation is sent back, so attributes such as the birth date are kept
        return new HashMap<>(user);
    }

    private void replace(String id, Map<String, Object> user, Supplier<RuntimeException> onConflict) {
        call("update the account", () -> (http.put().uri(USER, realm(), id))
            .contentType(MediaType.APPLICATION_JSON).body(user).retrieve().toBodilessEntity(), onConflict);
    }

    /** The realm roles given to the account itself (not through composite roles). */
    private List<Map<String, Object>> directRoles(String id) {
        List<Map<String, Object>> mappings = call("read the account's roles",
            () -> (http.get().uri(REALM_ROLE_MAPPINGS, realm(), id)).retrieve().body(JSON_ARRAY), null);
        return mappings == null ? List.of() : mappings;
    }

    private Set<Role> effectiveRoles(String id) {
        List<Map<String, Object>> mappings = call("read the account's roles",
            () -> (http.get().uri(REALM_ROLE_MAPPINGS + "/composite", realm(), id))
                .retrieve().body(JSON_ARRAY), null);
        return toRoles(mappings);
    }

    private Map<String, Object> realmRole(String name) {
        return call("read the role " + name,
            () -> (http.get().uri("/admin/realms/{realm}/roles/{name}", realm(), name))
                .retrieve().body(JSON_OBJECT), null);
    }

    private static Set<Role> toRoles(Collection<Map<String, Object>> mappings) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        if (mappings == null) {
            return roles;
        }
        for (Map<String, Object> mapping : mappings) {
            for (Role role : Role.values()) {
                if (role.name().equals(mapping.get("name"))) {
                    roles.add(role);
                }
            }
        }
        return roles;
    }

    private static DirectoryAccount toAccount(Map<String, Object> user, Set<Role> roles) {
        return new DirectoryAccount(
            (String) user.get("id"),
            (String) user.get("email"),
            (String) user.get("firstName"),
            (String) user.get("lastName"),
            birthDate(user.get("attributes")),
            Boolean.TRUE.equals(user.get("enabled")),
            roles);
    }

    private static LocalDate birthDate(Object attributes) {
        if (!(attributes instanceof Map<?, ?> map) || !(map.get("birthdate") instanceof List<?> values)
                || values.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(String.valueOf(values.get(0)));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static DuplicateResourceException duplicateEmail(String email) {
        return new DuplicateResourceException("An account with the email " + email + " already exists.");
    }

    /**
     * Runs a call to Keycloak. A 409 becomes the exception of {@code onConflict} (when given); any other failure an
     * {@link IdentityProviderException}. A 401 also drops the cached token, so the next call gets a new one.
     */
    private <T> T call(String action, Supplier<T> request, Supplier<RuntimeException> onConflict) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            if (onConflict != null && e.getStatusCode().value() == HttpStatus.CONFLICT.value()) {
                throw onConflict.get();
            }
            throw failure(action, e);
        } catch (RestClientException e) {
            throw failure(action, e);
        }
    }

    private IdentityProviderException failure(String action, RestClientException e) {
        if (e instanceof RestClientResponseException response) {
            HttpStatusCode status = response.getStatusCode();
            if (status.value() == HttpStatus.UNAUTHORIZED.value()) {
                forgetToken();
            }
            return new IdentityProviderException(
                "Keycloak could not " + action + " (HTTP " + status.value() + "): " + response.getResponseBodyAsString(),
                e);
        }
        return new IdentityProviderException("Keycloak could not " + action + ": " + e.getMessage(), e);
    }

    private synchronized String token() {
        if (accessToken != null && Instant.now().isBefore(accessTokenExpiry)) {
            return accessToken;
        }
        if (!properties.hasClientSecret()) {
            throw new IdentityProviderException("No client secret for Keycloak's admin API: set "
                + "joyride.keycloak.admin.client-secret (JOYRIDE_BACKEND_CLIENT_SECRET).");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", properties.clientId());
        form.add("client_secret", properties.clientSecret());
        Map<String, Object> response;
        try {
            response = tokenHttp.post()
                .uri("/realms/{realm}/protocol/openid-connect/token", realm())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(JSON_OBJECT);
        } catch (RestClientException e) {
            throw failure("issue a token for the backend", e);
        }
        if (response == null || !(response.get("access_token") instanceof String token)) {
            throw new IdentityProviderException("Keycloak issued no token for the backend.");
        }
        long expiresIn = response.get("expires_in") instanceof Number seconds ? seconds.longValue() : 60;
        accessToken = token;
        accessTokenExpiry = Instant.now().plusSeconds(Math.max(0, expiresIn - TOKEN_MARGIN_SECONDS));
        return accessToken;
    }

    private synchronized void forgetToken() {
        accessToken = null;
        accessTokenExpiry = Instant.MIN;
    }

    private String realm() {
        return properties.realm();
    }
}
