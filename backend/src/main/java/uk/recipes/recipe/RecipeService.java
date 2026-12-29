package uk.recipes.recipe;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import uk.recipes.ingredient.IngredientCatalogue;
import uk.recipes.ingredient.IngredientLineParser;
import uk.recipes.ingredient.ParsedLine;
import uk.recipes.recipe.RecipeApi.IngredientLine;
import uk.recipes.recipe.RecipeApi.RecipeRequest;
import uk.recipes.recipe.RecipeApi.RecipeView;
import uk.recipes.web.ProblemException;

@Service
@Transactional
public class RecipeService {

	static final String STALE = "This recipe was changed somewhere else. Reload it to see the latest version, then make your change again.";

	private static final Pattern STEP_NUMBER = Pattern.compile("^(?:[-•*–·]\\s+|(?:step\\s*)?\\d{1,3}\\s*[.):]\\s*)",
			Pattern.CASE_INSENSITIVE);

	private final RecipeRepository recipes;
	private final TagRepository tags;
	private final IngredientLineParser parser;
	private final IngredientCatalogue catalogue;
	private final Clock clock;

	RecipeService(RecipeRepository recipes, TagRepository tags, IngredientLineParser parser,
			IngredientCatalogue catalogue, Clock clock) {
		this.recipes = recipes;
		this.tags = tags;
		this.parser = parser;
		this.catalogue = catalogue;
		this.clock = clock;
	}

	public RecipeView create(UUID householdId, RecipeRequest input) {
		Recipe recipe = new Recipe(householdId);
		apply(recipe, input);
		return view(recipes.saveAndFlush(recipe));
	}

	@Transactional(readOnly = true)
	RecipeView get(UUID householdId, UUID id) {
		return view(live(householdId, id));
	}

	RecipeView update(UUID householdId, UUID id, RecipeRequest input) {
		if (input.version() == null) {
			throw ProblemException.field("version", "Send the version you edited.");
		}
		Recipe recipe = live(householdId, id);
		if (recipe.getVersion() != input.version()) {
			throw new ProblemException(HttpStatus.CONFLICT, STALE);
		}
		apply(recipe, input);
		return view(recipes.saveAndFlush(recipe));
	}

	/** Deleting archives, so purchase history survives and Undo can bring it back. */
	void archive(UUID householdId, UUID id) {
		live(householdId, id).archive(clock.instant());
	}

	RecipeView restore(UUID householdId, UUID id) {
		Recipe recipe = recipes.findByIdAndHouseholdId(id, householdId).orElseThrow(ProblemException::notFound);
		recipe.restore(clock.instant());
		return view(recipes.saveAndFlush(recipe));
	}

	private Recipe live(UUID householdId, UUID id) {
		return recipes.findByIdAndHouseholdId(id, householdId)
			.filter(r -> !r.isArchived())
			.orElseThrow(ProblemException::notFound);
	}

	private void apply(Recipe recipe, RecipeRequest input) {
		recipe.setDetails(input.title().strip(), blankToNull(input.description()), sourceUrl(input.sourceUrl()),
				input.servings(), input.prepMinutes(), input.cookMinutes(), clock.instant());
		recipe.replaceIngredients(lines(recipe.getHouseholdId(), input.ingredientLines()));
		recipe.replaceSteps(steps(input.stepLines()));
		recipe.replaceTags(tags(recipe.getHouseholdId(), input.tagNames()));
	}

	/** Headings start a section and aren't saved as lines. A line that can't be read is still saved. */
	private List<RecipeIngredient> lines(UUID householdId, List<String> typed) {
		List<RecipeIngredient> lines = new ArrayList<>();
		String section = null;
		for (ParsedLine line : parser.parseAll(typed)) {
			if (line.isSection()) {
				section = line.section().isEmpty() ? null : line.section();
				continue;
			}
			UUID ingredientId = line.name() == null ? null : catalogue.idFor(householdId, line.name());
			lines.add(new RecipeIngredient(lines.size(), section, line, ingredientId));
		}
		return lines;
	}

	/** One step per entry. Numbers typed at the start are dropped, because the method is numbered anyway. */
	public static List<String> steps(List<String> typed) {
		List<String> steps = new ArrayList<>();
		for (String step : typed) {
			if (step == null) {
				continue;
			}
			String text = STEP_NUMBER.matcher(step.strip()).replaceFirst("").strip();
			if (!text.isEmpty()) {
				steps.add(text);
			}
		}
		return steps;
	}

	private Set<Tag> tags(UUID householdId, List<String> typed) {
		Map<String, String> wanted = new LinkedHashMap<>();
		for (String name : typed) {
			String tidy = name == null ? "" : name.strip().replaceAll("\\s+", " ");
			if (!tidy.isEmpty()) {
				wanted.putIfAbsent(tidy.toLowerCase(Locale.ROOT), tidy);
			}
		}
		if (wanted.isEmpty()) {
			return Set.of();
		}
		Map<String, Tag> existing = new LinkedHashMap<>();
		for (Tag tag : tags.findByNames(householdId, wanted.keySet())) {
			existing.put(tag.getName().toLowerCase(Locale.ROOT), tag);
		}
		Set<Tag> result = new LinkedHashSet<>();
		wanted.forEach((key, name) -> result.add(existing.computeIfAbsent(key, k -> tags.save(new Tag(householdId, name)))));
		return result;
	}

	private static String sourceUrl(String url) {
		String tidy = blankToNull(url);
		if (tidy == null) {
			return null;
		}
		try {
			URI uri = new URI(tidy);
			String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
			if ((scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null) {
				return tidy;
			}
		}
		catch (URISyntaxException e) {
			// falls through to the message below
		}
		throw ProblemException.field("sourceUrl", "Use a web address that starts with https://");
	}

	private static String blankToNull(String text) {
		return text == null || text.isBlank() ? null : text.strip();
	}

	private static RecipeView view(Recipe recipe) {
		List<IngredientLine> lines = recipe.getIngredients().stream()
			.map(i -> new IngredientLine(i.getId(), i.getSection(), i.getRawText(), i.getName(),
					i.getQuantity() == null ? null : i.getQuantity().doubleValue(),
					i.getQuantityMax() == null ? null : i.getQuantityMax().doubleValue(), i.getUnit(),
					i.getPreparation(), i.isOptional(), i.isNeedsCheck()))
			.toList();
		List<String> tagNames = recipe.getTags().stream().map(Tag::getName)
			.sorted(String.CASE_INSENSITIVE_ORDER).toList();
		return new RecipeView(recipe.getId(), recipe.getTitle(), recipe.getDescription(), recipe.getSourceUrl(),
				recipe.getServings(), recipe.getPrepMinutes(), recipe.getCookMinutes(), recipe.getVersion(), tagNames,
				lines, recipe.getSteps().stream().map(RecipeStep::getText).toList(), 0, null);
	}
}
