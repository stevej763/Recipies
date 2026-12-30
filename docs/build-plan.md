# Recipe app build plan

> Copied on 29 December 2026 from https://claude.ai/artifact/7pB3Bf7uRTiqy6bJV3VFFg. Links now point to the files in this folder.

Dec 28, 2026 · @Steve J

The app is a private, installable website for recording the meals Steve cooks and buying their ingredients in UK shops. It is built in 12 milestones, each testable on its own. Recipe import and everything else work without AI. AI only adds extra ideas for swaps and places to look, and an optional second try at a photo the app cannot read.

## Scope

### Asked for by Steve

- A collection of meals Steve can make and has made, with a simple layout
- Optional photos of past dishes on each recipe
- A shopping list that takes all of a recipe’s ingredients in one go and learns where each one is bought
- Help with hard-to-find ingredients: which UK supermarkets to try, or alternatives that may already be at home
- A household PIN for changes; reading is open (changed from user sign-in on 30 December 2026)
- React and Vite frontend, Java backend, Postgres
- Good on a phone, a tablet and a desktop browser

### Added and agreed with Steve

- Import a recipe from a link or photo, inside the app and without AI where possible
- A cupboard list
- A cooking log with date, photos, rating and a “next time” note
- A shopping list grouped by shop that merges duplicates and works with poor signal
- Cook mode with large text, scaled portions and a screen that stays on

### Decisions

| Decision | What it means for the build |
| --- | --- |
| Just Steve for now | No sharing, invitations or member screens. Data still belongs to a household record, so sharing can be added later without moving data |
| Big UK chains only | Start with Tesco, Sainsbury’s, Asda, Morrisons, Waitrose, Aldi, Lidl, M&S, Co-op, Iceland and Ocado. A shop can still be added by hand |
| Small AI use where needed | AI runs only when the user taps a button, within a monthly limit |
| A website saved to the phone | Installable web app, no app store release |

### Not in this version

Live stock, live prices, online ordering, nutrition, meal planning, public recipe sharing and tracking exact cupboard quantities.

## Finding ingredients in UK shops

The app should say where an ingredient is likely to be found and link to that shop’s own search page. It should not claim live stock or prices, because no official source for them turned up.

### What data exists

