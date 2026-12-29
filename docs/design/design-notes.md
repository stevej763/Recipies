# Recipe app design notes

> Copied on 29 December 2026 from https://claude.ai/artifact/LqwvmTd5Xxa13PBJT1pVuR. Links now point to the files in this folder.

Dec 28, 2026 · @Steve J

The [prototype](prototype/index.html) shows the layout, wording and behaviour of every main screen on phone, tablet and browser. This page holds what a coding agent can’t read from it. The [build plan](../build-plan.md) covers data, API and milestones.

Recipes, amounts, shops and swaps in the prototype are samples. Don’t load them as real data, and have a person check any swap or shop guide before release.

## Layout

| Width | Navigation | Recipes | Shopping list | Ingredient help |
| --- | --- | --- | --- | --- |
| Under 700 px | Bottom tabs | One column, picture on the left | One column | Sheet from the bottom, up to 88% of the height |
| 700 to 1079 px | Side rail, 104 px | Three columns | Two columns | Panel on the right, 440 px |
| 1080 px and up | Sidebar, 224 px | As many 270 px columns as fit | Two columns | Panel on the right, 440 px |

Recipe pages put ingredients beside the method when both fit, and stack them when they don’t. Settings sits at the foot of the sidebar, or at the top of Recipes on a phone.

## Style

| Token | Value | Use |
| --- | --- | --- |
| ground, surface | #FFFFFF | Pages, sheets, inputs, cook mode |
| ink | #1C1C1A | Text, messages, the 2 px rule above each section |
| muted | #5B5D58 | Secondary text |
| damson | #7D1D3F | Main buttons, links, ticks, next step in cook mode |
| damson-tint | #F6E9EE | Selected navigation, icon buttons |
| label-pink | #F3D3DC | Where to find an ingredient, lines to check |
| on-label | #3A0E1E | Text on label-pink |
| hairline | #E0E0DC | Lines between rows |
| input-line | #85877F | Input and chip borders |
| error | #A3270F | Error text |

- Headings use Newsreader at 500. Everything else uses Source Sans 3, 16 px for body and never under 14 px, except navigation labels and count badges on phones.
- Page titles are 36 px on phones and 48 px above that. Recipe titles are 38 px on phones, 44 px on tablets and 56 px in a wide browser.
- Corners are 2 px on buttons and inputs, and square on pictures, panels and labels.
- Don’t put cards in boxes. Separate sections with a 2 px ink rule and rows with a hairline.
- Keep label-pink for the uses above, so it always means “look here”.
- Host the fonts with the app so it doesn’t depend on Google Fonts.
- This version has a light theme only, including cook mode.

## Behaviour to keep

- **Add to list** adds everything in one tap and skips what’s in the cupboard. A message says what was skipped, and its Change button opens the full ingredient list to tick or untick.
- **Find or swap** appears in label-pink when the guide covers an ingredient that isn’t in the cupboard. Other ingredients show the usual shop as a link to the same panel.
- **I made this** saves today’s date in one tap, then offers to add a photo. Cook mode does the same when it finishes.
- **Finish shop** clears ticked items. If any have no known shop, it asks once where they came from. Items that keep go into the cupboard.
- **A swap** changes the shopping list and this cook, never the saved recipe.
- **Recipes without a photo** show a plain plate. The illustrated dishes are sample art.

## Importing a recipe

A link, pasted text and a photo all lead to the same Check the recipe screen. Nothing is saved until the user presses Save.

1. **Link:** fill in the form from the page’s recipe data. If there is none, say “We couldn’t read a recipe on that page” and open the box for pasted text.
2. **Pasted text:** sort the lines into name, ingredients and method without AI, then show them for checking.
3. **Marking a photo:** before reading, the user drags one box round the ingredients and one round the method. The method box is optional. “Use the whole photo” covers simple pages and people who can’t drag.
4. **Checking a photo:** show the photo above the form. Mark each line the reader was unsure of, and every line with a fraction, in label-pink with “Check this one” and “It’s right”.
5. **AI retry:** show “Try reading with AI” under the ingredients when a photo read badly and AI is switched on. The build plan’s “Importing a recipe” section defines “read badly”. Say that it sends the photo to the AI service. The user still checks the result.
6. **Saving:** allow it even with lines still marked. Keep the photo with the recipe.

## States the prototype doesn’t show

| State | What to show |
| --- | --- |
| Loading | Grey shapes where the cards or rows will be, with no spinner under one second |
| No recipes yet | “Add your first recipe”, with the link, photo and typing options |
| No signal | “No signal. Your ticks are saved on this phone.” above the list, until it syncs |
| Reading a photo | The photo with “Reading your photo”, and a way to cancel |
| Photo upload fails | The cook stays saved, with “Photo didn’t upload. Try again.” |
| AI ideas | “AI suggestion, not checked” on every answer, and “No ideas right now” if it fails |
| Deleting a recipe | Archive it and show a message with Undo |

## Accessibility and touch

- Make every control at least 44 px, and 72 px in cook mode.
- Meet 4.5:1 contrast for text. Never put text on top of a photo.
- Trap focus in panels, close them with Escape, and return focus to the button that opened them. The prototype doesn’t do this.
- Announce messages to screen readers, and leave any with a button on screen until dismissed.
- Keep the screen on in cook mode with the Screen Wake Lock API, and carry on normally where it isn’t available.
