package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API of hub management (SCRUM-50): {@code /api/v1/hubs}, scoped to the operator's company. Business rules are
 * unit-tested in {@code HubServiceTest}; here we verify routing, persistence, validation, error mapping and security.
 */
@ApiIntegrationTest
@Transactional
class HubControllerIT {

    private static final String HUBS = "/api/v1/hubs";
    private static final String PROBLEM_JSON = "application/problem+json";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private VehicleRepository vehicles;

    private Company companyA;
    private Jwt operatorA;
    private Jwt operatorB;

    @BeforeEach
    void setUp() {
        companyA = companies.save(TestData.company());
        Company companyB = companies.save(TestData.company());
        operatorA = fixtures.operatorOf(companyA);
        operatorB = fixtures.operatorOf(companyB);
    }

    @Test
    void registersListsShowsAndEditsAHubInTheOperatorsCompany() throws Exception {
        String body = mvc.perform(fixtures.as(operatorA, post(HUBS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(hubJson("Aveiro Hub", 10, "09:00", "19:00"))))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", org.hamcrest.Matchers.containsString(HUBS + "/")))
            .andExpect(jsonPath("$.name").value("Aveiro Hub"))
            .andExpect(jsonPath("$.maxVehicles").value(10))
            .andExpect(jsonPath("$.openingHours").value("09:00"))
            .andExpect(jsonPath("$.closingHours").value("19:00"))
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        assertThat(hubs.findById(UUID.fromString(id)).orElseThrow().getCompany().getId()).isEqualTo(companyA.getId());

        mvc.perform(fixtures.as(operatorA, get(HUBS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].name", contains("Aveiro Hub")));
        mvc.perform(fixtures.as(operatorB, get(HUBS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(fixtures.as(operatorA, put(HUBS + "/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(hubJson("Ilhavo Hub", 12, "08:30", "20:00"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Ilhavo Hub"))
            .andExpect(jsonPath("$.maxVehicles").value(12));

        mvc.perform(fixtures.as(operatorA, get(HUBS + "/" + id)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Ilhavo Hub"));
    }

    @Test
    void refusesAnInvalidHubAndListsEveryInvalidField() throws Exception {
        String invalid = """
            {"name": " ", "address": "1 Synthetic Street", "latitude": 91, "longitude": -181,
            "maxVehicles": 0, "openingHours": null, "closingHours": "19:00"}
            """;

        mvc.perform(fixtures.as(operatorA, post(HUBS).contentType(MediaType.APPLICATION_JSON).content(invalid)))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors", hasKey("name")))
            .andExpect(jsonPath("$.errors", hasKey("latitude")))
            .andExpect(jsonPath("$.errors", hasKey("longitude")))
            .andExpect(jsonPath("$.errors", hasKey("maxVehicles")))
            .andExpect(jsonPath("$.errors", hasKey("openingHours")));

        assertThat(hubs.count()).isZero();
    }

    @Test
    void refusesDuplicateNameAndInvalidBusinessRules() throws Exception {
        String id = createHub("Aveiro Hub", 10, "09:00", "19:00");
        Hub hub = hubs.findById(UUID.fromString(id)).orElseThrow();
        vehicles.save(TestData.vehicle(companyA, hub));
        vehicles.save(TestData.vehicle(companyA, hub));

        // 409: duplicate name in company (case-insensitive)
        mvc.perform(fixtures.as(operatorA, post(HUBS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(hubJson("AVEIRO HUB", 5, "09:00", "19:00"))))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

        // 422: equal opening/closing hours
        mvc.perform(fixtures.as(operatorA, put(HUBS + "/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(hubJson("Aveiro Hub", 10, "10:00", "10:00"))))
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

        // 422: maxVehicles below current fleet at hub
        mvc.perform(fixtures.as(operatorA, put(HUBS + "/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(hubJson("Aveiro Hub", 1, "09:00", "19:00"))))
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

        assertThat(hubs.findById(hub.getId()).orElseThrow().getMaxVehicles()).isEqualTo(10);
    }

    @Test
    void enforcesCompanyOwnershipAndNotFound() throws Exception {
        String id = createHub("Aveiro Hub", 10, "09:00", "19:00");

        mvc.perform(fixtures.as(operatorB, get(HUBS + "/" + id)))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
        mvc.perform(fixtures.as(operatorB, put(HUBS + "/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(hubJson("Taken Hub", 1, "10:00", "11:00"))))
            .andExpect(status().isForbidden());
        mvc.perform(fixtures.as(operatorA, get(HUBS + "/" + UUID.randomUUID())))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

        assertThat(hubs.findById(UUID.fromString(id)).orElseThrow().getName()).isEqualTo("Aveiro Hub");
    }

    @Test
    void requiresAnOperatorToken() throws Exception {
        mvc.perform(get(HUBS)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), get(HUBS))).andExpect(status().isForbidden());
    }

    private String createHub(String name, int maxVehicles, String opening, String closing) throws Exception {
        String body = mvc.perform(fixtures.as(operatorA, post(HUBS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(hubJson(name, maxVehicles, opening, closing))))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    static String hubJson(String name, int maxVehicles, String opening, String closing) {
        return """
            {"name": "%s", "address": "1 Synthetic Street", "latitude": 40.640600, "longitude": -8.653800,
            "maxVehicles": %d, "openingHours": "%s", "closingHours": "%s"}
            """.formatted(name, maxVehicles, opening, closing);
    }
}
