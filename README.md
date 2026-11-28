# foryou-recommender

[![CI](https://github.com/anshulsonone/foryou-recommender/actions/workflows/ci.yml/badge.svg)](https://github.com/anshulsonone/foryou-recommender/actions/workflows/ci.yml)

The "For You" page from InfoRead, a reading and writing platform I'm building, pulled out into a standalone project.
The demo is interactive: pick a reader, then like, save, share, read or hide articles and watch the feed change.

![screenshot](docs/screenshot.png)

## How it decides what to show

There are two signals.

**Topic interests.** Every time you do something with an article, its topics get points:

```
topic_score += action_weight * how_much_you_read * e^(-0.1 * days_ago)
```

Clicking is worth 1, reading at least half is 2, finishing is 3, liking or saving is 4, and sharing is 5. The decay
means something you did a week ago counts for about half as much, so the feed follows what you're into right now.
Topics you pick when signing up get a small permanent boost, so new accounts aren't empty.

**What your likes have in common.** I average the embeddings of everything you've liked or saved. Articles close to
that average show up in "Based on what you read".

The page is built as rows, filled in this order:

1. Continue reading: things you started but didn't finish
2. Because you showed interest in X: one row for each of your top 3 topics
3. Based on what you read: the embedding similarity above
4. Trending in your interests
5. Explore something new: topics you haven't touched
6. New articles: always shown, so nobody gets an empty page

Once an article is used in a row it can't appear again further down. Within a row, the score is roughly
`relevance * freshness * diversity`. Diversity knocks down articles whose topic is already well represented on the
page, which stops one topic from taking over everything.

## Running it

```bash
./mvnw spring-boot:run
```

Then open http://localhost:8080. There are three readers to try: Maya (tech and startups), Leo (climate and cities),
and a brand-new account with no history.

## Tests

`./mvnw test` runs 17 tests. They check the action weights and decay, that no article ever shows up twice, that
finished and hidden articles stay hidden, that liking a few music articles gives you a music row, and that a new
account still gets a full page.

## Notes

- The 60 articles and their embeddings are generated for the demo. I grouped the embeddings by topic the way real
  text embeddings tend to be, so the results look realistic without needing a database or an API key. In InfoRead
  the embeddings come from an embedding model and everything lives in Firestore.
- The embedding map in the sidebar is a 2D PCA projection of the 48-dimensional vectors. The star is your average.
- Small change from production: "Explore" also pulls in topics you've never read, which works better with a catalog
  this small.
