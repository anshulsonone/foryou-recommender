package io.github.anshulsonone.foryou.engine;

import io.github.anshulsonone.foryou.demo.Catalog;
import io.github.anshulsonone.foryou.demo.Personas;
import io.github.anshulsonone.foryou.model.Model.Action;
import io.github.anshulsonone.foryou.model.Model.Article;
import io.github.anshulsonone.foryou.model.Model.Interaction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ForYouFeedTest {

    final Map<String, Article> catalog = Catalog.build();
    final ForYouFeed feed = new ForYouFeed(catalog, new InterestModel(InterestModel.DEFAULT_LAMBDA), 6, 3);

    ForYouFeed.Feed build(String personaId, List<Interaction> extra) {
        Personas.Persona p = Personas.ALL.stream().filter(x -> x.id().equals(personaId)).findFirst().orElseThrow();
        List<Interaction> events = new ArrayList<>(Personas.history(personaId, catalog));
        events.addAll(extra);
        return feed.build(Personas.user(p, events), Catalog.NOW);
    }

    static List<String> ids(ForYouFeed.Feed f) {
        return f.sections().stream().flatMap(s -> s.items().stream()).map(i -> i.article().id()).toList();
    }

    @Test
    void noArticleAppearsTwiceOnThePage() {
        for (Personas.Persona p : Personas.ALL) {
            List<String> ids = ids(build(p.id(), List.of()));
            assertThat(new HashSet<>(ids)).as(p.id()).hasSameSizeAs(ids);
        }
    }

    @Test
    void sectionsComeInPriorityOrder() {
        List<String> order = build("maya", List.of()).sections().stream().map(ForYouFeed.Section::id).toList();
        assertThat(order.get(0)).isEqualTo("continue_reading");
        assertThat(order.get(1)).isEqualTo("interest_tech");
        assertThat(order).endsWith("new_articles");
        assertThat(order.indexOf("based_on_reads")).isGreaterThan(order.indexOf("interest_startups"));
    }

    @Test
    void continueReadingHoldsStartedButUnfinishedArticles() {
        ForYouFeed.Section cont = build("maya", List.of()).sections().get(0);
        assertThat(cont.items()).extracting(i -> i.article().title())
                .anyMatch(t -> t.contains("Plain Text")).anyMatch(t -> t.contains("First Engineer"));
    }

    @Test
    void finishedAndHiddenArticlesNeverAppear() {
        String finished = find("Spam Filters Learned");
        String hidden = find("Pricing Is a Product");
        List<String> ids = ids(build("maya", List.of(new Interaction(hidden, Action.HIDE, Catalog.NOW, 0, null))));
        assertThat(ids).doesNotContain(finished, hidden);
    }

    @Test
    void aNewInteractionShiftsTheFeed() {
        assertThat(build("maya", List.of()).sections()).extracting(ForYouFeed.Section::id).doesNotContain("interest_music");
        List<Interaction> binge = new ArrayList<>();
        for (Article a : catalog.values()) {
            if (a.primaryTopic().equals("music")) binge.add(new Interaction(a.id(), Action.LIKE, Catalog.NOW, 0, null));
        }
        ForYouFeed.Feed after = build("maya", binge.subList(0, 4));
        assertThat(after.profile().topTopics().subList(0, 3)).contains("music");
        assertThat(after.sections()).extracting(ForYouFeed.Section::id).contains("interest_music");
    }

    @Test
    void basedOnReadsUsesTheLikedCentroid() {
        ForYouFeed.Feed f = build("maya", List.of());
        ForYouFeed.Section row = f.sections().stream().filter(s -> s.id().equals("based_on_reads")).findFirst().orElseThrow();
        for (ForYouFeed.Item it : row.items()) {
            assertThat(FeedScorer.cosine(it.article().embedding(), f.preferenceVector()))
                    .isGreaterThanOrEqualTo(ForYouFeed.MIN_VECTOR_SIMILARITY);
        }
    }

    @Test
    void coldStartStillProducesAUsefulPage() {
        ForYouFeed.Feed f = build("new", List.of());
        assertThat(f.personalised()).isFalse();
        assertThat(f.preferenceVector()).isEmpty();
        assertThat(f.sections()).extracting(ForYouFeed.Section::id).contains("trending", "new_articles");
        assertThat(ids(f)).hasSizeGreaterThanOrEqualTo(12);
    }

    @Test
    void interestRowsSpreadAcrossTopicsThanksToDiversity() {
        ForYouFeed.Feed f = build("leo", List.of());
        Set<String> primaries = new HashSet<>();
        f.sections().stream().filter(s -> s.id().equals("explore")).flatMap(s -> s.items().stream())
                .forEach(i -> primaries.add(i.article().primaryTopic()));
        assertThat(primaries.size()).isGreaterThanOrEqualTo(3);
    }

    @Test
    void scorerFormulas() {
        assertThat(FeedScorer.freshness(Catalog.NOW, Catalog.NOW)).isEqualTo(1.0);
        assertThat(FeedScorer.freshness(Catalog.NOW.minusSeconds(14L * 86400), Catalog.NOW)).isCloseTo(Math.exp(-1), within(1e-9));
        assertThat(FeedScorer.freshness(Catalog.NOW.minusSeconds(365L * 86400), Catalog.NOW)).isEqualTo(0.35);
        assertThat(FeedScorer.diversity("tech", Map.of("tech", 2))).isCloseTo(1 / 1.7, within(1e-9));
        assertThat(FeedScorer.centroid(List.of(List.of(1.0, 0.0), List.of(0.0, 1.0)))).containsExactly(0.5, 0.5);
    }

    @Test
    void catalogEmbeddingsClusterByTopic() {
        Article a = catalog.get(find("Sourdough")), b = catalog.get(find("Perfect Sear")), c = catalog.get(find("Moon Is"));
        double sameTopic = FeedScorer.cosine(a.embedding(), b.embedding());
        double otherTopic = FeedScorer.cosine(a.embedding(), c.embedding());
        assertThat(sameTopic).isGreaterThan(0.6);
        assertThat(sameTopic - otherTopic).isGreaterThan(0.3);
    }

    private String find(String part) {
        return catalog.values().stream().filter(a -> a.title().contains(part)).findFirst().orElseThrow().id();
    }
}
