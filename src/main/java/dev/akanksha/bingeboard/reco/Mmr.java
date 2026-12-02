package dev.akanksha.bingeboard.reco;

import java.util.ArrayList;
import java.util.List;

import dev.akanksha.bingeboard.catalogue.CatalogueTitle;
import dev.akanksha.bingeboard.catalogue.VectorMath;

/**
 * Maximal Marginal Relevance: picks titles that are relevant but not too alike.
 * Each step takes the candidate maximising {@code λ·score − (1−λ)·max cos(candidate, already picked)}.
 */
public final class Mmr {

    public record Scored(CatalogueTitle t, double score) {
    }

    private Mmr() {
    }

    public static List<Scored> select(List<Scored> candidates, int k, double lambda) {
        List<Scored> pool = new ArrayList<>(candidates);
        List<Scored> picked = new ArrayList<>();
        double[] maxSim = new double[pool.size()];
        boolean[] used = new boolean[pool.size()];
        while (picked.size() < k && picked.size() < pool.size()) {
            int best = -1;
            double bestValue = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < pool.size(); i++) {
                if (used[i]) {
                    continue;
                }
                double value = lambda * pool.get(i).score() - (picked.isEmpty() ? 0 : (1 - lambda) * maxSim[i]);
                if (!Double.isFinite(value)) {
                    value = Double.NEGATIVE_INFINITY;
                }
                if (best < 0 || value > bestValue) {
                    bestValue = value;
                    best = i;
                }
            }
            used[best] = true;
            Scored chosen = pool.get(best);
            picked.add(chosen);
            for (int i = 0; i < pool.size(); i++) {
                if (!used[i]) {
                    maxSim[i] = Math.max(maxSim[i], VectorMath.cosine(pool.get(i).t().vector(), chosen.t().vector()));
                }
            }
        }
        return picked;
    }
}
