package ua.tqs.joyride.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AdminHealthPatternTest {

    @ParameterizedTest(name = "answering row text [{0}]")
    @ValueSource(strings = {
        "Backend APIUpfor 1 min0 ms now95% under 0 msNone",
        "DatabaseDegradedfor 12 s2410 ms now95% under 2500 msNone",
        "KeycloakUp for 45 s18 ms now95% under 25 msNone"
    })
    @DisplayName("Matches Up and Degraded component rows when Playwright concatenates table cell textContent")
    void matchesAnsweringComponentRows(String rowTextContent) {
        assertThat(AdminManagementJourneyE2EIT.ANSWERING_COMPONENT.matcher(rowTextContent).find()).isTrue();
    }

    @ParameterizedTest(name = "unhealthy row text [{0}]")
    @ValueSource(strings = {
        "Payment gatewayDownfor 30 s— nowNo answers yet1 outage · 30 s downConnection refused",
        "KeycloakUnknownfor 0 s…None"
    })
    @DisplayName("Rejects Down and Unknown component rows")
    void rejectsDownAndUnknownComponentRows(String rowTextContent) {
        assertThat(AdminManagementJourneyE2EIT.ANSWERING_COMPONENT.matcher(rowTextContent).find()).isFalse();
    }
}
