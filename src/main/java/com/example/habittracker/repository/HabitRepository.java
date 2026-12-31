package com.example.habittracker.repository;

import com.example.habittracker.model.Habit;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HabitRepository extends JpaRepository<Habit, Long> {

    List<Habit> findAllByOwnerIdOrderByIdAsc(String ownerId);

    Optional<Habit> findByIdAndOwnerId(Long id, String ownerId);

    boolean existsByIdAndOwnerId(Long id, String ownerId);

    void deleteByIdAndOwnerId(Long id, String ownerId);
}
