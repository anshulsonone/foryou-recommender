package io.github.anshulsonone.foryou.engine;

import io.github.anshulsonone.foryou.model.Model.Action;
import io.github.anshulsonone.foryou.model.Model.Article;
import io.github.anshulsonone.foryou.model.Model.Interaction;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds a Netflix-style "For You" page as labelled rows. Rows are filled in priority order and an article placed
 * in one row is never repeated in a later one:
 * <ol>
 *   <li><b>Continue reading</b>: started but not finished</li>
 *   <li><b>Because you showed interest in X</b>: one row per top topic (up to 3)</li>
 *   <li><b>Based on what you read</b>: cosine ≥ 0.25 to the user's preference vector (centroid of liked and saved
 *       articles' embeddings)</li>
 *   <li><b>Trending in your interests</b>: most-viewed articles in the user's topics</li>
 *   <li><b>Explore something new</b>: topics outside the core interests, diversity-weighted</li>
 *   <li><b>New articles</b>: newest first, always present so the page is never empty</li>
 * </ol>
 */
public class ForYouFeed {

    public static final double FINISHED = 0.95;
    public static final double MIN_VECTOR_SIMILARITY = 0.25;

    public record User(String id, String name, List<String> signupTopics, List<Interaction> events) {
    }

    public record Item(Article article, double score, String why, Map<String, Double> breakdown) {
    }

    public record Section(String id, String title, String topic, List<Item> items) {
    }

    public record Feed(boolean personalised, List<String> topInterests, List<Section> sections,
                       InterestModel.Profile profile, List<Double> preferenceVector) {
    }

    private final Map<String, Article> catalog;
    private final InterestModel interestModel;
    private final int perSection;
    private final int maxInterestRows;

    public ForYouFeed(Map<String, Article> catalog, InterestModel interestModel, int perSection, int maxInterestRows) {
        this.catalog = catalog;
        this.interestModel = interestModel;
        this.perSection = perSection;
        this.maxInterestRows = maxInterestRows;
    }

    public Map<String, Article> catalog() {
        return catalog;
    }

    public Feed build(User user, Instant now) {
        InterestModel.Profile profile = interestModel.build(user.signupTopics(), user.events(), catalog, now);
        List<Double> vector = preferenceVector(user);
        Set<String> excluded = excludedIds(user);
        Set<String> used = new HashSet<>();
        Map<String, Integer> topicRepeat = new HashMap<>();
        List<Section> sections = new ArrayList<>();

        addIfAny(sections, continueReading(user, excluded, used));
        int rows = 0;
        for (String topic : profile.topTopics()) {
            if (rows >= maxInterestRows) break;
            Section row = interestRow(topic, user, profile, excluded, used, topicRepeat, now);
            if (!row.items().isEmpty()) {
                sections.add(row);
                rows++;
            }
        }
        addIfAny(sections, basedOnReads(user, vector, profile, excluded, used, now));
        addIfAny(sections, trending(user, profile, excluded, used, now));
        addIfAny(sections, explore(user, profile, excluded, used, topicRepeat, now));
        sections.add(newest(user, excluded, used, now));

        return new Feed(!profile.topTopics().isEmpty(), profile.topTopics().stream().limit(8).toList(), sections,
                profile, vector);
    }

    // ---- rows ---------------------------------------------------------------------------------------------

    private Section continueReading(User user, Set<String> excluded, Set<String> used) {
        Map<String, Interaction> latest = new LinkedHashMap<>();
        for (Interaction e : user.events()) {
            if (e.action() == Action.READ) latest.put(e.articleId(), e);
        }
        List<Item> items = new ArrayList<>();
        for (Interaction e : latest.values()) {
            Article a = catalog.get(e.articleId());
            if (!eligible(a, user, excluded, used)) continue;
            double c = InterestModel.readingCompletion(e.seconds(), e.scroll(), a.readSeconds());
            if (c <= 0.05 || c >= FINISHED) continue;
            double progress = Math.min(0.95, c);
            items.add(new Item(a, 50 + progress * 50, Math.round(c * 100) + "% read", Map.of("progress", c)));
        }
        return section("continue_reading", "Continue reading", null, items, used);
    }

