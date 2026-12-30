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
docker compose -f compose.dev.yaml up -d   # Postgres and Garage (photos)
cd backend && ./mvnw spring-boot:run       # API on http://localhost:8080
cd frontend && npm install && npm run dev  # app on http://localhost:5173, /api goes to the backend
```

| Service | Address | Notes |
| --- | --- | --- |
| Postgres 18 | localhost:5432 | database, user and password are all `recipes` |
| Garage (S3) | localhost:3900 | bucket `recipes-photos`, development key in `compose.dev.yaml`. The app container uses it; `spring-boot:run` keeps photos in `backend/data/photos` unless `S3_ENDPOINT` is set (below) |

The backend's settings all have development defaults in `backend/src/main/resources/application.yaml`.
Override one by setting an environment variable, for example to keep photos in Garage:

```sh
S3_ENDPOINT=http://localhost:3900 S3_ACCESS_KEY=GK0123456789abcdef01234567 \
  S3_SECRET_KEY=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef ./mvnw spring-boot:run
```

To run the whole app as one container, as the end-to-end tests do:
`docker compose -f compose.dev.yaml --profile app up -d --build`, then open http://localhost:8080.

## Run it on the home server

`compose.yaml` runs Garage and the app, with secrets from `.env` and only the app's port
published. It has no Postgres: the app connects to your own Postgres 18, and Compose won't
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

- serve HTTPS. Session cookies are `Secure`, and installing to a phone's home screen needs HTTPS
- send `X-Forwarded-For`, `X-Forwarded-Proto` and `Host`. The app trusts these only from
  private-network addresses, which covers a proxy on the same server or the same home network
- allow request bodies of at least 11 MB, for photos

Photos are kept in the `recipes-home` Docker volumes, and everything else in your Postgres. Postgres is
backed up outside this app; a photo backup is postponed for now.

### Install on a phone

The app needs HTTPS for this, which the proxy provides.

- **iPhone:** open the app in Safari, tap Share, then Add to Home Screen. iOS 16.4 or later opens it in its
  own window.
- **Android:** open the app in Chrome, then tap Install app in the menu (or the prompt Chrome shows).

The icon is drawn in `frontend/public/icon.svg`. After changing it, run `node tools/app-icon/render.mjs`
to remake the PNGs.

## Tests

```sh
cd backend && ./mvnw verify                  # JUnit, with Postgres from Testcontainers
cd frontend && npm run typecheck && npm run lint && npm test
cd e2e && npm install && npx playwright install chromium
E2E_POSTGRES_CONTAINER=recipes-postgres-1 npx playwright test
                                             # needs the app container running; phone, tablet and browser widths
```

The app serves one household, so the end-to-end tests run one at a time and each starts by **deleting
everything the household owns**, using `psql` in the Postgres container that `E2E_POSTGRES_CONTAINER` names
(`e2e/tests/helpers.ts`). There is no default: point it only at a database you don't mind losing. To keep
your development data, run a second copy of the stack under another project name and port and set
`BASE_URL` to it, for example `BASE_URL=http://localhost:18080`.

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
answers. The phone's copy of the list, the shops and whether this phone is unlocked are kept in IndexedDB
(`frontend/src/offline/phone.ts`). Every change to the list (tick, move, keeps, add, remove, Finish shop)
shows at once, waits in a queue there, and goes to `POST /api/list/changes` straight away, when the app opens,
comes back to the front or reconnects (`frontend/src/features/shopping/sync.ts`). Each change has an id made on
the phone, recorded in `list_change`, so a change sent twice applies once. Locking keeps the phone's copy;
changes still waiting are sent once it is unlocked again. The service worker isn't used by `npm run dev`; try it
with the app container.

## Photo import

A photo of a recipe page is resized in the browser, then re-encoded on the server with no location data and
kept as a draft (`POST /api/imports/photo`). Nothing reads it until the user asks: `POST /api/imports/{id}/read`
sends it to Claude Sonnet (`ClaudeIdeasService.readPhoto`): the whole page, or with boxes drawn a smaller copy
of the page plus each box cropped at full size. Claude answers in a fixed JSON shape, marking any line it is
unsure of. `PhotoRecipeReader` then marks for checking every line with a fraction (readers often get them
wrong while sure of themselves), every line Claude was unsure of, and every amount that didn't parse or looks
misread. Saving keeps the photo as the recipe's source; discarding the draft, or leaving it 7 days, deletes it.
With no AI key, or once the month's AI allowance is used, the photo choice is hidden: paste or type instead.
(Milestone 10's on-server reader, RapidOCR, was removed at Steve's request on 30 December 2026.)

### The real-photo test

