package br.com.mutirao.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.junit.jupiter.api.Test;

import br.com.mutirao.IntegrationTest;

class RequestIdIT extends IntegrationTest {

    @Test
    void todoPedidoTemIdentificadorEOValorDoClienteSoValeSeForSeguro() throws Exception {
        String generated = mvc.perform(get("/actuator/health")).andReturn().getResponse().getHeader("X-Request-Id");
        assertThat(generated).matches("[0-9a-f-]{36}");

        String kept = mvc.perform(get("/actuator/health").header("X-Request-Id", "proxy-abc12345")).andReturn().getResponse()
                .getHeader("X-Request-Id");
        assertThat(kept).isEqualTo("proxy-abc12345");

        String replaced = mvc.perform(get("/actuator/health").header("X-Request-Id", "x\nFAKE LOG LINE")).andReturn()
                .getResponse().getHeader("X-Request-Id");
        assertThat(replaced).isNotEqualTo("x\nFAKE LOG LINE").matches("[0-9a-f-]{36}");
    }
}
