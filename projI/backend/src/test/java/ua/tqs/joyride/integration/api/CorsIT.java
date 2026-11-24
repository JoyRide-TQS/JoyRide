package ua.tqs.joyride.integration.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import ua.tqs.joyride.config.SecurityConfig;

/**
 * The web UI's origin (joyride.cors.allowed-origins, http://localhost:3000 by default) may call /api/**;
 * other origins may not. Preflight requests carry no token, so they are answered before authentication.
 */
@WebMvcTest(CorsIT.PingController.class)
@Import({SecurityConfig.class, CorsIT.PingController.class})
class CorsIT {

    private static final String FRONTEND = "http://localhost:3000";
    private static final String OTHER_SITE = "https://other-site.example";

    @Autowired
    private MockMvc mvc;

    @Test
    void preflightFromTheWebUiIsAllowed() throws Exception {
        mvc.perform(options("/api/v1/ping")
                .header(HttpHeaders.ORIGIN, FRONTEND)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.POST.name())
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, HttpHeaders.AUTHORIZATION))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND))
            .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, HttpHeaders.AUTHORIZATION))
            .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void requestFromTheWebUiCanReadTheLocationHeader() throws Exception {
        mvc.perform(get("/api/v1/ping").header(HttpHeaders.ORIGIN, FRONTEND).with(jwt()))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND))
            .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.LOCATION));
    }

    @Test
    void preflightFromAnotherOriginIsRejected() throws Exception {
        mvc.perform(options("/api/v1/ping")
                .header(HttpHeaders.ORIGIN, OTHER_SITE)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.GET.name()))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void requestFromAnotherOriginIsRejected() throws Exception {
        mvc.perform(get("/api/v1/ping").header(HttpHeaders.ORIGIN, OTHER_SITE).with(jwt()))
            .andExpect(status().isForbidden());
    }

    /** Test-only endpoint; nested, so the application never scans it. */
    @RestController
    static class PingController {

        @GetMapping("/api/v1/ping")
        ResponseEntity<Void> ping() {
            return ResponseEntity.ok().header(HttpHeaders.LOCATION, "/api/v1/ping").build();
        }
    }
}
