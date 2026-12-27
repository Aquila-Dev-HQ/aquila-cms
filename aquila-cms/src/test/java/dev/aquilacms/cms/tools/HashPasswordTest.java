package dev.aquilacms.cms.tools;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;

class HashPasswordTest {

    @Test
    void hashMatches() {
        String hash = HashPassword.hash("secret");
        assertThat(hash).startsWith("{bcrypt}");
        assertThat(PasswordEncoderFactories.createDelegatingPasswordEncoder().matches("secret", hash)).isTrue();
    }
}
