package br.com.mutirao.tasks.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Posição de um cartão na coluna: um número entre o do vizinho de cima e o de baixo. Mover um cartão muda só a
 * linha dele; quando não há mais espaço entre os vizinhos, a coluna é renumerada (STEP, 2·STEP, …).
 */
public final class Positions {

    public static final BigDecimal STEP = BigDecimal.valueOf(1024);
    /** Abaixo desta distância a média já não cabe com folga nas 10 casas decimais do banco. */
    private static final BigDecimal MIN_GAP = new BigDecimal("0.000001");
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private Positions() {}

    /** Posição entre `before` (acima, ou null no topo) e `after` (abaixo, ou null no fim); null = renumerar a coluna. */
    public static BigDecimal between(BigDecimal before, BigDecimal after) {
        if (before == null && after == null) {
            return STEP;
        }
        if (after == null) {
            return before.add(STEP);
        }
        BigDecimal lo = before == null ? BigDecimal.ZERO : before;
        if (after.subtract(lo).compareTo(MIN_GAP) < 0) {
            return null;
        }
        return lo.add(after).divide(TWO, 10, RoundingMode.HALF_UP);
    }

    /** Posição do n-ésimo cartão (a partir de 0) numa coluna renumerada. */
    public static BigDecimal nth(int index) {
        return STEP.multiply(BigDecimal.valueOf(index + 1L));
    }
}
