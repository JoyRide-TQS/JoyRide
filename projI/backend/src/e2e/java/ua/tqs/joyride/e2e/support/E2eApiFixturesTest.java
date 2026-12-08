package ua.tqs.joyride.e2e.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class E2eApiFixturesTest {

    private static final URI EXPECTED_REDIRECT = URI.create("http://localhost/");

    static Stream<Arguments> validCallbacks() {
        return Stream.of(
                Arguments.of(
                        "http://localhost/?session_state=111&iss=http%3A%2F%2Flocalhost%2Fauth%2Frealms%2Fjoyride&code=abc.def.123",
                        "abc.def.123"),
                Arguments.of(
                        "http://localhost/?code=url%2Bencoded%2Fcode",
                        "url+encoded/code"),
                Arguments.of(
                        "http://localhost/#state=xyz&session_state=111&code=fragment.code.456",
                        "fragment.code.456"));
    }

    @ParameterizedTest(name = "callback URL [{0}] -> code [{1}]")
    @MethodSource("validCallbacks")
    @DisplayName("Extracts PKCE authorization code from redirected query or fragment callback URLs")
    void extractsPkceCodeFromValidCallbacks(String callbackUrl, String expectedCode) {
        assertThat(E2eApiFixtures.isPkceCallback(callbackUrl, EXPECTED_REDIRECT)).isTrue();
        assertThat(E2eApiFixtures.extractPkceCode(callbackUrl, EXPECTED_REDIRECT)).isEqualTo(expectedCode);
    }

    @ParameterizedTest(name = "non-callback URL [{0}]")
    @ValueSource(strings = {
        "",
        "about:blank",
        "http://localhost/",
        "http://localhost/?session_state=111&code=",
        "http://localhost/auth/realms/joyride/login-actions/authenticate?code=session-action",
        "http://evil.example.test/?code=stolen"
    })
    @DisplayName("Ignores URLs that do not match the expected redirect origin, path or non-blank code")
    void ignoresNonCallbackUrls(String url) {
        assertThat(E2eApiFixtures.isPkceCallback(url, EXPECTED_REDIRECT)).isFalse();
        assertThat(E2eApiFixtures.extractPkceCode(url, EXPECTED_REDIRECT)).isNull();
    }

    @Test
    @DisplayName("Captures the first redirected PKCE authorization code even when page.route does not fire on HTTP 302")
    void capturesFirstAuthorizationCodeFromNavigatedUrl() {
        AtomicReference<String> captured = new AtomicReference<>();

        E2eApiFixtures.captureAuthorizationCode(
                "http://localhost/auth/realms/joyride/login-actions/authenticate?execution=123",
                EXPECTED_REDIRECT,
                captured);
        assertThat(captured.get()).isNull();

        E2eApiFixtures.captureAuthorizationCode(
                "http://localhost/?session_state=s1&code=first-auth-code",
                EXPECTED_REDIRECT,
                captured);
        E2eApiFixtures.captureAuthorizationCode(
                "http://localhost/?session_state=s1&code=second-auth-code",
                EXPECTED_REDIRECT,
                captured);

        assertThat(captured.get()).isEqualTo("first-auth-code");
    }
}
