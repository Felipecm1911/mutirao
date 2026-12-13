package br.com.mutirao.reports;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CsvTest {

    @Test
    void separaPorPontoEVirgulaEUsaAspasQuandoPreciso() {
        assertThat(Csv.row("Ana", "a;b", "diz \"oi\"", null)).isEqualTo("Ana;\"a;b\";\"diz \"\"oi\"\"\";\r\n");
    }

    @Test
    void neutralizaFormulas() {
        assertThat(Csv.cell("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(Csv.cell("+1")).isEqualTo("'+1");
        assertThat(Csv.cell("-1")).isEqualTo("'-1");
        assertThat(Csv.cell("@soma")).isEqualTo("'@soma");
        assertThat(Csv.cell("Bruno")).isEqualTo("Bruno");
    }

    @Test
    void nomeDeArquivoSemAcentoNemSimbolo() {
        assertThat(Csv.slug("História do Brasil!")).isEqualTo("historia-do-brasil");
        assertThat(Csv.slug("???")).isEqualTo("projeto");
    }

    @Test
    void prioridadeEmPortugues() {
        assertThat(Csv.priority("URGENT")).isEqualTo("Urgente");
        assertThat(Csv.priority("HIGH")).isEqualTo("Alta");
        assertThat(Csv.priority("MEDIUM")).isEqualTo("Média");
        assertThat(Csv.priority("LOW")).isEqualTo("Baixa");
    }
}
