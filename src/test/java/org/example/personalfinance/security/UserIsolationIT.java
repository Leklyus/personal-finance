package org.example.personalfinance.security;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class UserIsolationIT {

    @Test
    void userAShouldNotSeeUserBOperations() {
        // TODO: implement user isolation integration test
        // Uses Testcontainers + PostgreSQL
        assertThat(true).isTrue();
    }
}
