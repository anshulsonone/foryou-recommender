package io.github.anshulsonone.foryou.engine;

import io.github.anshulsonone.foryou.model.Model.Action;
import io.github.anshulsonone.foryou.model.Model.Article;
import io.github.anshulsonone.foryou.model.Model.Interaction;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class InterestModelTest {

    static final Instant NOW = Instant.parse("2026-11-01T12:00:00Z");
    final InterestModel model = new InterestModel(0.1);

    static Article article(String id, String... topics) {
        return new Article(id, id, "author", "Author", List.of(topics), NOW, 100, 300, List.of(1.0, 0.0));
    }

    static Interaction at(String id, Action a, int daysAgo, Double scroll) {
        return new Interaction(id, a, NOW.minus(daysAgo, ChronoUnit.DAYS), 0, scroll);
    }

    final Map<String, Article> catalog = Map.of("a", article("a", "tech"), "b", article("b", "food", "health"));

    @Test
    void actionWeightsFollowTheLadder() {
        double click = score(List.of(at("a", Action.CLICK, 0, null)));
        double like = score(List.of(at("a", Action.LIKE, 0, null)));
        double share = score(List.of(at("a", Action.SHARE, 0, null)));
        double finish = score(List.of(at("a", Action.READ, 0, 1.0)));
        assertThat(List.of(click, finish, like, share)).containsExactly(1.0, 3.0, 4.0, 5.0);
    }

    @Test
    void readingDepthPicksTheTierAndScalesByCompletion() {
        assertThat(score(List.of(at("a", Action.READ, 0, 0.3)))).isCloseTo(1.0 * 0.3, within(1e-9));  // skim = click
        assertThat(score(List.of(at("a", Action.READ, 0, 0.6)))).isCloseTo(2.0 * 0.6, within(1e-9));  // read
        assertThat(score(List.of(at("a", Action.READ, 0, 1.0)))).isCloseTo(3.0, within(1e-9));        // finish
    }

    @Test
    void interestDecaysExponentiallyWithAge() {
        double fresh = score(List.of(at("a", Action.LIKE, 0, null)));
        double weekOld = score(List.of(at("a", Action.LIKE, 7, null)));
        assertThat(weekOld / fresh).isCloseTo(Math.exp(-0.7), within(1e-9)); // ~half after a week
    }

    @Test
    void everyTopicOfAnArticleGetsCredit() {
        InterestModel.Profile p = model.build(List.of(), List.of(at("b", Action.LIKE, 0, null)), catalog, NOW);
        assertThat(p.topicScores()).containsEntry("food", 4.0).containsEntry("health", 4.0);
    }

    @Test
    void signupTopicsSeedAColdProfileAndWeakTopicsAreFilteredOut() {
        InterestModel.Profile p = model.build(List.of("music"), List.of(at("a", Action.CLICK, 40, null)), catalog, NOW);
        assertThat(p.topTopics()).containsExactly("music"); // the 40-day-old click decayed below 0.5
        assertThat(p.topicScores().get("tech")).isLessThan(InterestModel.MIN_TOPIC_SCORE);
    }

    @Test
    void lowTopicsAreTheWeakestQualifyingOnesWeakestFirst() {
        Map<String, Article> c = Map.of("a", article("a", "tech"), "b", article("b", "food"), "c", article("c", "space"));
        InterestModel.Profile p = model.build(List.of(), List.of(
                at("a", Action.SHARE, 0, null), at("b", Action.LIKE, 0, null), at("c", Action.CLICK, 0, null)), c, NOW);
        assertThat(p.topTopics()).containsExactly("tech", "food", "space");
        assertThat(p.lowTopics()).first().isEqualTo("space");
    }

    @Test
    void hiddenArticlesDoNotCountAsInterest() {
        assertThat(score(List.of(at("a", Action.HIDE, 0, null)))).isZero();
    }

    private double score(List<Interaction> events) {
        return model.build(List.of(), events, catalog, NOW).topicScores().getOrDefault("tech", 0d);
    }
}
