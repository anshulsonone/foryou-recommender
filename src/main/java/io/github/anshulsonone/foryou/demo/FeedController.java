package io.github.anshulsonone.foryou.demo;

import io.github.anshulsonone.foryou.engine.ForYouFeed;
import io.github.anshulsonone.foryou.engine.InterestModel;
import io.github.anshulsonone.foryou.engine.Projection;
import io.github.anshulsonone.foryou.model.Model.Action;
import io.github.anshulsonone.foryou.model.Model.Article;
import io.github.anshulsonone.foryou.model.Model.Interaction;
import io.github.anshulsonone.foryou.model.Model.Topic;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class FeedController {

    private static final int MAX_EVENTS = 400;

    private final Map<String, Article> catalog;
    private final ForYouFeed feed;
    private final Projection projection;
    private final Map<String, List<Interaction>> events = new ConcurrentHashMap<>();

    public FeedController(ForYouFeed feed) {
        this.catalog = feed.catalog();
        this.feed = feed;
        this.projection = new Projection(catalog.values().stream().map(Article::embedding).toList());
        Personas.ALL.forEach(p -> events.put(p.id(), new ArrayList<>(Personas.history(p.id(), catalog))));
    }

    public record Card(String id, String title, String authorName, List<String> topics, String publishedOn,
                       long viewCount, int readMinutes, double score, String why, Map<String, Double> breakdown) {
    }

    public record SectionView(String id, String title, List<Card> cards) {
    }

    public record TopicScore(String topic, double score, boolean top) {
    }

    public record Activity(String articleId, String title, String action, String at, double contribution) {
    }

    public record Point(String id, String title, String topic, double x, double y, boolean liked) {
    }

    public record FeedView(String userId, boolean personalised, List<SectionView> sections, List<TopicScore> interests,
                           List<Activity> activity, List<Point> map, double[] userPoint, int likedCount) {
    }

    public record EventRequest(String articleId, String action) {
    }

    @GetMapping("/topics")
    public List<Topic> topics() {
        return Catalog.TOPICS;
    }

    @GetMapping("/personas")
    public List<Personas.Persona> personas() {
        return Personas.ALL;
    }

    @GetMapping("/users/{id}/feed")
    public FeedView feed(@PathVariable String id) {
        Personas.Persona p = persona(id);
        List<Interaction> history;
        synchronized (events) {
            history = List.copyOf(events.get(id));
        }
        ForYouFeed.Feed f = feed.build(Personas.user(p, history), Catalog.NOW);

        List<SectionView> sections = f.sections().stream().map(s -> new SectionView(s.id(), s.title(),
                s.items().stream().map(this::card).toList())).toList();

        Set<String> top = new HashSet<>(f.profile().topTopics());
        List<TopicScore> interests = f.profile().topicScores().entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(e -> new TopicScore(e.getKey(), round(e.getValue()), top.contains(e.getKey()))).toList();

        Map<String, Double> contributionByArticle = f.profile().contributions().stream()
                .filter(c -> c.articleId() != null)
                .collect(Collectors.groupingBy(c -> c.articleId() + "|" + c.label(),
                        Collectors.summingDouble(InterestModel.Contribution::value)));
        List<Activity> activity = new ArrayList<>();
        List<Interaction> byTime = new ArrayList<>(history);
        byTime.sort(java.util.Comparator.comparing(Interaction::at)); // stable: same-day events keep their order
        for (int i = byTime.size() - 1; i >= 0 && activity.size() < 10; i--) {
            Interaction e = byTime.get(i);
            Article a = catalog.get(e.articleId());
            if (a == null) continue;
            String label = label(e, a);
            activity.add(new Activity(a.id(), a.title(), label, e.at().toString(),
                    round(contributionByArticle.getOrDefault(a.id() + "|" + label, 0d))));
        }

        Set<String> liked = history.stream().filter(e -> e.action() == Action.LIKE || e.action() == Action.SAVE)
                .map(Interaction::articleId).collect(Collectors.toSet());
        List<Point> map = catalog.values().stream().map(a -> {
            double[] xy = projection.project(a.embedding());
            return new Point(a.id(), a.title(), a.primaryTopic(), xy[0], xy[1], liked.contains(a.id()));
        }).toList();
        double[] userPoint = f.preferenceVector().isEmpty() ? null : projection.project(f.preferenceVector());

        return new FeedView(id, f.personalised(), sections, interests, activity, map, userPoint, liked.size());
    }

    @PostMapping("/users/{id}/events")
    public FeedView event(@PathVariable String id, @RequestBody EventRequest req) {
        persona(id);
        Article a = catalog.get(req.articleId());
        if (a == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown article");
        Action action;
        try {
            action = Action.valueOf(req.action());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown action");
        }
        synchronized (events) {
            List<Interaction> list = events.get(id);
            if (list.size() >= MAX_EVENTS) list.remove(0);
            Double scroll = action == Action.READ ? 1.0 : null;
            if (action == Action.CLICK) {
                // Opening an article in the demo also records reading 40% of it.
                list.add(new Interaction(a.id(), Action.CLICK, Catalog.NOW, 0, null));
                list.add(new Interaction(a.id(), Action.READ, Catalog.NOW, 0, 0.4));
            } else {
                list.add(new Interaction(a.id(), action, Catalog.NOW, 0, scroll));
            }
        }
        return feed(id);
    }

    @PostMapping("/users/{id}/reset")
    public FeedView reset(@PathVariable String id) {
        persona(id);
        synchronized (events) {
            events.put(id, new ArrayList<>(Personas.history(id, catalog)));
        }
        return feed(id);
    }

    private Card card(ForYouFeed.Item it) {
        Article a = it.article();
        Map<String, Double> b = it.breakdown().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> round(e.getValue())));
        return new Card(a.id(), a.title(), a.authorName(), a.topics(), a.publishedOn().toString(), a.viewCount(),
                Math.max(1, a.readSeconds() / 60), round(it.score()), it.why(), b);
    }

    private static String label(Interaction e, Article a) {
        return switch (e.action()) {
            case CLICK -> "opened";
            case LIKE -> "liked";
            case SAVE -> "saved";
            case SHARE -> "shared";
            case HIDE -> "hid";
            case READ -> {
                double c = InterestModel.readingCompletion(e.seconds(), e.scroll(), a.readSeconds());
                double w = InterestModel.readingActionWeight(c);
                yield w == InterestModel.WEIGHT_FINISH ? "finished" : w == InterestModel.WEIGHT_READ ? "read" : "skimmed";
            }
        };
    }

    private static Personas.Persona persona(String id) {
        return Personas.ALL.stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown user"));
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