    private Section interestRow(String topic, User user, InterestModel.Profile profile, Set<String> excluded,
                                Set<String> used, Map<String, Integer> topicRepeat, Instant now) {
        List<Item> items = new ArrayList<>();
        for (Article a : byTopicNewestFirst(topic, perSection * 3)) {
            if (!eligible(a, user, excluded, used)) continue;
            items.add(scored(a, profile, topicRepeat, now, "Matches your interest in " + topic));
            topicRepeat.merge(a.primaryTopic(), 1, Integer::sum);
        }
        return section("interest_" + topic, "Because you showed interest in " + capitalize(topic), topic, items, used);
    }

    private Section basedOnReads(User user, List<Double> vector, InterestModel.Profile profile, Set<String> excluded,
                                 Set<String> used, Instant now) {
        List<Item> items = new ArrayList<>();
        if (!vector.isEmpty()) {
            for (Article a : newestFirst()) {
                if (!eligible(a, user, excluded, used)) continue;
                double sim = FeedScorer.cosine(a.embedding(), vector);
                if (sim < MIN_VECTOR_SIMILARITY) continue;
                double rel = FeedScorer.topicRelevance(a, profile.topicScores());
                double fresh = FeedScorer.freshness(a.publishedOn(), now);
                double score = sim * 100 * fresh * (0.5 + rel / 200);
                items.add(new Item(a, score, String.format(Locale.ROOT, "%.0f%% similar to what you liked", sim * 100),
                        Map.of("similarity", sim, "relevance", rel, "freshness", fresh)));
            }
        }
        if (items.isEmpty()) {
            items.addAll(scoreByTopics(profile.topTopics().stream().limit(3).toList(), user, profile, excluded, used, now));
        }
        return section("based_on_reads", "Based on what you read", null, items, used);
    }

    private Section trending(User user, InterestModel.Profile profile, Set<String> excluded, Set<String> used,
                             Instant now) {
        Set<String> interests = new HashSet<>(profile.topTopics());
        List<Item> items = new ArrayList<>();
        catalog.values().stream().sorted(Comparator.comparingLong(Article::viewCount).reversed()).limit(10)
                .forEach(a -> {
                    if (!eligible(a, user, excluded, used)) return;
                    if (!interests.isEmpty() && a.topics().stream().noneMatch(interests::contains)) return;
                    double rel = FeedScorer.topicRelevance(a, profile.topicScores());
                    double fresh = FeedScorer.freshness(a.publishedOn(), now);
                    items.add(new Item(a, rel * Math.log1p(a.viewCount()) * fresh,
                            String.format(Locale.ROOT, "%,d views", a.viewCount()),
                            Map.of("relevance", rel, "views", (double) a.viewCount(), "freshness", fresh)));
                });
        return section("trending", interests.isEmpty() ? "Trending now" : "Trending in your interests", null, items, used);
    }

    /**
     * Topics outside the user's core interests: first ones they've never engaged with (most-read across the
     * catalogue first), then their weakest existing interests. Diversity-weighted so the row stays varied.
     */
    private Section explore(User user, InterestModel.Profile profile, Set<String> excluded, Set<String> used,
                            Map<String, Integer> topicRepeat, Instant now) {
        Set<String> known = profile.topicScores().keySet();
        Map<String, Long> popularity = new HashMap<>();
        catalog.values().forEach(a -> popularity.merge(a.primaryTopic(), a.viewCount(), Long::sum));
        LinkedHashSet<String> topics = new LinkedHashSet<>();
        popularity.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(Map.Entry::getKey).filter(t -> !known.contains(t)).limit(3).forEach(topics::add);
        topics.addAll(profile.lowTopics().stream().limit(2).toList());

        List<Item> items = new ArrayList<>();
        for (Item it : scoreByTopics(List.copyOf(topics), user, profile, excluded, used, now)) {
            double div = FeedScorer.diversity(it.article().primaryTopic(), topicRepeat);
            Map<String, Double> b = new LinkedHashMap<>(it.breakdown());
            b.put("diversity", div);
            items.add(new Item(it.article(), it.score() * div,
                    known.contains(it.article().primaryTopic()) ? "A lighter interest of yours" : "Something new for you", b));
        }
        return section("explore", "Explore something new", null, items, used);
    }

