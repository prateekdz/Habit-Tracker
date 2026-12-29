package com.example.habittracker;

import com.example.habittracker.repository.HabitRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class HabitApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HabitRepository repository;

    @BeforeEach
    void clearRepository() {
        repository.findAll().forEach(habit -> repository.deleteById(habit.getId()));
    }

    @Test
    void createsAndRetrievesHabit() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Read\",\"description\":\"Read 10 pages\",\"frequency\":\"DAILY\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Read"));

        mockMvc.perform(get("/api/habits"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Read"));
    }

    @Test
    void completesUpdatesDeactivatesAndDeletesHabit() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Walk\",\"frequency\":\"DAILY\"}"))
                .andExpect(status().isCreated());

        Long id = repository.findAll().get(0).getId();

        mockMvc.perform(post("/api/habits/{id}/complete", id)
                        .param("date", LocalDate.now(ZoneId.systemDefault()).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStreak").value(1));

        mockMvc.perform(get("/api/habits/{id}/stats", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCompletions").value(1))
                .andExpect(jsonPath("$.last7DaysCompletionRate").value(14.3));

        mockMvc.perform(put("/api/habits/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Walk daily\",\"frequency\":\"WEEKLY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Walk daily"))
                .andExpect(jsonPath("$.frequency").value("WEEKLY"));

        mockMvc.perform(patch("/api/habits/{id}/active", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(delete("/api/habits/{id}", id))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/habits/{id}", id))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsBlankHabitName() throws Exception {
        mockMvc.perform(post("/api/habits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \",\"frequency\":\"DAILY\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void healthEndpointIsAvailable() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
