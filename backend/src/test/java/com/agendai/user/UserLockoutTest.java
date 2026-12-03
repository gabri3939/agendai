package com.agendai.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserLockoutTest {

    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");

    private User newUser() {
        return new User("a@b.com", "hash", "Ana Lima", null, NOW);
    }

    @Test
    void doesNotLockBeforeThreshold() {
        User user = newUser();
        for (int i = 0; i < 4; i++) {
            assertThat(user.registerFailedLogin(NOW, 5)).isFalse();
        }
        assertThat(user.isLocked(NOW)).isFalse();
    }

    @Test
    void locksProgressively() {
        User user = newUser();
        for (int i = 0; i < 4; i++) {
            user.registerFailedLogin(NOW, 5);
        }
        assertThat(user.registerFailedLogin(NOW, 5)).isTrue();
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));

        for (int i = 0; i < 5; i++) {
            user.registerFailedLogin(NOW, 5);
        }
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));

        for (int i = 0; i < 5; i++) {
            user.registerFailedLogin(NOW, 5);
        }
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(user.isLocked(NOW.plus(Duration.ofMinutes(14)))).isTrue();
        assertThat(user.isLocked(NOW.plus(Duration.ofMinutes(15)))).isFalse();
    }

    @Test
    void successfulLoginResetsCounter() {
        User user = newUser();
        for (int i = 0; i < 5; i++) {
            user.registerFailedLogin(NOW, 5);
        }
        user.registerSuccessfulLogin(NOW.plus(Duration.ofMinutes(2)));
        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(user.getLockedUntil()).isNull();
    }
}
