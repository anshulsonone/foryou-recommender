package io.github.anshulsonone.foryou.demo;

import io.github.anshulsonone.foryou.model.Model.Article;
import io.github.anshulsonone.foryou.model.Model.Topic;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A synthetic catalogue: 60 articles across 10 topics.
 * <p>
 * Embeddings are synthetic but structured the way real text embeddings are: each topic has a direction in a
 * 48-dimensional space (related topics, like tech and startups, point in similar directions), and each article is
 * its primary topic's direction plus some of its secondary topic plus noise, normalised to unit length. In
 * production these vectors come from an embedding model.
 */
public final class Catalog {

    public static final Instant NOW = Instant.parse("2026-11-01T12:00:00Z");
    static final int DIM = 48;

    public static final List<Topic> TOPICS = List.of(
            new Topic("tech", "Tech", "💻", "#6d4aff"),
            new Topic("startups", "Startups", "🚀", "#2f6bff"),
            new Topic("climate", "Climate", "🌍", "#11a36a"),
            new Topic("cities", "Cities", "🏙️", "#00a3a3"),
            new Topic("space", "Space", "🪐", "#4b5bd6"),
            new Topic("health", "Health", "🫀", "#e0457b"),
            new Topic("food", "Food", "🍜", "#e07b00"),
            new Topic("history", "History", "🏛️", "#a0682c"),
            new Topic("design", "Design", "✏️", "#c2410c"),
            new Topic("music", "Music", "🎧", "#9b3fd4"));

    /** title | secondary topic (optional), six per topic in TOPICS order. */
    private static final String[][] TITLES = {
            {"What Actually Happens When You Ask a Chatbot a Question|", "The Unreasonable Usefulness of Plain Text|design",
                    "Why Your Phone Battery Lies to You|", "A Gentle Introduction to Vector Databases|startups",
                    "The Hidden Cost of Free Apps|startups", "How Spam Filters Learned to Read|"},
            {"Pricing Is a Product Decision|", "The First Ten Customers Matter More Than the Next Thousand|",
                    "Why Most Startups Die of Indigestion, Not Starvation|", "Bootstrapping in the Age of Cheap Cloud|tech",
                    "What a Good Investor Update Looks Like|", "Hiring Your First Engineer|tech"},
            {"Heat Pumps, Explained Without the Hype|tech", "The Quiet Revolution in Grid Batteries|tech",
                    "Why Coastal Cities Are Buying Oyster Reefs|cities", "Carbon Removal: What Works and What's Theatre|",
                    "The Geography of a Warmer Winter|", "How Much Does One Flight Really Cost the Planet?|"},
            {"Why Cities Are Planting Tiny Forests|climate", "The 15-Minute City, Five Years On|",
                    "What Bike Lanes Do to Local Shops|", "The Strange Economics of Parking|",
                    "Lessons From a City With No Traffic Lights|design", "How Night Markets Revive a Street|food"},
            {"The Moon Is Getting Crowded|", "How We Weigh a Planet We Can't See|", "Life Aboard a Space Station, Hour by Hour|",
                    "Why Mars Sunsets Are Blue|", "The Satellites Watching Your Weather|climate",
                    "What the Webb Telescope Saw First|history"},
            {"Sleep Debt Is Real, and Weekends Won't Repay It|", "The Science of a Good Walk|cities",
                    "What Your Gut Bacteria Want for Dinner|food", "Why Stretching Isn't What You Think|",
                    "Loneliness as a Health Risk|", "The Case for Boring Breakfasts|food"},
            {"How a Sourdough Starter Actually Works|", "The Chemistry of a Perfect Sear|", "Why Spices Travelled the World|history",
                    "Fermentation Beyond Kimchi|health", "The Rise of the Neighbourhood Bakery|cities", "What Makes Ramen Broth Cloudy|"},
            {"The Library That Burned Three Times|", "How the Printing Press Broke the News|tech", "Maps That Got the World Wrong|",
                    "The Postal Service That Built a Nation|", "What Ancient Rome Did With Its Rubbish|cities",
                    "A Short History of the Weekend|"},
            {"The Quiet Comeback of the Paper Notebook|", "Why Good Signage Is Invisible|cities",
                    "Typography for People Who Don't Care About Fonts|", "The Chair That Every Office Copied|history",
                    "Designing for One Hand|tech", "Colour Is Never Just Decoration|"},
            {"Why Some Songs Get Stuck in Your Head|health", "The Return of the Listening Bar|", "How Streaming Changed the Length of Songs|tech",
                    "Learning an Instrument as an Adult|", "The Physics of a Concert Hall|design", "Vinyl's Unlikely Second Life|"},
    };

