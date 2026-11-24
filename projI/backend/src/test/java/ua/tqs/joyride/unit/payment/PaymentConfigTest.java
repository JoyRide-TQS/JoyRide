package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ua.tqs.joyride.adapter.payment.FakePaymentGatewayAdapter;
import ua.tqs.joyride.adapter.payment.StripePaymentAdapter;
import ua.tqs.joyride.config.PaymentConfig;
import ua.tqs.joyride.config.StripeProperties;

/**
 * The application has exactly one payment gateway (SCRUM-62), the one joyride.payments.gateway names; a misspelled
 * name stops it from starting, with a message that says what is wrong. No request is sent to Stripe.
 */
class PaymentConfigTest {

    /** Made up for this test; not a Stripe key. */
    private static final StripeProperties TEST_MODE = new StripeProperties("sk_test_config_test_only", null,
            "http://localhost:1", null, null);

    private final PaymentConfig config = new PaymentConfig();

    @Test
    void fakeIsTheGatewayThatNeverLeavesTheBackend() {
        assertThat(config.paymentGateway("fake", TEST_MODE)).isInstanceOf(FakePaymentGatewayAdapter.class);
    }

    @Test
    void stripeIsStripesAdapter() {
        assertThat(config.paymentGateway("stripe", TEST_MODE)).isInstanceOf(StripePaymentAdapter.class);
    }

    /** As written in .env, with stray spaces or capitals. */
    @Test
    void theNameIsReadWithoutSpacesOrCase() {
        assertThat(config.paymentGateway(" Stripe ", TEST_MODE)).isInstanceOf(StripePaymentAdapter.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"paypal", "", "fakes"})
    void anUnknownGatewayStopsTheApplication(String gateway) {
        assertThatThrownBy(() -> config.paymentGateway(gateway, TEST_MODE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("fake or stripe")
                .hasMessageContaining("\"" + gateway + "\"");
    }

    /** JoyRide never moves real money: Stripe with a live key does not start. */
    @Test
    void stripeWithALiveKeyStopsTheApplication() {
        StripeProperties live = new StripeProperties("sk_live_config_test_only", null, null, null, null);

        assertThatThrownBy(() -> config.paymentGateway("stripe", live))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test-mode");
    }
}
