package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ua.tqs.joyride.entity.payment.PaymentChannel;
import ua.tqs.joyride.entity.payment.PaymentMethodType;

class PaymentMethodTypeTest {

    @ParameterizedTest
    @CsvSource({
        "CASH, IN_PERSON",
        "CARD_IN_PERSON, IN_PERSON",
        "CARD, ONLINE",
        "MB_WAY, ONLINE"
    })
    void eachMethodBelongsToItsChannel(PaymentMethodType method, PaymentChannel expected) {
        assertThat(method.getChannel()).isEqualTo(expected);
    }
}
