package br.com.mutirao.tasks.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class PositionsTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void colunaVaziaComecaNoPasso() {
        assertThat(Positions.between(null, null)).isEqualByComparingTo("1024");
    }

    @Test
    void noTopoFicaAMetadeDoPrimeiro() {
        assertThat(Positions.between(null, d("1024"))).isEqualByComparingTo("512");
    }

    @Test
    void noFimSomaOPasso() {
        assertThat(Positions.between(d("2048"), null)).isEqualByComparingTo("3072");
    }

    @Test
    void entreDoisFicaNoMeio() {
        assertThat(Positions.between(d("1024"), d("2048"))).isEqualByComparingTo("1536");
        assertThat(Positions.between(d("1"), d("2"))).isEqualByComparingTo("1.5");
    }

    @Test
    void semEspacoPedeRenumeracao() {
        assertThat(Positions.between(d("1.0000001"), d("1.0000002"))).isNull();
        assertThat(Positions.between(null, d("0.0000001"))).isNull();
        // vizinhos fora de ordem (dado corrompido) também pedem renumeração
        assertThat(Positions.between(d("5"), d("5"))).isNull();
        assertThat(Positions.between(d("6"), d("5"))).isNull();
    }

    @Test
    void folgaMinimaExataAindaCabe() {
        assertThat(Positions.between(d("1"), d("1.000001"))).isEqualByComparingTo("1.0000005");
        assertThat(Positions.between(d("1"), d("1.0000009"))).isNull();
    }

    @Test
    void renumeracaoUsaOPasso() {
        assertThat(Positions.nth(0)).isEqualByComparingTo("1024");
        assertThat(Positions.nth(2)).isEqualByComparingTo("3072");
    }

    @Test
    void cabemMuitasInsercoesNoMesmoLugarAntesDeRenumerar() {
        BigDecimal lo = d("1024");
        BigDecimal hi = d("2048");
        int n = 0;
        BigDecimal mid;
        while ((mid = Positions.between(lo, hi)) != null) {
            assertThat(mid).isGreaterThan(lo).isLessThan(hi);
            hi = mid;
            n++;
        }
        assertThat(n).isGreaterThan(25);
    }
}
