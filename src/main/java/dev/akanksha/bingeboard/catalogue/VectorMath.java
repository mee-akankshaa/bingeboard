package dev.akanksha.bingeboard.catalogue;

import java.util.List;

/** Small, allocation-light vector helpers used for scoring. */
public final class VectorMath {

    private VectorMath() {
    }

    public static double dot(float[] a, float[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += (double) a[i] * b[i];
        }
        return sum;
    }

    public static double norm(float[] v) {
        return Math.sqrt(dot(v, v));
    }

    /** Cosine similarity; 0 when either vector is all zeros. */
    public static double cosine(float[] a, float[] b) {
        double na = norm(a);
        double nb = norm(b);
        if (na == 0 || nb == 0) {
            return 0;
        }
        return dot(a, b) / (na * nb);
    }

    /** Unit-length copy; a zero vector is returned unchanged. */
    public static float[] normalise(float[] v) {
        double n = norm(v);
        float[] out = v.clone();
        if (n == 0) {
            return out;
        }
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) (out[i] / n);
        }
        return out;
    }

    public static float[] weightedSum(List<float[]> vectors, List<Double> weights) {
        if (vectors.isEmpty()) {
            throw new IllegalArgumentException("no vectors");
        }
        float[] sum = new float[vectors.get(0).length];
        for (int k = 0; k < vectors.size(); k++) {
            float[] v = vectors.get(k);
            double w = weights.get(k);
            for (int i = 0; i < sum.length; i++) {
                sum[i] += (float) (w * v[i]);
            }
        }
        return sum;
    }

    public static float[] mean(List<float[]> vectors) {
        float[] sum = weightedSum(vectors, vectors.stream().map(v -> 1.0).toList());
        for (int i = 0; i < sum.length; i++) {
            sum[i] /= vectors.size();
        }
        return sum;
    }
}
