package io.github.anshulsonone.foryou.demo;

import io.github.anshulsonone.foryou.engine.ForYouFeed;
import io.github.anshulsonone.foryou.model.Model.Action;
import io.github.anshulsonone.foryou.model.Model.Article;
import io.github.anshulsonone.foryou.model.Model.Interaction;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Demo readers with a few weeks of history each. */
public final class Personas {

    private Personas() {
    }

    public record Persona(String id, String name, String blurb, List<String> signupTopics) {
    }

    public static final List<Persona> ALL = List.of(
            new Persona("maya", "Maya", "Software engineer. Reads tech and startups, shares what she likes.", List.of("tech")),
            new Persona("leo", "Leo", "Urban planner. Climate and cities, the occasional recipe.", List.of("climate", "cities")),
            new Persona("new", "New reader", "Just signed up, no history and no topics picked. Cold start.", List.of()));

    public static List<Interaction> history(String personaId, Map<String, Article> catalog) {
        List<Interaction> out = new ArrayList<>();
        switch (personaId) {
            case "maya" -> {
                like(out, catalog, "Vector Databases", 3);
                like(out, catalog, "Chatbot a Question", 6);
                save(out, catalog, "Pricing Is a Product Decision", 4);
                share(out, catalog, "First Ten Customers", 2);
                read(out, catalog, "Spam Filters Learned", 1, 1.0);        // finished → excluded
                read(out, catalog, "Plain Text", 0, 0.4);                  // continue reading
                read(out, catalog, "Hiring Your First Engineer", 1, 0.65);  // continue reading
                click(out, catalog, "Moon Is Getting Crowded", 25);        // old, decayed
                read(out, catalog, "Concert Hall", 9, 0.8);
            }
            case "leo" -> {
                like(out, catalog, "Tiny Forests", 2);
                like(out, catalog, "Grid Batteries", 5);
                save(out, catalog, "15-Minute City", 3);
                read(out, catalog, "Oyster Reefs", 1, 1.0);
                read(out, catalog, "Bike Lanes", 0, 0.3);
                share(out, catalog, "Heat Pumps", 8);
                like(out, catalog, "Sourdough Starter", 12);
                read(out, catalog, "Neighbourhood Bakery", 6, 0.55);
            }
            default -> {
            }
        }
        return out;
    }

    public static ForYouFeed.User user(Persona p, List<Interaction> events) {
        return new ForYouFeed.User(p.id(), p.name(), p.signupTopics(), events);
    }

    private static String find(Map<String, Article> catalog, String titlePart) {
        return catalog.values().stream().filter(a -> a.title().contains(titlePart)).findFirst()
                .orElseThrow(() -> new IllegalStateException("no article like " + titlePart)).id();
    }

    private static void add(List<Interaction> out, Map<String, Article> c, String t, Action a, int daysAgo, Double scroll) {
        out.add(new Interaction(find(c, t), a, Catalog.NOW.minus(daysAgo, ChronoUnit.DAYS), 0, scroll));
    }

    private static void like(List<Interaction> o, Map<String, Article> c, String t, int d) {
        add(o, c, t, Action.CLICK, d, null);
        add(o, c, t, Action.LIKE, d, null);
    }

    private static void save(List<Interaction> o, Map<String, Article> c, String t, int d) {
        add(o, c, t, Action.SAVE, d, null);
    }

    private static void share(List<Interaction> o, Map<String, Article> c, String t, int d) {
        add(o, c, t, Action.SHARE, d, null);
    }

    private static void click(List<Interaction> o, Map<String, Article> c, String t, int d) {
        add(o, c, t, Action.CLICK, d, null);
    }

    private static void read(List<Interaction> o, Map<String, Article> c, String t, int d, double scroll) {
        add(o, c, t, Action.READ, d, scroll);
    }
}
