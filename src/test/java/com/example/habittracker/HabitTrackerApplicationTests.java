package com.example.habittracker;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestOidcConfiguration.class)
class HabitTrackerApplicationTests {

    @Test
    void contextLoads() {
        // Verifies the Spring application context starts successfully.
    }

}
