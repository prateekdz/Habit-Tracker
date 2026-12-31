package com.example.habittracker;

import com.example.habittracker.dto.HabitRequest;
import com.example.habittracker.model.Habit;
import com.example.habittracker.repository.HabitRepository;
import com.example.habittracker.service.HabitNotFoundException;
import com.example.habittracker.service.HabitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Import(TestOidcConfiguration.class)
class HabitServiceTests {

    @Autowired
    private HabitRepository repository;

    @Autowired
    private HabitService service;

    @BeforeEach
    void clearRepository() {
        repository.deleteAll();
    }

    @Test
    void recalculatesCurrentAndLongestStreak() {
        HabitRequest request = new HabitRequest();
        request.setName("Exercise");
        request.setFrequency(Habit.Frequency.DAILY);

        Habit habit = service.create("alice", request);
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        service.markComplete(habit.getId(), "alice", today.minusDays(2));
        service.markComplete(habit.getId(), "alice", today.minusDays(1));
        service.markComplete(habit.getId(), "alice", today);

        habit = service.getById(habit.getId(), "alice");
        assertEquals(3, habit.getCurrentStreak());
        assertEquals(3, habit.getLongestStreak());
    }

    @Test
    void unmarkCompletionRecalculatesStreak() {
        HabitRequest request = new HabitRequest();
        request.setName("Hydrate");

        Habit habit = service.create("alice", request);
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        service.markComplete(habit.getId(), "alice", today);
        service.unmarkComplete(habit.getId(), "alice", today);

        habit = service.getById(habit.getId(), "alice");
        assertEquals(0, habit.getCurrentStreak());
        assertEquals(0, habit.getLongestStreak());
        assertTrue(habit.getCompletedDates().isEmpty());
    }

    @Test
    void statsCountOnlyCompletionsInTheLastSevenDays() {
        HabitRequest request = new HabitRequest();
        request.setName("Journal");
        Habit habit = service.create("alice", request);
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        service.markComplete(habit.getId(), "alice", today.minusDays(7));
        service.markComplete(habit.getId(), "alice", today.minusDays(6));
        service.markComplete(habit.getId(), "alice", today);
        service.markComplete(habit.getId(), "alice", today.plusDays(1));

        var stats = service.getStats(habit.getId(), "alice");

        assertEquals(4, stats.getTotalCompletions());
        assertEquals(28.6, stats.getLast7DaysCompletionRate());
    }

    @Test
    void futureCompletionDoesNotResetCurrentStreak() {
        HabitRequest request = new HabitRequest();
        request.setName("Exercise");

        Habit habit = service.create("alice", request);
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        service.markComplete(habit.getId(), "alice", today.minusDays(1));
        service.markComplete(habit.getId(), "alice", today);
        service.markComplete(habit.getId(), "alice", today.plusDays(1));

        habit = service.getById(habit.getId(), "alice");

        assertEquals(2, habit.getCurrentStreak());
        assertEquals(3, habit.getLongestStreak());
    }

    @Test
    void missingHabitThrowsNotFoundException() {
        assertThrows(HabitNotFoundException.class, () -> service.getById(42L, "alice"));
    }
}