Put photos of real cookbook pages in `tools/photo-testset/photos/` (kept out of git), each with a `.json`
beside it giving the true ingredient lines, the method text and the boxes (the format is at the top of
`tools/photo-testset/run.py`). It reads through the app, so start the app container with a real key in
`ANTHROPIC_API_KEY`, not `RECIPES_AI_FAKE`, and `RECIPES_LIMITS_PHOTO_READS_PER_HOUR=100` (the set needs about
40 reads, over the usual 30 an hour). Each run costs money: about 2¢ a read, so roughly $1 for the 14 photos.

```sh
python3 tools/photo-testset/run.py   # writes docs/photo-import-test.md
```

It reads each photo with no boxes, one and two, scores the ingredient lines and checks every fraction was
marked.

## AI ideas

Only the backend calls Claude, with `ANTHROPIC_API_KEY`. With no key, `GET /api/ai` says `on: false` and the
app hides every AI button. The ingredient panel's “Ask for more ideas” asks Claude Opus for up to three swaps
(`POST /api/ingredients/{id}/ideas`) and “Look for other places to buy it” runs a web search
(`POST /api/ingredients/{id}/places`), each only when tapped. Both answers are kept for 90 days and shown
labelled “AI suggestion, not checked”. They send only the ingredient, its recipe line, the recipe's title and
the cupboard's ingredient names.

Every call is recorded in `ai_call` with its cost, worked out from the token counts in `ai/Prices.java`.
When all calls this calendar month (UTC) reach `RECIPES_AI_MONTHLY_LIMIT_USD` (default $5), AI pauses until
the 1st and the app says so. A refusal or an answer that doesn't fit the shape shows “No ideas right now” and
saves nothing. The tests, and the app in `compose.dev.yaml`, use `FakeIdeasService`
(`RECIPES_AI_FAKE=true`), so they spend nothing.

## Cook mode

`/recipes/{id}/cook?serves=6` shows one step at a time (`frontend/src/features/cooking/CookModePage.tsx`).
Recipes don't record which step uses which ingredient, so the line under each step comes from the
ingredient names in its text (`steps.ts`); the Ingredients button shows them all, scaled. The screen is kept
on with the Screen Wake Lock API, which needs HTTPS (or localhost) and is asked for again each time the app
comes back to the front; where it's missing or refused, cook mode says the screen may sleep. The current step
is kept in `localStorage` for 12 hours so it survives switching apps; leaving with ✕, or finishing forgets
it. Finish logs today's cook at the portions being cooked and opens “How did it go?”.

## The PIN

There are no accounts. Anyone who can reach the app can read everything: every `GET` under `/api` is open.
Every change (adding or editing recipes, AI, the list, the cupboard, shops, cooks and photos) needs a
session unlocked with the household's PIN (`backend/src/main/java/uk/recipes/auth/`). The first visit
chooses the PIN (4 to 8 numbers, kept as a bcrypt hash in `household.pin_hash`), and Settings changes it,
which locks every other device. An unlock lasts 30 days in that browser; Lock this device in Settings ends it.
Wrong PINs are limited to 5 per network address and 20 in all per 15 minutes
(`RECIPES_LIMITS_PIN_PER_ADDRESS`, `RECIPES_LIMITS_PIN_TOTAL`).

When the app opens without an unlock, it offers the PIN or **Just view recipes**: a read-only view under
`/view` with the recipes, each recipe and cook mode, and nothing that changes anything.

**Forgotten the PIN?** Clear it in your Postgres, then choose a new one the next time the app opens:

```sh
psql -U <user> -d <database> -c "update household set pin_hash = null;"
```

Until a new one is chosen, whoever opens the app first chooses it.

### Judgment calls

- The rule is by method: `GET` is open, anything else needs the PIN. Import drafts, the shopping list and the
  cupboard can be read without it too, as Steve asked for “pretty much anything read-only”.
- The overall limit of 20 wrong PINs in 15 minutes stops a 4-digit PIN being guessed from many addresses. It
  also means someone guessing can make you wait up to 15 minutes; on a home network or VPN that is unlikely.
- The read-only view leaves out what is about this household rather than the recipe: adding to the list,
  “I made this”, where to buy things, swaps, the cupboard and adding photos. It keeps the cooking log's dates
  and notes. Finishing cook mode there just goes back to the recipe.
- Locking doesn't warn about list changes still waiting, as signing out did, because nothing is lost: they
  are sent once the phone is unlocked again.

## Layout

```text
backend/    Spring Boot 4.2, one package per feature (added from milestone 2)
frontend/   React 19 + Vite 8; src/features/ mirrors the backend packages
tools/      the real-photo test for photo reading
e2e/        Playwright tests
docs/       build plan and design hand-off
```
