package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import ua.tqs.joyride.adapter.email.EmailJsReceiptAdapter;
import ua.tqs.joyride.adapter.email.FakeReceiptEmailAdapter;
import ua.tqs.joyride.config.EmailConfig;
import ua.tqs.joyride.config.EmailJsProperties;

/** SCRUM-279: the application has exactly one email gateway; a bad setting stops it from starting. */
class EmailConfigTest {

    /** Made up for this test; not EmailJS ids or keys. */
    private static final EmailJsProperties COMPLETE = new EmailJsProperties("service_test", "template_test",
            "public_test_only", "private_test_only", "http://localhost:1", null, null, null);

    private final EmailConfig config = new EmailConfig();

    @Test
    void fakeIsTheGatewayThatSendsNothing() {
        assertThat(config.receiptEmailGateway("fake", COMPLETE)).isInstanceOf(FakeReceiptEmailAdapter.class);
    }

    @Test
    void emailJsIsReadWithoutSpacesOrCase() {
        assertThat(config.receiptEmailGateway(" EmailJS ", COMPLETE)).isInstanceOf(EmailJsReceiptAdapter.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"smtp", ""})
    void anUnknownGatewayStopsTheApplication(String gateway) {
        assertThatThrownBy(() -> config.receiptEmailGateway(gateway, COMPLETE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("fake or emailjs");
    }

    @ParameterizedTest(name = "service \"{0}\", template \"{1}\", public \"{2}\", private \"{3}\"")
    @CsvSource({"'', t, p, k", "s, '', p, k", "s, t, '', k", "s, t, p, ''"})
    void emailJsWithoutOneOfItsSettingsStopsTheApplication(String service, String template, String publicKey,
            String privateKey) {
        EmailJsProperties incomplete = new EmailJsProperties(service, template, publicKey, privateKey,
                "http://localhost:1", null, null, null);

        assertThatThrownBy(() -> config.receiptEmailGateway("emailjs", incomplete))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("EMAILJS_PRIVATE_KEY");
    }

    @Test
    void theSettingsNeverPrintTheKeys() {
        assertThat(COMPLETE.toString()).doesNotContain("public_test_only", "private_test_only");
    }
}
