package com.example.habittracker;

import com.example.habittracker.dto.HabitRequest;
import com.example.habittracker.model.Habit;
import com.example.habittracker.repository.HabitRepository;
import com.example.habittracker.service.HabitNotFoundException;
import com.example.habittracker.service.HabitService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HabitServiceTests {

    @Test
    void recalculatesCurrentAndLongestStreak() {
        HabitRepository repository = new HabitRepository();
        HabitService service = new HabitService(repository);
        HabitRequest request = new HabitRequest();
        request.setName("Exercise");
        request.setFrequency(Habit.Frequency.DAILY);

        Habit habit = service.create(request);
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        service.markComplete(habit.getId(), today.minusDays(2));
        service.markComplete(habit.getId(), today.minusDays(1));
        service.markComplete(habit.getId(), today);

        habit = service.getById(habit.getId());
        assertEquals(3, habit.getCurrentStreak());
        assertEquals(3, habit.getLongestStreak());
    }

    @Test
    void unmarkCompletionRecalculatesStreak() {
        HabitRepository repository = new HabitRepository();
        HabitService service = new HabitService(repository);
        HabitRequest request = new HabitRequest();
        request.setName("Hydrate");

        Habit habit = service.create(request);
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        service.markComplete(habit.getId(), today);
        service.unmarkComplete(habit.getId(), today);

        habit = service.getById(habit.getId());
        assertEquals(0, habit.getCurrentStreak());
        assertEquals(0, habit.getLongestStreak());
        assertTrue(habit.getCompletedDates().isEmpty());
    }

    @Test
    void statsCountOnlyCompletionsInTheLastSevenDays() {
        HabitRepository repository = new HabitRepository();
        HabitService service = new HabitService(repository);
        HabitRequest request = new HabitRequest();
        request.setName("Journal");
        Habit habit = service.create(request);
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        service.markComplete(habit.getId(), today.minusDays(7));
        service.markComplete(habit.getId(), today.minusDays(6));
        service.markComplete(habit.getId(), today);
        service.markComplete(habit.getId(), today.plusDays(1));

        var stats = service.getStats(habit.getId());

        assertEquals(4, stats.getTotalCompletions());
        assertEquals(28.6, stats.getLast7DaysCompletionRate());
    }

    @Test
    void missingHabitThrowsNotFoundException() {
        HabitRepository repository = mock(HabitRepository.class);
        when(repository.findById(42L)).thenReturn(Optional.empty());
        HabitService service = new HabitService(repository);

        assertThrows(HabitNotFoundException.class, () -> service.getById(42L));
        verify(repository).findById(42L);
    }
}
