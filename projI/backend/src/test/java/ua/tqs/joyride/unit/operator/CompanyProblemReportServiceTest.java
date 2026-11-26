package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.dto.operator.CompanyProblemReportResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.ProblemReport;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.tourist.ProblemReportRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.operator.CompanyProblemReportService;

/**
 * The problems tourists reported with the vehicles of the operator's company (SCRUM-65, AC1; BR3), with the repository
 * mocked.
 */
@ExtendWith(MockitoExtension.class)
class CompanyProblemReportServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final UUID OPERATOR_ID = UUID.randomUUID();
    private static final UUID COMPANY_ID = UUID.randomUUID();

    @Mock
    private ProblemReportRepository reports;

    @Mock
    private CurrentUserProvider currentUser;

    private CompanyProblemReportService service;

    @BeforeEach
    void setUp() {
        service = new CompanyProblemReportService(reports, currentUser);
    }

    @Test
    void listsTheReportsOfMyCompanyInTheOrderOfTheRepository() {
        logInAsOperatorOf(COMPANY_ID);
        ProblemReport newer = report("Flat tyre", NOW);
        ProblemReport older = report("Broken seat", NOW.minusSeconds(60));
        when(reports.findAllOfCompany(COMPANY_ID)).thenReturn(List.of(newer, older));
        when(reports.findIdsReadBy(OPERATOR_ID)).thenReturn(Set.of(older.getId()));

        assertThat(service.list()).containsExactly(expected(newer, false), expected(older, true));
    }

    @Test
    void anEmptyListWhenNothingWasReported() {
        logInAsOperatorOf(COMPANY_ID);
        when(reports.findAllOfCompany(COMPANY_ID)).thenReturn(List.of());

        assertThat(service.list()).isEmpty();
    }

    /** An operator an admin has not given a company to yet. */
    @Test
    void aUserWithoutACompanyIsForbidden() {
        logInAsOperatorOf(null);

        assertThatThrownBy(() -> service.list()).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(reports);
    }

    @Test
    void marksAReportAsReadByMe() {
        logInAsOperatorOf(COMPANY_ID);
        ProblemReport report = report("Flat tyre", NOW);
        when(reports.findById(report.getId())).thenReturn(Optional.of(report));

        service.markRead(report.getId());

        verify(reports).markRead(report.getId(), OPERATOR_ID);
    }

    /** BR3. */
    @Test
    void aReportOfAnotherCompanyCannotBeMarkedAsRead() {
        logInAsOperatorOf(UUID.randomUUID());
        ProblemReport report = report("Flat tyre", NOW);
        UUID id = report.getId();
        when(reports.findById(id)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> service.markRead(id)).isInstanceOf(ForbiddenException.class);
        verify(reports, never()).markRead(any(), any());
    }

    @Test
    void anUnknownReportIsNotFound() {
        logInAsOperatorOf(COMPANY_ID);
        UUID unknown = UUID.randomUUID();
        when(reports.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRead(unknown)).isInstanceOf(ResourceNotFoundException.class);
        verify(reports, never()).markRead(any(), any());
    }

    // ----- Helpers -----

    private void logInAsOperatorOf(UUID companyId) {
        when(currentUser.currentUser()).thenReturn(new CurrentUser(OPERATOR_ID, companyId,
                Set.of(Role.OPERATOR)));
    }

    private static CompanyProblemReportResponse expected(ProblemReport report, boolean read) {
        Trip trip = report.getBooking().getTrip();
        return new CompanyProblemReportResponse(report.getId(), report.getVehicle().getId(), "BUS-01", "BK-1",
                trip.getId(), "Ria at dawn", report.getDescription(), report.getCreatedAt(), read);
    }

    private static ProblemReport report(String description, Instant at) {
        Vehicle vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", UUID.randomUUID());
        vehicle.setCode("BUS-01");
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", COMPANY_ID);
        vehicle.setCompany(company);
        // The trip got another vehicle later: the report keeps its own
        Vehicle other = new Vehicle();
        ReflectionTestUtils.setField(other, "id", UUID.randomUUID());
        other.setCode("BUS-02");
        Trip trip = new Trip();
        ReflectionTestUtils.setField(trip, "id", UUID.randomUUID());
        trip.setTitle("Ria at dawn");
        trip.setVehicle(other);
        Booking booking = new Booking();
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        booking.setCode("BK-1");
        booking.setTrip(trip);

        ProblemReport report = new ProblemReport();
        ReflectionTestUtils.setField(report, "id", UUID.randomUUID());
        report.setVehicle(vehicle);
        report.setBooking(booking);
        report.setDescription(description);
        report.setCreatedAt(at);
        return report;
    }
}
