package br.com.mutirao.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NotifierTest {

    @Test
    void cortaComReticenciasSemPartirEmoji() {
        assertThat(Notifier.shorten("curto", 10)).isEqualTo("curto");
        assertThat(Notifier.shorten("1234567890", 10)).isEqualTo("1234567890");
        assertThat(Notifier.shorten("12345678901", 10)).isEqualTo("123456789…");
        // "😀" ocupa as posições 8 e 9: cortar em 9 deixaria meio emoji
        assertThat(Notifier.shorten("12345678😀90", 10)).isEqualTo("12345678…");
        // emoji nas posições 7 e 8 cabe inteiro
        assertThat(Notifier.shorten("1234567😀890", 10)).isEqualTo("1234567😀…");
    }
}
