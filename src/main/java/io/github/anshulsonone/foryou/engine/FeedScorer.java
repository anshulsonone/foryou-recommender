package io.github.anshulsonone.foryou.engine;

import io.github.anshulsonone.foryou.model.Model.Article;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * Scores articles for the feed: {@code relevance × freshness × diversity}.
 * <ul>
 *   <li><b>relevance</b>: the user's strongest interest among the article's topics (capped at 100); 5 when there's
 *       no match, 10 when the user has no profile at all.</li>
 *   <li><b>freshness</b>: {@code e^(−days/14)}, floored at 0.35 so a great older article can still surface.</li>
 *   <li><b>diversity</b>: {@code 1 / (1 + 0.35 × n)} where n is how many articles of the same primary topic were
 *       already placed, so one topic can't take over the page.</li>
 * </ul>
 */
public final class FeedScorer {

    private FeedScorer() {
    }

    public static double topicRelevance(Article a, Map<String, Double> topicScores) {
        if (a == null || topicScores == null || topicScores.isEmpty()) return 10d;
        if (a.topics().isEmpty()) return 5d;
        double max = 0;
        for (String t : a.topics()) max = Math.max(max, topicScores.getOrDefault(t, 0d));
        return max <= 0 ? 5d : Math.min(100d, max);
    }

    public static double freshness(Instant publishedOn, Instant now) {
        if (publishedOn == null) return 0.85d;
        long days = ChronoUnit.DAYS.between(publishedOn, now);
        return Math.max(0.35d, Math.min(1.0d, Math.exp(-days / 14.0)));
    }

    public static double diversity(String topic, Map<String, Integer> repeats) {
        if (topic == null || topic.isEmpty() || repeats == null) return 1.0d;
        int n = repeats.getOrDefault(topic, 0);
        return n <= 0 ? 1.0d : 1.0d / (1.0 + 0.35 * n);
    }

    public static double cosine(List<Double> a, List<Double> b) {
        if (a == null || b == null || a.isEmpty() || a.size() != b.size()) return 0d;
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.size(); i++) {
            dot += a.get(i) * b.get(i);
            na += a.get(i) * a.get(i);
            nb += b.get(i) * b.get(i);
        }
        return na == 0 || nb == 0 ? 0d : dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    /** Element-wise mean of equal-length vectors; empty when there's nothing usable. */
    public static List<Double> centroid(List<List<Double>> vectors) {
        if (vectors == null || vectors.isEmpty() || vectors.get(0).isEmpty()) return List.of();
        int dim = vectors.get(0).size();
        double[] sum = new double[dim];
        int kept = 0;
        for (List<Double> v : vectors) {
            if (v.size() != dim) continue;
            for (int i = 0; i < dim; i++) sum[i] += v.get(i);
            kept++;
        }
        if (kept == 0) return List.of();
        Double[] out = new Double[dim];
        for (int i = 0; i < dim; i++) out[i] = sum[i] / kept;
        return List.of(out);
    }
}
