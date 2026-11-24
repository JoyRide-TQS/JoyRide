package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.service.payment.PaymentSplit;

/**
 * BR25: an itinerary payment is split by company, and the parts add up exactly to the total paid.
 */
class PaymentSplitTest {

    private final Company riaTours = company("Ria Tours");
    private final Company tukAveiro = company("Tuk Aveiro");
    private final Company costaNovaGo = company("Costa Nova Go");

    /** The example of BR25 (and of the Gherkin scenario): €10.00 across 3 companies, to the cent. */
    @Test
    void splitsTenEurosAcrossThreeCompaniesToTheCent() {
        List<Booking> bookings = List.of(booking(riaTours, "2.00"), booking(tukAveiro, "3.33"),
                booking(riaTours, "1.33"), booking(costaNovaGo, "3.34"));

        Map<UUID, BigDecimal> parts = PaymentSplit.byCompany(PaymentSplit.allocate(payment("10.00"), bookings));

        assertThat(parts).containsOnlyKeys(riaTours.getId(), tukAveiro.getId(), costaNovaGo.getId());
        assertThat(parts.get(riaTours.getId())).isEqualByComparingTo("3.33");
        assertThat(parts.get(tukAveiro.getId())).isEqualByComparingTo("3.33");
        assertThat(parts.get(costaNovaGo.getId())).isEqualByComparingTo("3.34");
        assertThat(sum(parts.values().stream().toList())).isEqualByComparingTo("10.00");
    }

    @Test
    void allocatesEachBookingsPriceToTheCompanyOfItsTrip() {
        Payment payment = payment("12.50");
        Booking canal = booking(riaTours, "10.00");
        Booking tuktuk = booking(tukAveiro, "2.50");

        List<PaymentAlloc> allocations = PaymentSplit.allocate(payment, List.of(canal, tuktuk));

        assertThat(allocations).hasSize(2);
        assertThat(allocations).allSatisfy(allocation -> {
            assertThat(allocation.getPayment()).isSameAs(payment);
            assertThat(allocation.getPurpose()).isEqualTo(PaymentSplit.BOOKING_PURPOSE);
        });
        assertThat(allocations.get(0).getBooking()).isSameAs(canal);
        assertThat(allocations.get(0).getCompany()).isSameAs(riaTours);
        assertThat(allocations.get(0).getAmount()).isEqualByComparingTo("10.00");
        assertThat(allocations.get(1).getBooking()).isSameAs(tuktuk);
        assertThat(allocations.get(1).getCompany()).isSameAs(tukAveiro);
        assertThat(allocations.get(1).getAmount()).isEqualByComparingTo("2.50");
    }

    @Test
    void aSingleBookingGoesWhollyToItsCompany() {
        Map<UUID, BigDecimal> parts = PaymentSplit.byCompany(
                PaymentSplit.allocate(payment("30.00"), List.of(booking(riaTours, "30.00"))));

        assertThat(parts).containsOnlyKeys(riaTours.getId());
        assertThat(parts.get(riaTours.getId())).isEqualByComparingTo("30.00");
    }

    @Test
    void partsAreListedInTheOrderTheCompaniesFirstAppear() {
        List<Booking> bookings = List.of(booking(costaNovaGo, "1.00"), booking(riaTours, "1.00"),
                booking(costaNovaGo, "1.00"), booking(tukAveiro, "1.00"));

        Map<UUID, BigDecimal> parts = PaymentSplit.byCompany(PaymentSplit.allocate(payment("4.00"), bookings));

        assertThat(parts.keySet()).containsExactly(costaNovaGo.getId(), riaTours.getId(), tukAveiro.getId());
    }

    /** Prices that do not divide evenly, single cents and large amounts: never a cent lost or created. */
    @ParameterizedTest
    @ValueSource(strings = {
        "3.33 3.33 3.34",
        "0.01 0.01 0.01",
        "19.99 0.01",
        "0.10 0.20 0.30 0.40",
        "999.99 1234.56 0.07"
    })
    void thePartsAlwaysAddUpExactlyToTheTotal(String prices) {
        List<Company> companies = List.of(riaTours, tukAveiro, costaNovaGo, company("Fourth"));
        List<BigDecimal> amounts = Arrays.stream(prices.split(" ")).map(BigDecimal::new).toList();
        List<Booking> bookings = new ArrayList<>();
        for (int i = 0; i < amounts.size(); i++) {
            bookings.add(booking(companies.get(i % companies.size()), amounts.get(i).toPlainString()));
        }
        BigDecimal total = sum(amounts);

        Map<UUID, BigDecimal> parts = PaymentSplit.byCompany(
                PaymentSplit.allocate(payment(total.toPlainString()), bookings));

        assertThat(sum(parts.values().stream().toList())).isEqualByComparingTo(total);
    }

    /** A guard: the amount charged must be exactly what the companies get. */
    @Test
    void refusesWhenThePricesDoNotAddUpToTheAmountPaid() {
        List<Booking> bookings = List.of(booking(riaTours, "3.33"), booking(tukAveiro, "3.33"));

        assertThatThrownBy(() -> PaymentSplit.allocate(payment("6.67"), bookings))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesAPaymentWithoutBookings() {
        Payment payment = payment("10.00");
        List<Booking> none = List.of();

        assertThatThrownBy(() -> PaymentSplit.allocate(payment, none))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ----- Helpers -----

    private static Payment payment(String amount) {
        Payment payment = new Payment();
        payment.setAmount(new BigDecimal(amount));
        return payment;
    }

    private static Booking booking(Company company, String price) {
        Trip trip = new Trip();
        trip.setCompany(company);
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setPrice(new BigDecimal(price));
        return booking;
    }

    private static Company company(String name) {
        Company company = new Company();
        company.setName(name);
        ReflectionTestUtils.setField(company, "id", UUID.randomUUID());
        return company;
    }

    private static BigDecimal sum(List<BigDecimal> amounts) {
        return amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