    private Section newest(User user, Set<String> excluded, Set<String> used, Instant now) {
        List<Item> items = new ArrayList<>();
        for (Article a : newestFirst().stream().limit(perSection * 3L).toList()) {
            if (!eligible(a, user, excluded, used)) continue;
            double fresh = FeedScorer.freshness(a.publishedOn(), now);
            items.add(new Item(a, fresh * 100, "New", Map.of("freshness", fresh)));
        }
        return section("new_articles", "New articles", null, items, used);
    }

    private List<Item> scoreByTopics(List<String> topics, User user, InterestModel.Profile profile,
                                     Set<String> excluded, Set<String> used, Instant now) {
        List<Item> items = new ArrayList<>();
        Map<String, Integer> localRepeat = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (String topic : topics) {
            for (Article a : byTopicNewestFirst(topic, 12)) {
                if (!eligible(a, user, excluded, used) || !seen.add(a.id())) continue;
                items.add(scored(a, profile, localRepeat, now, "About " + topic));
                localRepeat.merge(a.primaryTopic(), 1, Integer::sum);
            }
        }
        return items;
    }

    // ---- helpers ------------------------------------------------------------------------------------------

    private Item scored(Article a, InterestModel.Profile profile, Map<String, Integer> repeats, Instant now, String why) {
        double rel = FeedScorer.topicRelevance(a, profile.topicScores());
        double fresh = FeedScorer.freshness(a.publishedOn(), now);
        double div = FeedScorer.diversity(a.primaryTopic(), repeats);
        Map<String, Double> b = new LinkedHashMap<>();
        b.put("relevance", rel);
        b.put("freshness", fresh);
        b.put("diversity", div);
        return new Item(a, rel * fresh * div, why, b);
    }

    private Section section(String id, String title, String topic, List<Item> items, Set<String> used) {
        List<Item> top = items.stream().sorted(Comparator.comparingDouble(Item::score).reversed())
                .limit(perSection).toList();
        top.forEach(i -> used.add(i.article().id()));
        return new Section(id, title, topic, top);
    }

    private static void addIfAny(List<Section> sections, Section s) {
        if (!s.items().isEmpty()) sections.add(s);
    }

    private static boolean eligible(Article a, User user, Set<String> excluded, Set<String> used) {
        return a != null && !excluded.contains(a.id()) && !used.contains(a.id()) && !user.id().equals(a.authorId());
    }

    /** Hidden articles and ones the user already finished. */
    private Set<String> excludedIds(User user) {
        Set<String> out = new HashSet<>();
        for (Interaction e : user.events()) {
            Article a = catalog.get(e.articleId());
            if (a == null) continue;
            if (e.action() == Action.HIDE) out.add(a.id());
            if (e.action() == Action.READ
                    && InterestModel.readingCompletion(e.seconds(), e.scroll(), a.readSeconds()) >= FINISHED) {
                out.add(a.id());
            }
        }
        return out;
    }

    /** Centroid of the embeddings of articles the user liked or saved. */
    public List<Double> preferenceVector(User user) {
        Set<String> ids = new LinkedHashSet<>();
        for (Interaction e : user.events()) {
            if (e.action() == Action.LIKE || e.action() == Action.SAVE) ids.add(e.articleId());
        }
        List<List<Double>> vectors = new ArrayList<>();
        for (String id : ids) {
            Article a = catalog.get(id);
            if (a != null) vectors.add(a.embedding());
        }
        return FeedScorer.centroid(vectors);
    }

    private List<Article> newestFirst() {
        return catalog.values().stream().sorted(Comparator.comparing(Article::publishedOn).reversed()).toList();
    }

    private List<Article> byTopicNewestFirst(String topic, int limit) {
        return newestFirst().stream().filter(a -> a.topics().contains(topic)).limit(limit).toList();
    }

    private static String capitalize(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
