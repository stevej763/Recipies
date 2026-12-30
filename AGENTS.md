# Recipes

A private recipe app for Steve: meals cooked and to cook, a shopping list that learns where things are bought, and help with hard-to-find ingredients in UK shops. React and Vite frontend, Java backend, Postgres. Nothing is built yet.

## Read first

1. `docs/build-plan.md`: scope, behaviour, architecture, data model, API and 12 milestones. Its “Instructions for the coding agent” section applies to all work.
2. `docs/design/design-notes.md`: layout widths, colours, type, states the prototype doesn’t show, and accessibility.
3. `docs/design/screenshots/`: 16 views each for phone (390 px), tablet (820 px) and browser (1440 px). Each shows the top of the screen, not the full scroll.
4. `docs/design/prototype/index.html`: the clickable prototype. It opens straight from disk with no network. Add `?screen=list` or another name to jump to a screen; the names are listed in the file. Exact sizes, spacing and wording are in its markup, and interactions are in `logic.js`.

`docs/design/fonts/` has the two fonts, with licences, ready to serve with the app.

## Which source wins

- The design wins on layout, wording and style. The plan wins on behaviour and data.
- Where the prototype and the design notes differ, follow the notes. One known case: outside the phone layout, the prototype’s pop-ups and messages have rounded corners, but the notes ask for square panels.
- The plan calls one filter “Not made yet”. Use the prototype’s “Not made”.

## Prototype limits

- All recipes, amounts, shops and swaps in it are made up. Don’t load them as real data.
- Don’t copy its code into the app. It uses inline styles and a small template runner, and keeps everything in memory.
- Importing, AI, sign-in and dates are faked.

## In the plan but not drawn

Build these in the same style, and show Steve the result:

- The start screen (enter or choose the PIN, or just view recipes) and the read-only view
- Deleting a recipe, choosing its cover photo, and its source link
- The latest “next time” note at the top of a recipe and in cook mode
- Changing the date of a cook
- Why a shop was suggested, and pinning a shop to an ingredient
- Marking a swap as worked or not
- “Same as another ingredient”
- Removing one recipe from the list, and the question about adding a second batch

## Exceptions to the global standards

- Instead of the default “No other auth schemes (JWT, API keys for the UI, PINs)” and the `add-auth` sign-in model, this project uses one household PIN with open reading, because it serves a single household on a home server reached only over the home network or VPN (Steve, 30 December 2026). Every `GET` under `/api` is public; every other request needs a server-side session unlocked with the PIN. The PIN is chosen in the app on first use, kept as a bcrypt hash, and limited to 5 wrong tries per address and 20 in all per 15 minutes. There are no accounts and no emails. See “The PIN” in the README.

## Decided

Hosting: Steve’s own home web server. Settle the details with him at milestone 12.

## Starting

Begin with milestone 1 in `docs/build-plan.md`. Work through the milestones in order and don’t deploy, buy services or add features without asking Steve.
