package com.example.habittracker;

import com.example.habittracker.repository.HabitRepository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestOidcConfiguration.class)
class HabitApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HabitRepository repository;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void clearRepository() {
        repository.deleteAll();
    }

    @Test
    void createsAndRetrievesHabit() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Read\",\"description\":\"Read 10 pages\",\"frequency\":\"DAILY\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Read"));

        mockMvc.perform(get("/api/habits").with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Read"));
    }

    @Test
    void completesUpdatesDeactivatesAndDeletesHabit() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Walk\",\"frequency\":\"DAILY\"}"))
                .andExpect(status().isCreated());

        Long id = repository.findAllByOwnerIdOrderByIdAsc("alice").get(0).getId();

        mockMvc.perform(post("/api/habits/{id}/complete", id)
                        .with(user("alice"))
                        .with(csrf())
                        .param("date", LocalDate.now(ZoneId.systemDefault()).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStreak").value(1));

        mockMvc.perform(get("/api/habits/{id}/stats", id).with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCompletions").value(1))
                .andExpect(jsonPath("$.last7DaysCompletionRate").value(14.3));

        mockMvc.perform(put("/api/habits/{id}", id)
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Walk daily\",\"frequency\":\"WEEKLY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Walk daily"))
                .andExpect(jsonPath("$.frequency").value("WEEKLY"));

        mockMvc.perform(patch("/api/habits/{id}/active", id)
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(delete("/api/habits/{id}", id).with(user("alice")).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/habits/{id}", id).with(user("alice")))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsBlankHabitName() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \",\"frequency\":\"DAILY\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("name: name is required"));
    }

    @Test
    void rejectsMissingActiveFieldWithoutChangingHabit() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Walk\"}"))
                .andExpect(status().isCreated());

        Long id = repository.findAllByOwnerIdOrderByIdAsc("alice").get(0).getId();
        mockMvc.perform(patch("/api/habits/{id}/active", id)
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/habits/{id}", id).with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void malformedJsonIsReportedAsBadRequest() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void doesNotAllowArbitraryCrossOriginAccess() throws Exception {
        mockMvc.perform(get("/api/habits")
                        .with(user("alice"))
                        .header("Origin", "https://untrusted.example"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void healthEndpointIsAvailable() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void contentSecurityPolicyDoesNotAllowInlineStyles() throws Exception {
        mockMvc.perform(get("/api/habits").with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy",
                        org.hamcrest.Matchers.containsString("style-src 'self'")))
                .andExpect(header().string("Content-Security-Policy",
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("unsafe-inline"))));
    }

    @Test
    void rejectsUnauthenticatedApiRequests() throws Exception {
        mockMvc.perform(get("/api/habits"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void redirectsUnauthenticatedBrowserRequestsToCognito() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "/oauth2/authorization/cognito"));
    }

    @Test
    void returnsCsrfTokenForAuthenticatedBrowserSession() throws Exception {
        mockMvc.perform(get("/api/csrf").with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void csrfTokenEndpointSupportsBrowserMutations() throws Exception {
        MvcResult csrfResponse = mockMvc.perform(get("/api/csrf").with(user("alice")))
                .andExpect(status().isOk())
                .andReturn();
        Map<String, String> csrf = objectMapper.readValue(
                csrfResponse.getResponse().getContentAsString(),
                new TypeReference<>() {});
        MockHttpSession session = (MockHttpSession) csrfResponse.getRequest().getSession(false);
        assertNotNull(session);

        mockMvc.perform(post("/api/habits")
                        .with(user("alice"))
                        .session(session)
                        .header(csrf.get("headerName"), csrf.get("token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"CSRF protected habit\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("CSRF protected habit"));
    }

    @Test
    void rejectsStateChangesWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .with(user("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Walk\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void isolatesHabitsBetweenAuthenticatedUsers() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .with(user("alice"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Private habit\"}"))
                .andExpect(status().isCreated());

        Long id = repository.findAllByOwnerIdOrderByIdAsc("alice").get(0).getId();

        mockMvc.perform(get("/api/habits").with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        mockMvc.perform(get("/api/habits/{id}", id).with(user("bob")))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/habits/{id}", id).with(user("bob")).with(csrf()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/habits/{id}", id).with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Private habit"));
    }
}
