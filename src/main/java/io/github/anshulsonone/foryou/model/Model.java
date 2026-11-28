package io.github.anshulsonone.foryou.model;

import java.time.Instant;
import java.util.List;

/** Domain types. */
public final class Model {

    private Model() {
    }

    public record Topic(String id, String name, String emoji, String color) {
    }

    /**
     * A published article.
     *
     * @param topics       comma-free topic ids, primary first (the primary topic drives diversity)
     * @param embedding    unit-length content embedding
     * @param readSeconds  expected time to read the whole article
     */
    public record Article(String id, String title, String authorId, String authorName, List<String> topics,
                          Instant publishedOn, long viewCount, int readSeconds, List<Double> embedding) {

        public String primaryTopic() {
            return topics.isEmpty() ? "" : topics.get(0);
        }
    }

    public enum Action {
        /** Opened the article. */
        CLICK,
        /** Read time recorded; weight depends on how much was read. */
        READ,
        LIKE,
        SAVE,
        SHARE,
        /** "Not interested": the article is never shown again. */
        HIDE
    }

    /**
     * One thing a user did.
     *
     * @param seconds   read time, for {@link Action#READ}
     * @param scroll    max scroll progress 0–1, for {@link Action#READ} (null when unknown)
     */
    public record Interaction(String articleId, Action action, Instant at, long seconds, Double scroll) {
    }
}
