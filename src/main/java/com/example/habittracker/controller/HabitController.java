package com.example.habittracker.controller;

import com.example.habittracker.dto.HabitActiveRequest;
import com.example.habittracker.dto.HabitRequest;
import com.example.habittracker.dto.HabitStats;
import com.example.habittracker.model.Habit;
import com.example.habittracker.service.HabitService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import java.security.Principal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/habits")
public class HabitController {

    private final HabitService service;

    public HabitController(HabitService service) {
        this.service = service;
    }

    @GetMapping
    public List<Habit> getAll(Principal principal) {
        return service.getAll(principal.getName());
    }

    @GetMapping("/{id}")
    public Habit getOne(@PathVariable Long id, Principal principal) {
        return service.getById(id, principal.getName());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Habit create(@Valid @RequestBody HabitRequest request, Principal principal) {
        return service.create(principal.getName(), request);
    }

    @PutMapping("/{id}")
    public Habit update(@PathVariable Long id, @Valid @RequestBody HabitRequest request, Principal principal) {
        return service.update(id, principal.getName(), request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, Principal principal) {
        service.delete(id, principal.getName());
    }

    @PatchMapping("/{id}/active")
    public Habit setActive(@PathVariable Long id, @Valid @RequestBody HabitActiveRequest request,
                           Principal principal) {
        return service.setActive(id, principal.getName(), request.getActive());
    }

    @PostMapping("/{id}/complete")
    public Habit markComplete(@PathVariable Long id, Principal principal,
                               @RequestParam(required = false)
                               @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
                               LocalDate date) {
        return service.markComplete(id, principal.getName(), date);
    }

    @DeleteMapping("/{id}/complete")
    public Habit unmarkComplete(@PathVariable Long id, Principal principal,
                                 @RequestParam(required = false)
                                 @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
                                 LocalDate date) {
        return service.unmarkComplete(id, principal.getName(), date);
    }

    @GetMapping("/{id}/stats")
    public HabitStats getStats(@PathVariable Long id, Principal principal) {
        return service.getStats(id, principal.getName());
    }
}
