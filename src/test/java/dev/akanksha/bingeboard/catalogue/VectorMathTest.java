package dev.akanksha.bingeboard.catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.Test;

class VectorMathTest {

    @Test
    void cosineOfIdenticalIsOne() {
        assertThat(VectorMath.cosine(new float[] {1, 2, 3}, new float[] {1, 2, 3})).isCloseTo(1.0, within(1e-6));
    }

    @Test
    void cosineOfOrthogonalIsZero() {
        assertThat(VectorMath.cosine(new float[] {1, 0}, new float[] {0, 1})).isCloseTo(0.0, within(1e-6));
    }

    @Test
    void cosineWithZeroVectorIsZero() {
        assertThat(VectorMath.cosine(new float[] {0, 0}, new float[] {1, 1})).isZero();
    }

    @Test
    void normaliseHasUnitLength() {
        float[] n = VectorMath.normalise(new float[] {3, 4});
        assertThat(n[0]).isCloseTo(0.6f, within(1e-6f));
        assertThat(n[1]).isCloseTo(0.8f, within(1e-6f));
    }

    @Test
    void weightedSumHonoursNegativeWeights() {
        float[] sum = VectorMath.weightedSum(List.of(new float[] {1, 0}, new float[] {0, 1}), List.of(2.0, -1.0));
        assertThat(sum).containsExactly(2f, -1f);
    }

    @Test
    void meanAveragesComponents() {
        assertThat(VectorMath.mean(List.of(new float[] {1, 3}, new float[] {3, 5}))).containsExactly(2f, 4f);
    }
}
