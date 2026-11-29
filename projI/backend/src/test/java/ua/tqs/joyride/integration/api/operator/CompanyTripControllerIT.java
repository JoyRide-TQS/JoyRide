package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API of creating pre-planned trips (SCRUM-54): {@code /api/v1/company/trips}, scoped to the operator's company
 * (BR3). Schedule rules are unit-tested in {@code CompanyTripServiceTest} and {@code TripScheduleRulesTest}; here we
 * verify routing, route JSON persistence, ordering, validation, error mapping and security.
 */
@ApiIntegrationTest
@Transactional
class CompanyTripControllerIT {

    private static final String TRIPS = "/api/v1/company/trips";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String START = "2026-12-02T16:00:00Z";
    private static final String END = "2026-12-02T17:30:00Z";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private TripRepository trips;

    private Company companyA;
    private Hub hubA;
    private Hub hubB;
    private Jwt operatorA;
    private Jwt operatorB;

    @BeforeEach
    void setUp() {
        companyA = companies.save(TestData.company());
        Company companyB = companies.save(TestData.company());
        hubA = hub(companyA, "Aveiro Hub");
        hubA.setOpeningHours(LocalTime.of(8, 0));
        hubA.setClosingHours(LocalTime.of(2, 0));
        hubA = hubs.save(hubA);
        hubB = hub(companyB, "Porto Hub");
        operatorA = fixtures.operatorOf(companyA);
        operatorB = fixtures.operatorOf(companyB);
    }

    @Test
    void createsListsSoonestFirstAndShowsTripsOfTheOperatorsCompany() throws Exception {
        Map<String, Object> later = trip();
        later.put("title", "Later");
        later.put("scheduledStart", "2026-12-03T10:00:00Z");
        later.put("scheduledEnd", "2026-12-03T11:00:00Z");
        create(later).andExpect(status().isCreated());

        String response = create(trip())
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", containsString(TRIPS + "/")))
            .andExpect(jsonPath("$.title").value("Ria at sunset"))
            .andExpect(jsonPath("$.hubId").value(hubA.getId().toString()))
            .andExpect(jsonPath("$.route[*].name", contains("Canal Central", "Costa Nova")))
            .andExpect(jsonPath("$.durationMinutes").value(90))
            .andExpect(jsonPath("$.state").value("SCHEDULED"))
            .andExpect(jsonPath("$.vehicleId").value(nullValue()))
            .andExpect(jsonPath("$.driverId").value(nullValue()))
            .andExpect(jsonPath("$.visibleToTourists").value(false))
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(response, "$.id");

        Trip saved = trips.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getCompany().getId()).isEqualTo(companyA.getId());

        mvc.perform(fixtures.as(operatorA, get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].title", contains("Ria at sunset", "Later")));
        mvc.perform(fixtures.as(operatorB, get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(fixtures.as(operatorA, get(TRIPS + "/" + id)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.route[*].name", contains("Canal Central", "Costa Nova")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"title", "hubId", "route", "scheduledStart", "scheduledEnd", "capacity", "pricePerSeat"})
    void refusesTripWithoutARequiredField(String field) throws Exception {
        Map<String, Object> body = trip();
        body.remove(field);

        create(body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors", hasKey(field)));
        assertThat(trips.count()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"capacity, 0", "pricePerSeat, 0", "pricePerSeat, 10.999"})
    void refusesInvalidCapacityOrPrice(String field, String value) throws Exception {
        Map<String, Object> body = trip();
        body.put(field, new BigDecimal(value));

        create(body)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey(field)));
    }

    @Test
    void refusesInvalidRouteAndBlankTitle() throws Exception {
        Map<String, Object> oneStop = trip();
        oneStop.put("route", List.of(stop("Canal Central", 40.6411, -8.6536)));
        create(oneStop)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.route", containsString("departure point and an arrival point")));

        Map<String, Object> badStops = trip();
        badStops.put("title", "   ");
        badStops.put("route", List.of(stop(" ", 40.6411, -8.6536), stop("Costa Nova", 91, -8.7517)));
        create(badStops)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("title")))
            .andExpect(jsonPath("$.errors", hasKey("route[0].name")))
            .andExpect(jsonPath("$.errors", hasKey("route[1].latitude")));
    }

    @Test
    void mapsInvalidScheduleCompanyOwnershipAndNotFound() throws Exception {
        Map<String, Object> badSchedule = trip();
        badSchedule.put("scheduledEnd", "2026-12-02T15:00:00Z");
        create(badSchedule)
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", containsString("scheduled")));

        Map<String, Object> otherHub = trip();
        otherHub.put("hubId", hubB.getId().toString());
        create(otherHub).andExpect(status().isForbidden());

        Map<String, Object> unknownHub = trip();
        unknownHub.put("hubId", UUID.randomUUID().toString());
        create(unknownHub).andExpect(status().isNotFound());

        String id = JsonPath.read(create(trip()).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(fixtures.as(operatorB, get(TRIPS + "/" + id))).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(operatorA, get(TRIPS + "/" + UUID.randomUUID()))).andExpect(status().isNotFound());
    }

    @Test
    void requiresAnOperatorToken() throws Exception {
        mvc.perform(get(TRIPS)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), get(TRIPS))).andExpect(status().isForbidden());
    }

    private ResultActions create(Map<String, Object> body) throws Exception {
        return mvc.perform(fixtures.as(operatorA, post(TRIPS)
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private Map<String, Object> trip() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "Ria at sunset");
        body.put("hubId", hubA.getId().toString());
        body.put("route", List.of(stop("Canal Central", 40.6411, -8.6536), stop("Costa Nova", 40.6119, -8.7517)));
        body.put("scheduledStart", START);
        body.put("scheduledEnd", END);
        body.put("capacity", 20);
        body.put("pricePerSeat", 15.00);
        return body;
    }

    private static Map<String, Object> stop(String name, double latitude, double longitude) {
        Map<String, Object> stop = new LinkedHashMap<>();
        stop.put("name", name);
        stop.put("latitude", latitude);
        stop.put("longitude", longitude);
        return stop;
    }

    private Hub hub(Company company, String name) {
        Hub hub = TestData.hub(company, null);
        hub.setName(name);
        return hubs.save(hub);
    }
}
