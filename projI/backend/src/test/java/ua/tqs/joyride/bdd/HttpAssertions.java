package ua.tqs.joyride.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import io.restassured.response.Response;

/** Checks of HTTP responses shared by the step classes. */
public final class HttpAssertions {

    private HttpAssertions() {
    }

    /** Checks the status of a response; a failure shows the response's body. */
    public static void assertStatus(Response response, int status) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(status);
    }
}
