package br.com.mutirao.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ClockTest {

    @Test
    void dataFixaSoForaDeProducao() {
        assertThat(new Clock("America/Sao_Paulo", "2026-11-23", new MockEnvironment()).today()).isEqualTo(LocalDate.of(2026, 11, 23));

        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThatThrownBy(() -> new Clock("America/Sao_Paulo", "2026-11-23", prod)).isInstanceOf(IllegalStateException.class);
        assertThat(new Clock("America/Sao_Paulo", "", prod).today()).isNotNull();
    }
}
