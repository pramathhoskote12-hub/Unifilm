# UniFilm

A website for our university film club. Look up any movie, keep a list of what you've
watched, write reviews that get sorted into *Liked it / Mixed / Didn't like it*, and vote
for the movie the club screens next month.

Built with **Spring Boot 4**, **Thymeleaf**, **PostgreSQL** and plain HTML/CSS/JS.
Movie data comes from [TMDB](https://www.themoviedb.org/).

## What it does

- **Search** any movie (live suggestions while you type, full results on Enter).
- **Trending this week**: TMDB's top 10, shown as a scrolling film strip on the home page.
- **Monthly pick**: every member gets one vote a month for the club screening. You can
  change or take back your vote until the month ends. The top 3 are shown on the home page.
- **Accounts**: sign up / log in with username or email (passwords hashed with BCrypt).
- **My list**: add a movie with a status (Watching, Completed, On Hold, Dropped,
  Plan to Watch), a 1–10 score, a verdict and an optional review.
- **Movie pages**: details from TMDB plus members' reviews in three piles.
- **Profiles** (`/u/<username>`): stats, score spread, top genres, favourites, a 12-week
  activity grid, recent updates, reviews and the full list (editable by the owner).
- **Bring your list** (`/import`): import from **Letterboxd** (the export ZIP for your whole
  history, or a username for the recent diary) or **MyAnimeList** (a public username, or the
  XML export for private lists). Titles are matched on TMDB in the background, with your
  status, score, review and dates kept. Entries already on your list are left alone.
  MyAnimeList TV series are skipped, since UniFilm tracks movies.
- **Members** page listing everyone.

The design notes behind the look (paper and ink, ticket stubs, no AI-template defaults)
are in [`docs/design-notes.md`](docs/design-notes.md).

## Running it on your computer

You need:

- **Java 17** or newer
- **PostgreSQL** running locally
- A free **TMDB API Read Access Token** (themoviedb.org > Settings > API)

1. Copy `secrets.properties.example` to `secrets.properties` (next to `pom.xml`) and put
   in your Postgres password and TMDB token. This file is gitignored.
2. Start the app:

   ```bash
   ./mvnw spring-boot:run        # macOS / Linux
   mvnw.cmd spring-boot:run      # Windows
   ```

3. Open <http://localhost:8080>.

By default it connects to `jdbc:postgresql://localhost:5432/postgres` as `postgres`.
Hibernate creates the tables on first start.

### Demo data (optional)

`scripts/demo-seed.sql` adds 5 example members with lists and reviews so the profile and
members pages aren't empty. See [`scripts/README.md`](scripts/README.md).

### Tests

```bash
./mvnw test
```

The tests use an in-memory H2 database, so they don't need Postgres or a TMDB token.

## Configuration

Everything can be set with environment variables (they win over `secrets.properties`):

| Variable | What it is | Default |
|---|---|---|
| `PORT` | Port the web server listens on | `8080` |
| `DB_URL` | JDBC URL of the Postgres database | `jdbc:postgresql://localhost:5432/postgres` |
| `DB_USERNAME` | Database user | `postgres` |
| `DB_PASSWORD` | Database password | *(empty)* |
| `TMDB_TOKEN` | TMDB API Read Access Token | *(empty, search won't work)* |
| `MAL_CLIENT_ID` | MyAnimeList API Client ID (anime search on /anime) | *(empty, anime search is off)* |

## Deploying

### Render (recommended — one-click Blueprint)

The repo includes a [`render.yaml`](render.yaml) Blueprint and `Dockerfile`:

1. Push your repo to GitHub.
2. In the [Render Dashboard](https://dashboard.render.com/), choose **New + > Blueprint** and select this repository.
3. When prompted, paste your `TMDB_TOKEN` (TMDB API Read Access Token).
4. Click **Deploy Blueprint**. Render creates a PostgreSQL database (`unifilm-db`) and the `unifilm` Docker web service, wires `DATABASE_URL` automatically (the app converts `postgres://` / `postgresql://` URLs to JDBC on startup), and checks `/health`.
5. *(Optional)* To enable anime search on `/anime`, add `MAL_CLIENT_ID` under **Environment** on the `unifilm` service.

> Note: On Render's free tier, the web service sleeps after 15 minutes of inactivity (first request wakes it up in ~30–60 s) and free PostgreSQL databases expire after 30 days unless upgraded.

### Other Docker hosts & Docker Compose

Any host that builds `Dockerfile` works (Railway, Fly.io, a VPS…). You can pass either `DATABASE_URL` (standard `postgres://` or `postgresql://` URI) or `DB_URL` + `DB_USERNAME` + `DB_PASSWORD`.

To run the full app + PostgreSQL locally or on a VPS with Docker Compose:

```bash
TMDB_TOKEN=yourtoken docker compose up --build
```

To try the Docker image locally:

```bash
docker build -t unifilm .
docker run -p 8080:8080 \
  -e DB_URL=jdbc:postgresql://host.docker.internal:5432/postgres \
  -e DB_USERNAME=postgres -e DB_PASSWORD=yourpassword \
  -e TMDB_TOKEN=yourtoken unifilm
```

Or build a plain jar with `./mvnw package` and run `java -jar target/unifilm-0.0.1-SNAPSHOT.jar`.

## Project layout

```
src/main/java/com/unifilm/
  HomeController.java         pages + movie/search/list API
  AuthController.java         sign up, log in, log out
  ProfileController.java      profiles and the members page
  MonthlyPickController.java  monthly pick votes
  ImportController.java       Letterboxd / MyAnimeList import (+ ImportService, ListImportParsers)
  TmdbService.java            calls to the TMDB API
  ...                         entities (User, MovieList, Rating, MonthlyVote) and repositories
src/main/resources/
  templates/                  Thymeleaf pages (+ fragments/ for top bar and footer)
  static/css, static/js       styles and scripts
scripts/demo-seed.sql         optional demo members
docs/design-notes.md          research notes behind the design
```

## Credits

Made by students for the university film club.
This product uses the TMDB API but is not endorsed or certified by TMDB.
