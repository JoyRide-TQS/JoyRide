package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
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

import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API of driver registration (SCRUM-53): {@code /api/v1/drivers}, scoped to the operator's company (BR3).
 * Business rules are unit-tested in {@code DriverServiceTest}; here we verify routing, persistence, validation,
 * error mapping and security. "Today" is 2026-12-01 (from {@code ApiTestConfiguration.NOW}).
 */
@ApiIntegrationTest
@Transactional
class DriverControllerIT {

    private static final String DRIVERS = "/api/v1/drivers";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private UserRepository users;

    private Company companyA;
    private Company companyB;
    private Jwt operatorA;

    @BeforeEach
    void setUp() {
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        operatorA = fixtures.operatorOf(companyA);
    }

    @Test
    void registersADriverInTheOperatorsCompanyWithoutCreatingAUser() throws Exception {
        long usersBefore = users.count();

        String body = register(registration())
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", containsString(DRIVERS + "/")))
            .andExpect(jsonPath("$.firstName").value("Ana"))
            .andExpect(jsonPath("$.lastName").value("Sample"))
            .andExpect(jsonPath("$.licenceNumber").value("AV-123456"))
            .andExpect(jsonPath("$.licenceCategories", contains("B", "D")))
            .andExpect(jsonPath("$.licenceExpiry").value("2030-12-31"))
            .andExpect(jsonPath("$.licenceExpired").value(false))
            .andExpect(jsonPath("$", not(hasKey("email"))))
            .andExpect(jsonPath("$", not(hasKey("userId"))))
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        assertThat(drivers.findById(UUID.fromString(id)).orElseThrow().getCompany().getId())
            .isEqualTo(companyA.getId());
        assertThat(users.count()).isEqualTo(usersBefore);

        mvc.perform(fixtures.as(operatorA, get(DRIVERS + "/" + id)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.licenceNumber").value("AV-123456"));
    }

    @Test
    void listsOnlyTheOperatorsCompanysDriversSortedByNameWithExpiryFlag() throws Exception {
        drivers.save(driver(companyA, "Rui", "Sample", "AV-000001", TODAY));
        drivers.save(driver(companyA, "Eva", "Example", "AV-000002", TODAY.minusDays(1)));
        drivers.save(driver(companyB, "Ivo", "Abacus", "PT-000001", TODAY.plusYears(1)));

        mvc.perform(fixtures.as(operatorA, get(DRIVERS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].licenceNumber", contains("AV-000002", "AV-000001")))
            .andExpect(jsonPath("$[*].licenceExpired", contains(true, false)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"firstName", "lastName", "licenceNumber", "licenceCategories", "licenceExpiry"})
    void refusesRegistrationWithoutARequiredField(String field) throws Exception {
        Map<String, Object> body = registration();
        body.remove(field);

        register(body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors", hasKey(field)));
        assertThat(drivers.count()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "firstName, '   '",
        "licenceNumber, '   '",
        "licenceExpiry, 31/12/2030"
    })
    void refusesInvalidFieldValues(String field, String value) throws Exception {
        Map<String, Object> body = registration();
        body.put(field, value);

        register(body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
        assertThat(drivers.count()).isZero();
    }

    @Test
    void refusesEmptyOrUnknownLicenceCategories() throws Exception {
        Map<String, Object> empty = registration();
        empty.put("licenceCategories", List.of());
        register(empty).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors", hasKey("licenceCategories")));

        Map<String, Object> unknown = registration();
        unknown.put("licenceCategories", List.of("D", "pesados"));
        register(unknown).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("licenceCategories")));
    }

    @Test
    void mapsDuplicateLicenceExpiredLicenceOwnershipAndNotFound() throws Exception {
        register(registration()).andExpect(status().isCreated());

        // 409: duplicate licence in same company
        Map<String, Object> duplicate = registration();
        duplicate.put("licenceNumber", " av-123456 ");
        register(duplicate)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail", containsString("already registered")));

        // 422: expired licence
        Map<String, Object> expired = registration();
        expired.put("licenceNumber", "AV-999999");
        expired.put("licenceExpiry", TODAY.minusDays(1).toString());
        register(expired)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("expired")));

        // 403 / 404
        Driver theirs = drivers.save(driver(companyB, "Ivo", "Abacus", "PT-000001", TODAY.plusYears(1)));
        mvc.perform(fixtures.as(operatorA, get(DRIVERS + "/" + theirs.getId()))).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(operatorA, get(DRIVERS + "/" + UUID.randomUUID()))).andExpect(status().isNotFound());
    }

    @Test
    void requiresAnOperatorToken() throws Exception {
        mvc.perform(get(DRIVERS)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), get(DRIVERS))).andExpect(status().isForbidden());
    }

    private ResultActions register(Map<String, Object> body) throws Exception {
        return mvc.perform(fixtures.as(operatorA, post(DRIVERS)
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private static Map<String, Object> registration() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("firstName", "Ana");
        body.put("lastName", "Sample");
        body.put("licenceNumber", "AV-123456");
        body.put("licenceCategories", List.of("B", "D"));
        body.put("licenceExpiry", "2030-12-31");
        return body;
    }

    private static Driver driver(Company company, String firstName, String lastName, String licenceNumber,
            LocalDate expiry) {
        Driver driver = TestData.driver(company);
        driver.setFname(firstName);
        driver.setLname(lastName);
        driver.setLicenceNumber(licenceNumber);
        driver.setLicenceExpiry(expiry);
        return driver;
    }
}
