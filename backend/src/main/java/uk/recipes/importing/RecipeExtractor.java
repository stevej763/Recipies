package uk.recipes.importing;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the recipe data many sites embed for search engines (https://schema.org/Recipe): JSON-LD
 * first, then microdata. Everything comes out as plain text; nothing in the page is run, and photos
 * are not copied.
 */
@Component
class RecipeExtractor {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final Pattern NUMBER = Pattern.compile("\\d+");
	private static final Pattern HOURS = Pattern.compile("(\\d+)\\s*(?:h|hr|hrs|hour|hours)\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern MINS = Pattern.compile("(\\d+)\\s*(?:m|min|mins|minute|minutes)\\b", Pattern.CASE_INSENSITIVE);

	Optional<ExtractedRecipe> extract(String html, URI baseUri) {
		Document page = Jsoup.parse(html, baseUri.toString());
		Optional<ExtractedRecipe> found = fromJsonLd(page);
		if (found.isEmpty()) {
			found = fromMicrodata(page);
		}
		return found.map(recipe -> recipe.withImageUrl(imageAddress(
				recipe.imageUrl() != null ? recipe.imageUrl() : page.select("meta[property=og:image]").attr("content"),
				baseUri)));
	}

	/** The recipe's own picture, else the page's sharing picture, as an absolute http or https address. */
	static String imageAddress(String found, URI baseUri) {
		if (found == null || found.isBlank()) {
			return null;
		}
		try {
			URI uri = baseUri.resolve(new URI(found.strip().replace(" ", "%20")));
			String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
			return (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null ? uri.toString() : null;
		}
		catch (URISyntaxException | IllegalArgumentException e) {
			return null;
		}
	}

	// JSON-LD

	private Optional<ExtractedRecipe> fromJsonLd(Document page) {
		for (Element script : page.select("script")) {
			if (!script.attr("type").strip().toLowerCase(Locale.ROOT).startsWith("application/ld+json")) {
				continue;
			}
			JsonNode root;
			try {
				root = JSON.readTree(script.data());
			}
			catch (JacksonException e) {
				continue; // a broken block; try the next, then microdata
			}
			List<JsonNode> recipes = new ArrayList<>();
			findRecipes(root, recipes, 0);
			for (JsonNode node : recipes) {
				ExtractedRecipe recipe = fromJsonNode(node);
				if (recipe.hasContent()) {
					return Optional.of(recipe);
				}
			}
		}
		return Optional.empty();
	}

	private static void findRecipes(JsonNode node, List<JsonNode> found, int depth) {
		if (node == null || depth > 8) {
			return;
		}
		if (node.isArray()) {
			node.forEach(child -> findRecipes(child, found, depth + 1));
			return;
		}
		if (!node.isObject()) {
			return;
		}
		if (isRecipeType(node.get("@type"))) {
			found.add(node);
			return;
		}
		for (String key : List.of("@graph", "mainEntity", "mainEntityOfPage", "itemListElement", "item")) {
			findRecipes(node.get(key), found, depth + 1);
		}
	}

	private static boolean isRecipeType(JsonNode type) {
		if (type == null) {
			return false;
		}
		if (type.isArray()) {
			for (JsonNode t : type) {
				if (isRecipeType(t)) {
					return true;
				}
			}
			return false;
		}
		return isRecipeTypeName(type.asString(""));
	}

	private static boolean isRecipeTypeName(String type) {
		String t = type.strip();
		return t.equals("Recipe") || t.endsWith("/Recipe") || t.endsWith(":Recipe");
	}

	private ExtractedRecipe fromJsonNode(JsonNode node) {
		JsonNode ingredients = node.has("recipeIngredient") ? node.get("recipeIngredient") : node.get("ingredients");
		List<String> lines = new ArrayList<>();
		for (String value : strings(ingredients)) {
			addIfText(lines, plain(value));
		}
		List<String> steps = new ArrayList<>();
		instructions(node.get("recipeInstructions"), steps, 0);
		Integer prep = minutes(string(node.get("prepTime")));
		Integer cook = minutes(string(node.get("cookTime")));
		if (prep == null && cook == null) {
			cook = minutes(string(node.get("totalTime")));
		}
		return new ExtractedRecipe(plain(string(node.get("name"))), plain(string(node.get("description"))),
				yieldOf(node.get("recipeYield")), prep, cook, lines, steps, image(node.get("image"), 0));
	}

	/** schema.org allows an address, an ImageObject, or a list of either; the first is taken. */
	private static String image(JsonNode node, int depth) {
		if (node == null || node.isNull() || depth > 3) {
			return null;
		}
		if (node.isString()) {
			return node.asString().isBlank() ? null : node.asString();
		}
		if (node.isArray()) {
			for (JsonNode child : node) {
				String found = image(child, depth + 1);
				if (found != null) {
					return found;
				}
			}
			return null;
		}
		if (node.isObject()) {
			String found = image(node.get("url"), depth + 1);
			return found != null ? found : image(node.get("contentUrl"), depth + 1);
		}
		return null;
	}

	private static void instructions(JsonNode node, List<String> steps, int depth) {
		if (node == null || depth > 6) {
			return;
		}
		if (node.isString()) {
			steps.addAll(blocks(node.asString()));
		}
		else if (node.isArray()) {
			node.forEach(child -> instructions(child, steps, depth + 1));
		}
		else if (node.isObject()) {
			if (node.has("itemListElement")) {
				instructions(node.get("itemListElement"), steps, depth + 1); // a section or list of steps
			}
			else if (node.has("text")) {
				steps.addAll(blocks(node.get("text").asString("")));
			}
			else if (node.has("name")) {
				steps.addAll(blocks(node.get("name").asString("")));
			}
		}
	}

	private static Integer yieldOf(JsonNode node) {
		for (String value : strings(node)) {
			Integer servings = servings(value);
			if (servings != null) {
				return servings;
			}
		}
		return null;
	}

	private static List<String> strings(JsonNode node) {
		List<String> values = new ArrayList<>();
		if (node == null || node.isNull()) {
			return values;
		}
		if (node.isArray()) {
			node.forEach(child -> values.addAll(strings(child)));
		}
		else if (node.isValueNode()) {
			values.add(node.asString(""));
		}
		return values;
	}

	private static String string(JsonNode node) {
		List<String> values = strings(node);
		return values.isEmpty() ? null : values.getFirst();
	}

	// Microdata

	private Optional<ExtractedRecipe> fromMicrodata(Document page) {
		for (Element scope : page.select("[itemscope][itemtype]")) {
			boolean recipe = false;
			for (String type : scope.attr("itemtype").split("\\s+")) {
				recipe |= isRecipeTypeName(type);
			}
			if (!recipe) {
				continue;
			}
			ExtractedRecipe found = fromScope(scope);
			if (found.hasContent()) {
				return Optional.of(found);
			}
		}
		return Optional.empty();
	}

	private ExtractedRecipe fromScope(Element scope) {
		List<String> lines = new ArrayList<>();
		for (Element e : properties(scope, "recipeIngredient", "ingredients")) {
			addIfText(lines, clean(e.text()));
		}
		List<String> steps = new ArrayList<>();
		for (Element e : properties(scope, "recipeInstructions")) {
			microdataSteps(e, steps);
		}
		Integer prep = minutes(value(first(properties(scope, "prepTime"))));
		Integer cook = minutes(value(first(properties(scope, "cookTime"))));
		if (prep == null && cook == null) {
			cook = minutes(value(first(properties(scope, "totalTime"))));
		}
		Integer servings = null;
		for (Element e : properties(scope, "recipeYield")) {
			servings = servings != null ? servings : servings(value(e));
		}
		Element image = first(properties(scope, "image"));
		String imageUrl = image == null ? null
				: image.hasAttr("src") ? image.attr("src")
				: image.hasAttr("href") ? image.attr("href")
				: image.hasAttr("content") ? image.attr("content") : null;
		return new ExtractedRecipe(clean(value(first(properties(scope, "name")))),
				clean(value(first(properties(scope, "description")))), servings, prep, cook, lines, steps, imageUrl);
	}

	private static void microdataSteps(Element element, List<String> steps) {
		List<Element> items = properties(element, "itemListElement");
		if (!items.isEmpty()) {
			for (Element item : items) {
				List<Element> text = properties(item, "text");
				addIfText(steps, clean(text.isEmpty() ? item.text() : text.getFirst().text()));
			}
			return;
		}
		Elements listItems = element.select("li");
		if (!listItems.isEmpty()) {
			listItems.forEach(li -> addIfText(steps, clean(li.text())));
			return;
		}
		steps.addAll(blocks(element.html()));
	}

	/** The elements carrying these properties for this item, not for items nested inside it. */
	private static List<Element> properties(Element scope, String... names) {
		List<Element> found = new ArrayList<>();
		for (Element e : scope.select("[itemprop]")) {
			if (e == scope || owner(e) != scope) {
				continue;
			}
			for (String prop : e.attr("itemprop").split("\\s+")) {
				for (String name : names) {
					if (prop.equals(name)) {
						found.add(e);
					}
				}
			}
		}
		return found;
	}

	private static Element owner(Element property) {
		for (Element parent = property.parent(); parent != null; parent = parent.parent()) {
			if (parent.hasAttr("itemscope")) {
				return parent;
			}
		}
		return null;
	}

	private static Element first(List<Element> elements) {
		return elements.isEmpty() ? null : elements.getFirst();
	}

	private static String value(Element e) {
		if (e == null) {
			return null;
		}
		if (e.hasAttr("content")) {
			return e.attr("content");
		}
		return switch (e.tagName()) {
			case "time" -> e.hasAttr("datetime") ? e.attr("datetime") : e.text();
			case "data", "meter" -> e.attr("value");
			default -> e.text();
		};
	}

	// Text

	/** HTML or text with line breaks, split into paragraphs or list items, as plain text. */
	static List<String> blocks(String text) {
		List<String> blocks = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return blocks;
		}
		Document fragment = Jsoup.parseBodyFragment(text);
		Elements items = fragment.select("li, p");
		if (!items.isEmpty()) {
			items.forEach(item -> addIfText(blocks, clean(item.text())));
			return blocks;
		}
		fragment.select("br").forEach(br -> br.replaceWith(new TextNode("\n")));
		for (String line : fragment.body().wholeText().split("\\R")) {
			addIfText(blocks, clean(line));
		}
		return blocks;
	}

	/** Strips tags and decodes entities: "Salt &amp; pepper" becomes "Salt & pepper". */
	static String plain(String text) {
		return text == null ? null : clean(Jsoup.parseBodyFragment(text).text());
	}

	private static String clean(String text) {
		if (text == null) {
			return null;
		}
		String tidy = text.replace('\u00a0', ' ').replaceAll("\\s+", " ").strip();
		return tidy.isEmpty() ? null : tidy;
	}

	private static void addIfText(List<String> list, String text) {
		if (text != null && !text.isBlank()) {
			list.add(text);
		}
	}

	/** Minutes from an ISO 8601 duration such as PT1H20M, or text such as "1 hr 15 mins". Null if none. */
	static Integer minutes(String text) {
		if (text == null || text.isBlank()) {
			return null;
		}
		String s = text.strip().toUpperCase(Locale.ROOT);
		if (s.startsWith("P")) {
			try {
				long seconds = Duration.parse(s).toSeconds();
				return seconds <= 0 || seconds > 7 * 24 * 3600 ? null : (int) Math.ceil(seconds / 60.0);
			}
			catch (DateTimeParseException e) {
				return null;
			}
		}
		Matcher h = HOURS.matcher(text);
		Matcher m = MINS.matcher(text);
		int total = (h.find() ? Integer.parseInt(h.group(1)) * 60 : 0) + (m.find() ? Integer.parseInt(m.group(1)) : 0);
		return total > 0 && total <= 2880 ? total : null;
	}

	/** The first number in a yield such as "Serves 4-6", if it's a sensible number of portions. */
	static Integer servings(String text) {
		if (text == null) {
			return null;
		}
		Matcher m = NUMBER.matcher(text);
		if (!m.find() || m.group().length() > 3) {
			return null;
		}
		int n = Integer.parseInt(m.group());
		return n >= 1 && n <= 100 ? n : null;
	}
}