| Source | What was found | Decision |
| --- | --- | --- |
| Official supermarket APIs | None found. Data sellers say [Tesco](https://www.pepesto.com/supermarkets/tesco-gb/) and [Sainsbury’s](https://www.pepesto.com/supermarkets/sainsburys/) have no public developer API | Nothing to build on |
| Reading supermarket websites | [Tesco’s terms](https://www.tesco.com/help/terms-and-conditions) limit content to personal, non-commercial use, claim database rights, and name one permitted AI agent, which is not Claude. [Ocado’s terms](https://www.ocado.com/content/terms-conditions-purchase-consumer) allow its content only for placing orders | Do not scrape or store their pages |
| Paid data feeds such as [Pepesto](https://www.pepesto.com/supermarkets/sainsburys/) | Covers six UK grocers from their public pages, and states no retailer agreement | Do not depend on it |
| [Open Food Facts](https://openfoodfacts.github.io/openfoodfacts-server/api) | Free, with no promise of accuracy. Limits are 15 product reads and 10 searches a minute. [Combined databases must also be released as open data](https://support.openfoodfacts.org/help/en-gb/12-api-data-reuse/94-are-there-conditions-to-use-the-api) | Not used. It could support barcode scanning later, in a separate table |

The terms of Sainsbury’s, Asda, Morrisons, Waitrose, Aldi and Lidl were not read. The design does not need them, because the app never reads their sites. This is a reading of published terms, not legal advice.

### What the ingredient help panel shows

An ingredient shows a “Find or swap” button when the built-in guide covers it and it is not in the cupboard. Otherwise its usual shop is the link, or “Find” if no shop is known. All open the same panel, which shows these in order, leaving out any that have nothing to show:

1. **Bought before.** Shops where the user has bought it, with the date of the last time.
2. **Already in the cupboard.** Swaps whose substitute is in the cupboard list.
3. **Built-in guide.** What it is, the likely aisle, the chains that commonly carry it, and other swaps.
4. **Check a shop.** Buttons that open a shop’s own search page in a new tab, which shows live stock.
5. **Ask for more ideas.** An AI request, only when the user taps it.

Every place is labelled with how it is known: “You bought it here”, “Commonly stocked” or “AI suggestion, not checked”. Never use “in stock”.

### The built-in guide

Start with about 100 ingredients that are awkward to find in the UK, such as gochujang, sumac, tamarind paste, masa harina and shaoxing wine. Store them as a reviewed JSON file loaded by a database migration. Each entry needs a description, aisle, likely shops, at least one swap with a ratio, a note on how the dish changes, and a review date. Draft entries need a person’s check before release; do not copy text from shop or recipe sites.

## Screens and behaviour

The [prototype](design/prototype/index.html) and [design notes](design/design-notes.md) set the layout, wording and visual style. Steve chose the Cookbook look, and it is the only one in this folder. This section fixes what each screen must do.

| Screen | Must do |
| --- | --- |
| Start | Enter the PIN, or choose one on first use, or “Just view recipes” in a read-only view. Change the PIN and lock this device in Settings. (Replaced accounts on 30 December 2026; see Security) |
| Recipes | Search by title, ingredient or tag. Filter by All, Made, Not made yet and Few to buy. Add a recipe by link, photo, pasted text or typing |
| Recipe | Ingredients, steps, portions control, cooking log, “I made this”, “Start cooking”, “Add to list”, ingredient help on each ingredient |
| Edit recipe | Paste or type ingredients one per line, reorder, add steps and tags. Only a title is required |
| Shopping list | Items grouped by shop, tick off, change shop, add by hand, finish shop |
| Cupboard | Add and remove ingredients. Mark staples as “always have” |
| Settings | Choose and order shops, add a local shop, change the PIN, lock this device, export data |

Two more screens open from these. **Check the recipe** shows the draft beside its source, with doubtful lines highlighted. **Cook mode** fills the screen with one step at a time.

Main navigation has three places: Recipes, Shopping list and Cupboard. Test at 390, 820 and 1440 pixels wide. All actions must work by touch and by keyboard.

### Recipes and dishes made

- A recipe counts as made once it has at least one cook event. Do not store a separate flag.
- “I made this” saves today’s date in one tap. Date and photos can be changed afterwards.
- The newest dish photo is the recipe’s cover unless the user picks another. With no dish photo, a recipe imported from a photo or a link uses that photo or the page’s picture.
- Keep each ingredient line exactly as typed, beside the parsed amount, unit and ingredient. If parsing fails, save the line anyway.
- Deleting a recipe archives it, so purchase history survives.

* Each cook can have a “make it again” value (Not again, Good or Favourite) and a “next time” note. Both are optional. Show the latest note at the top of the recipe and in cook mode.
* “Few to buy” shows recipes with four or fewer ingredients missing from the cupboard. Ignore optional ingredients, and count a line that could not be parsed as missing.

### Importing a recipe

Every import opens as a draft beside its source. Nothing joins the collection until the user presses Save, which is allowed even with lines still marked “Check this one”.

**From a link**

1. The server fetches the page and reads the [recipe data many sites embed](https://developers.google.com/search/docs/appearance/structured-data/recipe?authuser=0) for search engines. Support JSON-LD first, then microdata.
2. It fills in the title, portions, times, ingredients and steps, and keeps the source link. Changed at Steve’s request on 30 December 2026, for private use only: it also downloads the recipe’s main picture (from the recipe data, else the page’s sharing picture) with the same address, size and time limits as the page, and keeps it as a web photo that is the cover until the recipe has a dish photo. A missing or broken picture is skipped and the recipe imports anyway.
3. If the site blocks the request or has no recipe data, open “Paste the recipe text”, which is also always offered on Add a recipe. The app sorts pasted lines into ingredients and steps using fixed rules.

This was measured on 1,170 saved pages from 664 recipe sites, the test files of the open-source [recipe-scrapers](https://github.com/hhursev/recipe-scrapers) project. 81% had both ingredients and steps in JSON-LD. That included every saved page from BBC Good Food, BBC Food, Jamie Oliver, Mob, Tesco Real Food, Waitrose, the Guardian and Great British Chefs. The pages are saved copies, so live sites may differ or refuse the request.

**From a photo**

1. The user takes or picks a photo, straightens it, and draws a box round the ingredients, then an optional one round the method. This stops two-column pages being mixed together. “Use the whole photo” skips the boxes.
2. Changed at Steve’s request on 30 December 2026: AI (Claude Sonnet) is the only reader, so every photo read is sent to Anthropic. With boxes, it gets a smaller copy of the whole page plus each box cut out at full size. The on-server reader (RapidOCR) built in milestone 10 was removed the same day. With no API key, or once the monthly limit is reached, “Read from a photo” is hidden; paste or type instead. A refusal or bad answer says the photo couldn’t be read and keeps the draft.
3. The review screen shows the photo beside the text. Highlight every fraction, every line the reader marked as unsure, and every amount that did not parse or looks misread, for checking.
4. If the photo read badly, offer typing. Read badly means it isn’t a recipe, no ingredient lines were found, or at least half of them were marked unsure. Do not count lines marked only because they contain a fraction.
5. Saving keeps the photo with the recipe as its source, never as a dish photo. It is the cover until the recipe has a dish photo. Discarding the draft, or leaving it for 7 days, deletes it.

Expect printed pages to work and handwriting to need checking. Before AI was chosen, [RapidOCR](https://github.com/RapidAI/RapidOCR) and Tesseract were tried; the results on 14 real cookbook photos are in `docs/photo-import-test.md`.

### Adding a recipe to the list

1. Scale amounts to the chosen portions.
2. Add everything that is not in the cupboard, in one tap. A message names what was skipped, and its Change button opens the full ingredient list to tick or untick.
3. Merge the items into the active list by ingredient.
4. Fill in the shop from what the app has learned.

Amounts add only within the same kind of unit. Use 1 tsp = 5 ml and 1 tbsp = 15 ml. Never convert between weight and volume.

| Already on the list | Added | Result |
| --- | --- | --- |
| 200 g flour | 0.5 kg flour | 700 g flour |
| 100 ml milk | 2 tbsp milk | 130 ml milk |
| 1 onion | 100 g onion | One onion row showing 1 + 100 g |
| Salt, no amount | 5 g salt | One salt row showing 5 g |

Each amount remembers its recipe, so removing a recipe from the list takes away only its share. Adding the same recipe twice asks whether to add another batch.

### Learning where things are bought

- The list has a “Shopping at” selector. Ticking an item records a purchase at that shop.
- With no shop selected, use the shop the item is grouped under. If it has none, record no purchase, and offer one “Where did you get these?” prompt when the user presses Finish shop. Finish shop clears ticked items and puts those that keep into the cupboard.
- Unticking an item removes the purchase it recorded.
- Score each shop as the sum of `0.5 ^ (days since purchase / 90)` over its purchases. The highest score wins, and a tie goes to the most recent purchase.
- A shop the user pins for an ingredient always wins.
- Changing the shop on one list item does not pin it. The next purchase teaches the app.
- Show the reason, such as “Lidl, 3 of your last 4 times”.

Example: two Tesco purchases 180 days ago score 0.5 in total. One Lidl purchase today scores 1.0, so Lidl is suggested.

### Using the list with poor signal

- The list opens from the phone’s own copy first, then refreshes.
- Ticking, unticking, changing shop, adding or removing items and Finish shop all work offline. Show “No signal. Your ticks are saved on this phone.” until they are sent.
- Each change carries its own ID, so sending it twice has no extra effect. A purchase uses the time of the tick, not the time it was sent.
- Send waiting changes when the app opens, comes back to the front or reconnects. If two devices change the same field, the last change to reach the server wins. Ignore changes to an item that has been deleted.
- Request [persistent storage](https://webkit.org/?p=14403), because browsers can clear unused data. Signing out clears the phone’s copy, after a warning if changes are waiting.

### Cook mode

- One step at a time in large text, with the scaled ingredients one tap away and previous and next buttons.
- Keep the screen on while cook mode is open. Home screen apps on iPhone need [iOS 18.4 or later](https://bugs.webkit.org/show_bug.cgi?id=254545); on older phones, say the screen may sleep.
- Return to the same step after switching apps. The last step offers “I made this”.

### Swaps

- Rank swaps in this order: marked as worked, in the cupboard, built-in, AI.
- Show the ratio and what changes, such as “use half as much; less smoky”.
- Using a swap changes the shopping list and the next cook of that recipe, then ends when that cook is logged. Changing the recipe is a separate, explicit choice.
- Afterwards the user can mark a swap as worked or did not work. Hide those that did not.
- If a swap may add a common allergen that the original lacks, say so. Tell the user to check the label and never call a swap allergy-safe.

## Architecture and stack

Build one repository with one app container. (Milestone 10 added a text-recognition container; it was removed with RapidOCR on 30 December 2026.) Spring Boot serves the API under `/api` and the built React app from the same address, which keeps session cookies simple.

| Part | Choice | Notes |
| --- | --- | --- |
| Backend | Java 25, Spring Boot 4.2 | [4.2 has free support to 31 December 2027](https://endoflife.date/spring-boot). Use Maven |
| Database | PostgreSQL 18, Flyway | [Supported to November 2030](https://endoflife.date/postgresql). Version 19 is only at its first release |
| Data access | Spring Data JPA | Plain SQL for search and shop scoring |
| Frontend | React 19, Vite 8, TypeScript, React Router, TanStack Query | Take the newest compatible releases and commit the lockfile |
| Installable app | `vite-plugin-pwa` | Version 2 supports Vite 8. Cache the app’s own files. Keep the shopping list and waiting changes in IndexedDB, using Dexie |
| Photos | S3-compatible storage behind a `PhotoStore` interface | Local folder in development |
| AI | Claude through the official Java SDK, `com.anthropic:anthropic-java` | Called only from the backend |
| Tests | JUnit with Testcontainers, Vitest, Playwright | Playwright runs at all three widths |

Hosting: Steve’s own home web server (decided 29 December 2026). The details are settled at milestone 12.

Link import uses jsoup in the Java backend. Photo import uses Claude Sonnet through the same `IdeasService` as the other AI calls.

### Repository layout

```text
backend/    Spring Boot app, one package per feature:
            auth, recipe, importing, cooking, shopping, shop, ingredient, cupboard, ai, photo
frontend/   React app, src/features/ mirrors the backend packages
tools/      the real-photo test set for photo reading (photos kept out of git)
e2e/        Playwright tests
docs/       this plan, exported as markdown, and the design hand-off
compose.yaml      production on the home server: S3-compatible storage and the app, using a separate Postgres
compose.dev.yaml  development: the same plus its own Postgres
```

### Security

- Changed at Steve’s request on 30 December 2026: there are no accounts. The app serves one household. Reading is open to anyone (every `GET` under `/api`); every change needs a server-side session unlocked with the household’s PIN, in Postgres, with a `Secure`, `HttpOnly`, `SameSite=Lax` cookie. Do not put tokens in browser storage.
- The PIN is 4 to 8 numbers, chosen on first use and kept as a bcrypt hash. Changing it locks every other device.
- Keep CSRF protection on. Limit wrong PINs per address and in total.
- The household is the one in the database, never taken from the request.
- Photos: accept JPEG, PNG and WebP up to 10 MB. Resize in the browser to 2048 pixels, then re-encode on the server to remove location data. Serve them through the API, like the rest of reading.
- Keep secrets in environment variables, with a checked-in `.env.example`.

* Link import: allow only `http` and `https`, refuse private and local network addresses, and check again after every redirect. Stop at 10 seconds or 5 MB. Treat page text as plain text and never run its scripts.

Passkeys could replace the PIN later: [Spring Security supports them](https://docs.spring.io/spring-security/reference/7.2/servlet/authentication/passkeys.html).

### AI calls

- Put all calls behind an `IdeasService` interface with a fake version for tests. With no API key, hide the button.
- Default to `claude-opus-5-6` for swaps and places and `claude-sonnet-5-6` for photos (checked against Anthropic’s model list on 30 December 2026), with both model names in settings. These models require Anthropic to retain data for 30 days.
- Send only the ingredient, its recipe line, the recipe title and cupboard ingredient names. For photo reading, send only the photo. Never send anything about the household.
- Use structured output for swaps and photo reading. Accept a result only when the stop reason is `end_turn`; otherwise show “No ideas right now” and keep the built-in results.
- Save results as unconfirmed AI swaps and reuse them for 90 days.
- Web lookup is a separate request for places to buy. Set the location to GB, allow at most two searches, and block supermarket domains. Show the answer with its source links, [as Anthropic requires](https://platform.claude.com/docs/en/agents-and-tools/tool-use/web-search-tool).
- Record tokens, searches and cost for every call. Stop at a monthly limit, set to $5 by default. The limit covers all households together and runs by calendar month in UTC.

A rough estimate is $2 to $3 a month for 30 swap requests and 10 web lookups. It assumes about 3 cents a swap and 10 to 15 cents a lookup, at $4 per million input tokens, $20 per million output tokens and $10 per 1,000 searches. Reading a photo with Sonnet should cost about 2 cents each time. Measure real use before raising the limit.

## Data model

There is one household (since 30 December 2026; before then every user got one at sign-up), and all personal data belongs to it. Rows with an empty `household_id` are built-in and read-only. Use UUID keys and UTC timestamps.

| Table | Main columns |
| --- | --- |
| `household` | name, pin\_hash (empty until a PIN is chosen). Exactly one row |
| `shop` | household\_id (nullable), name, kind, search\_url\_template (nullable) |
| `household_shop` | household\_id, shop\_id, enabled, position |
| `ingredient` | household\_id (nullable), name, aisle, keeps |
| `ingredient_alias` | ingredient\_id, household\_id (nullable), alias |
| `recipe` | household\_id, title, description, source\_url, servings, prep\_minutes, cook\_minutes, cover\_photo\_id, archived\_at, version |
| `recipe_ingredient` | recipe\_id, position, section, raw\_text, ingredient\_id (nullable), quantity, quantity\_max, unit, preparation, optional, needs\_check |
| `recipe_step` | recipe\_id, position, text |
| `tag`, `recipe_tag` | household\_id, name; recipe\_id, tag\_id |
| `cook_event` | recipe\_id, cooked\_on, servings, make\_again (not\_again, good or favourite, nullable), next\_time\_note |
| `photo` | household\_id, recipe\_id, cook\_event\_id (nullable), kind (dish, source or web), storage\_key, width, height |
| `shopping_list` | household\_id, status. At most one active list per household |
| `shopping_item` | list\_id, ingredient\_id (nullable), name, shop\_id (nullable), shop\_source, checked\_at, version |
| `shopping_item_amount` | item\_id, recipe\_id (nullable), batch\_id, quantity (nullable), unit |
| `purchase` | household\_id, ingredient\_id, shop\_id, purchased\_at, shopping\_item\_id (unique, nullable) |
| `shop_pin` | household\_id, ingredient\_id, shop\_id. One per ingredient |
| `cupboard_item` | household\_id, ingredient\_id, always\_have |
| `ingredient_guide` | ingredient\_id, description, aisle\_hint, reviewed\_on |
| `ingredient_guide_shop` | ingredient\_id, shop\_id |
| `substitution` | household\_id (nullable), ingredient\_id, substitute\_id, ratio\_text, effect, allergen\_note, origin (built\_in, ai or user), created\_at |
| `substitution_verdict` | household\_id, substitution\_id, worked |
| `ai_call` | household\_id, purpose, model, input\_tokens, output\_tokens, searches, cost\_usd, status, created\_at |

The keeps flag marks things that go into the cupboard after Finish shop. These tables support import, offline use, swaps and changes to that flag:

| Table | Main columns |
| --- | --- |
| `import_draft` | household\_id, kind (link, text or photo), source\_url, photo\_key, draft (JSON), created\_at. Deleted on save or after 7 days |
| `list_change` | household\_id, change\_id (unique), applied\_at. Records which offline changes have been applied |
| ingredient\_setting | household\_id, ingredient\_id, keeps. Overrides the built-in value |
| active\_swap | household\_id, recipe\_id, ingredient\_id, substitution\_id. Deleted when that cook is logged |

Clearing ticked items must keep their purchases, so set `purchase.shopping_item_id` to null when an item is deleted. Items typed by hand create a household ingredient if no name or alias matches.

## API

Use JSON, and return errors as `application/problem+json` with field-level messages. Updates to recipes and shopping items send `version`; a stale version returns 409. Generate the frontend’s types from the OpenAPI description.

| Area | Endpoints |
| --- | --- |
| Session | `GET /api/session`; `POST /api/session/pin` (choose the first PIN), `/unlock`, `/lock`; `PUT /api/session/pin` (change it) |
| Recipes | `GET, POST /api/recipes`; `GET, PUT, DELETE /api/recipes/{id}`; `POST /api/ingredients/parse` |
| Dishes made | `POST /api/recipes/{id}/cooks`; `PATCH, DELETE /api/cooks/{id}`; `POST /api/cooks/{id}/photos`; `GET, DELETE /api/photos/{id}` |
| Shopping | `GET /api/list`; `POST /api/list/preview` and `/api/list/recipes`; `DELETE /api/list/batches/{batchId}`; `POST /api/list/items`; `PATCH, DELETE /api/list/items/{id}`; `POST /api/list/finish` |
| Shops | `GET, POST /api/shops`; `PATCH, DELETE /api/shops/{id}`; `PUT, DELETE /api/ingredients/{id}/shop-pin` |
| Cupboard | `GET /api/cupboard`; `PUT, DELETE /api/cupboard/{ingredientId}` |
| Ingredient help | `GET /api/ingredients?q=`; `GET /api/ingredients/{id}/help`, POST /api/ingredients/{id}/merge; `POST /api/ingredients/{id}/ideas`; `POST /api/ingredients/{id}/places`; `PUT /api/substitutions/{id}/verdict` |
| Export | `GET /api/export` returns a zip of JSON and photos |

Import and offline use add these:

| Area | Endpoints |
| --- | --- |
| Import | `POST /api/imports/link`, `/text` and `/photo`; `GET, DELETE /api/imports/{id}`; `POST /api/imports/{id}/read` with no boxes, an ingredients box, or both boxes; `POST /api/imports/{id}/read-with-ai`; `POST /api/imports/{id}/save` |
| Offline list | `POST /api/list/changes` takes a batch of changes with their IDs and returns the current list |

The API also has `POST /api/recipes/{id}/restore` for Undo after deleting, `PUT, DELETE /api/recipes/{id}/swaps/{ingredientId}` for the active swap, and `PUT /api/ingredients/{id}/keeps`. `GET /api/recipes` returns how many ingredients are missing, for Few to buy.

`finish` accepts an optional shop for each item that has none, which is how the “Where did you get these?” answer is saved. `merge` takes the ingredient to keep and works only on household ingredients; built-in ones can only be kept.

Changes sent to `/api/list/changes` do not carry `version`; they follow the poor-signal rules above instead of returning 409.

## Milestones

Build in this order, one pull request or more per milestone. A milestone is done when its checks pass as automated tests and the app still runs from a clean checkout.

| # | Milestone | Done when |
| --- | --- | --- |
| 1 | Skeleton | `docker compose -f compose.dev.yaml up` starts the dependencies. Backend and frontend run with one command each. CI builds, runs all tests and produces the containers. Changed at Steve’s request on 30 December 2026: CI was removed; the tests run locally |
| 2 | Sign-in | Anyone can sign up, sign in, change their password and sign out. A second user gets 404 for the first user’s data. Changed at Steve’s request on 29 December 2026: the allowed-address list and password reset by email are postponed. Replaced on 30 December 2026 by one household PIN with open reading |
| 3 | Recipes | A recipe can be created from pasted ingredient lines, edited, searched, scaled and archived. A line that cannot be parsed is still saved |
| 4 | Import from a link | Saved test pages with JSON-LD and microdata fill a draft correctly. A page without recipe data offers pasting. Private addresses, unsafe redirects and oversized pages are refused |
| 5 | Cooking log | “I made this” moves a recipe to Made. A “make it again” value and a note can be added, and the latest note shows on the recipe. A phone photo uploads and carries no location data |
| 6 | Shopping list and cupboard | All four merge examples pass. One tap adds a recipe, skips cupboard items and names them. Finish shop moves items that keep into the cupboard. Removing a batch leaves the other recipes’ amounts intact |
| 7 | Shop learning and ingredient help | The Tesco and Lidl scoring example passes. A pin overrides it. Unticking removes a purchase. The guide shows labelled places and ranked swaps with no API key set |
| 8 | List with poor signal | With the network off, the list opens and items can be ticked. On reconnecting, each change applies once, even if sent twice, with the original purchase time |
| 9 | Cook mode | Steps, scaled amounts and the latest note show. The screen stays on where supported. The current step survives switching apps |
| 10 | Import from a photo | Skipped at Steve’s request on 30 December 2026. The photo flow, the on-server reader (RapidOCR) and a test set of 14 real cookbook photos were built and tried, with the results in `docs/photo-import-test.md`: 88% of ingredient lines read exactly with a box drawn, but curved pages lost whole lines and whole-photo reading was poor. Photo reading moves to AI as the main reader in milestone 11 |
| 11 | AI ideas | Swaps, places and photo reading work through a fake in tests. Photo reading uses Claude Sonnet as the main reader, with no tap needed (decided by Steve on 30 December 2026); rerun the 14-photo test set against it and record the results. Bad output, a refusal, no key and the monthly limit each leave everything else working. Rerun on 30 December 2026 (`docs/photo-import-test-sonnet.md`): Sonnet read all 118 ingredient lines exactly, with or without boxes, against RapidOCR's 88% with a box drawn; 40 reads cost $0.47 |
| 12 | Release | Installs to a home screen on iPhone and Android. All screens work at three widths with no serious accessibility failures. A backup has been restored successfully. Changed at Steve’s request on 30 December 2026: Postgres is backed up by Steve outside this app, and the photo backup is postponed. HTTPS and DNS are already in place through his nginx proxy, Let’s Encrypt and Pi-hole, reachable only at home or on his VPN |

Milestones 1 to 7 cover Steve’s first request plus link import and the cooking log, so the app is worth using from there.

### Instructions for the coding agent

- Read this plan and the design hand-off before starting. If they conflict, the design wins on layout and this plan wins on behaviour and data.
- Write the tests for merging, scaling, shop scoring and offline changes before the code.
- Check library versions and the Claude SDK against their current documentation, not memory.
- Open each shop’s search link by hand before adding it. Leave the link empty if it does not work.
- Do not deploy, buy services or add features outside this plan without asking Steve.

## Risks

| Risk | Response |
| --- | --- |
| The built-in guide is wrong or goes out of date | Label places as “commonly stocked”, show the review date and let the user’s own purchases outrank it |
| Ingredient names do not match, such as “spring onions” and “scallions” | Use aliases, and offer “Same as another ingredient” in the help panel, which merges the two and moves their history |
| Ticking does not reflect where the shopping was really done | Keep the “Shopping at” selector visible while ticking, and let the user correct it |
| AI gives a poor swap | Keep it unconfirmed, show what changes and let the user reject it |

Photo import is the least certain part. If the real-photo test against Sonnet goes badly, release without it and keep link, paste and typing.

## Open question for Steve

Milestones 1 to 11 can be built without this answer.

- [x] Where should it be hosted? Decided by Steve on 29 December 2026: on his own home web server.
- [x] Which email service should send password resets? None: accounts were replaced by a household PIN on 30 December 2026.