    private static final String[][] AUTHORS = {
            {"u-priya", "Priya Raman"}, {"u-marco", "Marco Bellini"}, {"u-lena", "Lena Okafor"},
            {"u-sam", "Sam Whitfield"}, {"u-ines", "Inês Duarte"}, {"u-kenji", "Kenji Mori"}, {"u-ade", "Ade Bello"}};

    /** Related topics share part of their direction. */
    private static final Map<String, String> RELATED = Map.of(
            "startups", "tech", "cities", "climate", "food", "health", "music", "design", "space", "tech");

    private Catalog() {
    }

    public static Map<String, Article> build() {
        Random rng = new Random(7);
        Map<String, double[]> basis = new LinkedHashMap<>();
        for (Topic t : TOPICS) basis.put(t.id(), unit(gaussian(rng)));
        for (Map.Entry<String, String> r : RELATED.entrySet()) {
            basis.put(r.getKey(), unit(add(scale(basis.get(r.getKey()), 0.8), scale(basis.get(r.getValue()), 0.45))));
        }

        Map<String, Article> out = new LinkedHashMap<>();
        int n = 0;
        for (int ti = 0; ti < TOPICS.size(); ti++) {
            String primary = TOPICS.get(ti).id();
            for (int k = 0; k < TITLES[ti].length; k++, n++) {
                String[] parts = TITLES[ti][k].split("\\|", -1);
                List<String> topics = new ArrayList<>(List.of(primary));
                if (!parts[1].isEmpty()) topics.add(parts[1]);

                double[] v = scale(basis.get(primary), 0.85);
                if (topics.size() > 1) v = add(v, scale(basis.get(topics.get(1)), 0.45));
                v = unit(add(v, scale(gaussian(rng), 0.40 / Math.sqrt(DIM))));

                String[] author = AUTHORS[(ti * 3 + k) % AUTHORS.length];
                int daysAgo = (n * 7 + k * 3) % 42;
                long views = 300 + (long) (Math.pow(rng.nextDouble(), 2) * 24_000);
                int readSeconds = 240 + rng.nextInt(9) * 60;
                String id = "a" + String.format("%02d", n);
                out.put(id, new Article(id, parts[0], author[0], author[1], List.copyOf(topics),
                        NOW.minus(daysAgo, ChronoUnit.DAYS).minus(k * 3L, ChronoUnit.HOURS), views, readSeconds,
                        toList(v)));
            }
        }
        return out;
    }

    private static double[] gaussian(Random rng) {
        double[] v = new double[DIM];
        for (int i = 0; i < DIM; i++) v[i] = rng.nextGaussian();
        return v;
    }

    private static double[] unit(double[] v) {
        double n = 0;
        for (double d : v) n += d * d;
        n = Math.sqrt(n);
        double[] out = new double[v.length];
        for (int i = 0; i < v.length; i++) out[i] = v[i] / n;
        return out;
    }

    private static double[] add(double[] a, double[] b) {
        double[] out = new double[a.length];
        for (int i = 0; i < a.length; i++) out[i] = a[i] + b[i];
        return out;
    }

    private static double[] scale(double[] a, double s) {
        double[] out = new double[a.length];
        for (int i = 0; i < a.length; i++) out[i] = a[i] * s;
        return out;
    }

    private static List<Double> toList(double[] v) {
        List<Double> out = new ArrayList<>(v.length);
        for (double d : v) out.add(d);
        return out;
    }
}
