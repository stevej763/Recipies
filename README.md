# Recipes

A private recipe app. See `AGENTS.md` and `docs/build-plan.md` for scope and milestones.

## What you need

Java 25, Node 24 or later, and Docker. Maven comes with the repository (`backend/mvnw`).

## Two compose files, one `.env`

| File | For | Uses `.env` |
| --- | --- | --- |
| `compose.yaml` (the default) | the home server | yes, every secret comes from it |
| `compose.dev.yaml` | development and tests on this machine | no, only fixed development values |

Both use `garage.toml`, which holds no secrets.

## Run it for development

```sh
docker compose -f compose.dev.yaml up -d   # Postgres, Garage (photos), OCR and Mailpit
cd backend && ./mvnw spring-boot:run       # API on http://localhost:8080
cd frontend && npm install && npm run dev  # app on http://localhost:5173, /api goes to the backend
```

| Service | Address | Notes |
| --- | --- | --- |
| Postgres 18 | localhost:5432 | database, user and password are all `recipes` |
| Garage (S3) | localhost:3900 | bucket `recipes-photos`, development key in `compose.dev.yaml`. The app container uses it; `spring-boot:run` keeps photos in `backend/data/photos` unless `S3_ENDPOINT` is set (below) |
| OCR | localhost:8090 | `/read` answers 501 until milestone 10 |
| Mailpit | http://localhost:8025 | catches password-reset emails |

The backend's settings all have development defaults in `backend/src/main/resources/application.yaml`.
Override one by setting an environment variable, for example to keep photos in Garage:

```sh
S3_ENDPOINT=http://localhost:3900 S3_ACCESS_KEY=GK0123456789abcdef01234567 \
  S3_SECRET_KEY=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef ./mvnw spring-boot:run
```

To run the whole app as one container, as CI and the end-to-end tests do:
`docker compose -f compose.dev.yaml --profile app up -d --build`, then open http://localhost:8080.

## Run it on the home server

`compose.yaml` runs Garage, OCR and the app, with secrets from `.env` and only the app's port
published. It has no Postgres or Mailpit: the app connects to your own Postgres 18, and Compose won't
start until `DATABASE_URL`, `DATABASE_USER` and `DATABASE_PASSWORD` are set in `.env`. Give it an empty
database owned by that user; the tables are created when the app starts. For Postgres on the server
itself, outside Docker, use `host.docker.internal` as the host and allow connections from the Docker
network in `pg_hba.conf` and `listen_addresses`.

```sh
git clone <repository> recipes && cd recipes
cp .env.example .env        # fill in each value with the command shown above it
docker compose up -d --build
```

To update: `git pull && docker compose up -d --build`. Database changes run when the app starts.

The app listens on `127.0.0.1:8080` by default (`APP_BIND` and `APP_PORT` in `.env` change this).
Point the reverse proxy at it and have the proxy:

- serve HTTPS. Sign-in cookies are `Secure`, and installing to a phone's home screen needs HTTPS
- send `X-Forwarded-For`, `X-Forwarded-Proto` and `Host`. The app trusts these only from
  private-network addresses, which covers a proxy on the same server or the same home network
- allow request bodies of at least 11 MB, for photos

Photos are kept in the `recipes-home` Docker volumes, and everything else in your Postgres. Backups are
set up at milestone 12.

## Tests

```sh
cd backend && ./mvnw verify                  # JUnit, with Postgres from Testcontainers
cd frontend && npm run typecheck && npm run lint && npm test
cd ocr && python3 -m unittest discover -s tests -t .
cd e2e && npm install && npx playwright install chromium && npx playwright test
                                             # needs the app container running; phone, tablet and browser widths
```

## API types

The frontend's types come from the backend's OpenAPI description, kept in `frontend/src/api/openapi.json`.
After changing the API, `OpenApiDocumentTests` fails until you refresh both:

```sh
cd backend && ./mvnw test -Dtest=OpenApiDocumentTests -Dopenapi.write=true
cd frontend && npm run api:types
```

## The ingredient guide

The built-in guide to hard-to-find ingredients is `backend/src/main/resources/guide/ingredient-guide.json`.
Flyway loads it after the numbered migrations, and loads it again on the next start whenever the file
changes, so edit the file rather than writing a migration. Entries are matched by name, so renaming one
makes a new entry. Each entry is a draft, shown as “not checked yet”, until `reviewed` is set to the date
a person checked it (`"reviewed": "2027-01-15"`).

Shop search links are in `shop.search_url_template`, with `{query}` where the ingredient goes. Add one only
after opening it by hand.

## The list with poor signal

The built app has a service worker (`vite-plugin-pwa`) that keeps the app's own files, never `/api`
answers. The phone's copy of the list, the shops and who is signed in are kept in IndexedDB
(`frontend/src/offline/phone.ts`). Every change to the list (tick, move, keeps, add, remove, Finish shop)
shows at once, waits in a queue there, and goes to `POST /api/list/changes` straight away, when the app opens,
comes back to the front or reconnects (`frontend/src/features/shopping/sync.ts`). Each change has an id made on
the phone, recorded in `list_change`, so a change sent twice applies once. Signing out clears the phone's
copy, after a warning if changes are still waiting. The service worker isn't used by `npm run dev`; try it
with the app container.

## Accounts

Anyone can create an account for now, and passwords are changed in Settings. There are no reset
emails yet. Sessions are kept in Postgres for 30 days.

CI (`.github/workflows/ci.yml`) runs all of these, builds the `recipes-app` and `recipes-ocr`
images, and keeps them as a build artifact for 7 days. It does not push or deploy them.

## Layout

```text
backend/    Spring Boot 4.2, one package per feature (added from milestone 2)
frontend/   React 19 + Vite 8; src/features/ mirrors the backend packages
ocr/        text-recognition service
e2e/        Playwright tests
docs/       build plan and design hand-off
```
