package io.github.anshulsonone.foryou.engine;

import io.github.anshulsonone.foryou.model.Model.Action;
import io.github.anshulsonone.foryou.model.Model.Article;
import io.github.anshulsonone.foryou.model.Model.Interaction;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-user topic interest model.
 * <pre>
 *   topic_score += action_weight × completion × e^(−λ·days_ago)
 * </pre>
 * Action weights: click 1 · read (≥ 50%) 2 · finish 3 · like/save 4 · share 5. A read below half counts as a click.
 * λ = 0.1 means an interaction loses half its weight in about a week, so the feed follows what someone is into
 * <i>now</i>. Topics the user picked at sign-up get a fixed, non-decaying boost so a new account is never empty.
 */
public final class InterestModel {

    public static final double WEIGHT_CLICK = 1.0, WEIGHT_READ = 2.0, WEIGHT_FINISH = 3.0, WEIGHT_LIKE_SAVE = 4.0,
            WEIGHT_SHARE = 5.0, WEIGHT_SIGNUP_TOPIC = 2.0;
    public static final double DEFAULT_LAMBDA = 0.1;
    public static final double MIN_READ_COMPLETION = 0.5;
    public static final double MIN_TOPIC_SCORE = 0.5;

    /** One interaction's effect on one topic, kept so the demo can show where a score came from. */
    public record Contribution(String topic, String articleId, String label, double weight, double completion,
                               double decay, double value) {
    }

    /**
     * @param topicScores   topic → score
     * @param topTopics     topics at or above {@link #MIN_TOPIC_SCORE}, strongest first
     * @param lowTopics     the weakest (up to 5) of those, weakest first: candidates for "explore"
     */
    public record Profile(Map<String, Double> topicScores, List<String> topTopics, List<String> lowTopics,
                          List<Contribution> contributions) {
    }

    private final double lambda;

    public InterestModel(double lambda) {
        this.lambda = lambda;
    }

    public Profile build(List<String> signupTopics, List<Interaction> events, Map<String, Article> catalog, Instant now) {
        Map<String, Double> scores = new HashMap<>();
        List<Contribution> contributions = new ArrayList<>();

        for (String t : signupTopics) {
            add(scores, contributions, new Contribution(t, null, "picked at sign-up", WEIGHT_SIGNUP_TOPIC, 1, 1,
                    WEIGHT_SIGNUP_TOPIC));
        }
        for (Interaction e : events) {
            Article a = catalog.get(e.articleId());
            if (a == null || e.action() == Action.HIDE) continue;
            double completion = 1.0;
            double weight;
            String label;
            switch (e.action()) {
                case CLICK -> { weight = WEIGHT_CLICK; label = "opened"; }
                case LIKE -> { weight = WEIGHT_LIKE_SAVE; label = "liked"; }
                case SAVE -> { weight = WEIGHT_LIKE_SAVE; label = "saved"; }
                case SHARE -> { weight = WEIGHT_SHARE; label = "shared"; }
                case READ -> {
                    completion = readingCompletion(e.seconds(), e.scroll(), a.readSeconds());
                    weight = readingActionWeight(completion);
                    label = weight == WEIGHT_FINISH ? "finished" : weight == WEIGHT_READ ? "read" : "skimmed";
                }
                default -> { continue; }
            }
            if (completion <= 0) continue;
            double decay = timeDecay(e.at(), now);
            for (String topic : a.topics()) {
                double value = weight * Math.min(1.0, completion) * decay;
                add(scores, contributions, new Contribution(topic, a.id(), label, weight, completion, decay, value));
            }
        }

        List<Map.Entry<String, Double>> sorted = scores.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_TOPIC_SCORE)
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .toList();
        List<String> top = sorted.stream().map(Map.Entry::getKey).toList();
        int exploreCount = Math.min(5, sorted.size());
        List<String> low = new ArrayList<>(top.subList(top.size() - exploreCount, top.size()));
        Collections.reverse(low);
        return new Profile(scores, top, low, contributions);
    }

    private static void add(Map<String, Double> scores, List<Contribution> out, Contribution c) {
        scores.merge(c.topic(), c.value(), Double::sum);
        out.add(c);
    }

    public double timeDecay(Instant at, Instant now) {
        if (at == null) return 1.0;
        long days = Math.max(0, ChronoUnit.DAYS.between(at, now));
        return Math.exp(-lambda * days);
    }

    /** Completion 0–1 from scroll depth when known, otherwise from time spent vs expected read time. */
    public static double readingCompletion(long seconds, Double scroll, double expectedSeconds) {
        if (scroll != null) return Math.max(0, Math.min(1.0, scroll));
        if (seconds <= 0 || expectedSeconds <= 0) return 0;
        return Math.min(1.0, seconds / expectedSeconds);
    }

    /** Maps completion to the click / read / finish weight tier. */
    public static double readingActionWeight(double completion) {
        if (completion >= 1.0) return WEIGHT_FINISH;
        if (completion >= MIN_READ_COMPLETION) return WEIGHT_READ;
        return WEIGHT_CLICK;
    }
}
