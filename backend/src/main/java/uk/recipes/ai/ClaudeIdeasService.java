package uk.recipes.ai;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Base64ImageSource;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.ImageBlockParam;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.UserLocation;
import com.anthropic.models.messages.WebSearchResultBlock;
import com.anthropic.models.messages.WebSearchTool20260318;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Claude, through the official Java SDK. Swaps and places use the ideas model, photos the photo model. Every
 * answer is structured JSON, accepted only when the turn ended normally; anything else is no answer.
 */
class ClaudeIdeasService implements IdeasService {

	private static final Logger log = LoggerFactory.getLogger(ClaudeIdeasService.class);
	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** The UK's 14 major food allergens, as the Food Standards Agency lists them. */
	static final List<String> ALLERGENS = List.of("celery", "cereals containing gluten", "crustaceans", "eggs", "fish",
			"lupin", "milk", "molluscs", "mustard", "tree nuts", "peanuts", "sesame", "soya", "sulphites");

	/** The big chains' own sites: the app never reads them, so the web search doesn't either. */
	static final List<String> SUPERMARKETS = List.of("tesco.com", "sainsburys.co.uk", "asda.com", "morrisons.com",
			"waitrose.com", "aldi.co.uk", "lidl.co.uk", "marksandspencer.com", "coop.co.uk", "iceland.co.uk",
			"ocado.com");

	private static final long MAX_TOKENS = 16_000;
	/** A search turn can pause; it is picked up again this many times at most. */
	private static final int MAX_CONTINUES = 2;

	private final AnthropicClient client;
	private final String ideasModel;
	private final String photoModel;

	ClaudeIdeasService(String apiKey, String ideasModel, String photoModel) {
		this(AnthropicOkHttpClient.builder().apiKey(apiKey).timeout(Duration.ofSeconds(120)).maxRetries(2).build(),
				ideasModel, photoModel);
	}

	ClaudeIdeasService(AnthropicClient client, String ideasModel, String photoModel) {
		this.client = client;
		this.ideasModel = ideasModel;
		this.photoModel = photoModel;
	}

	@Override
	public boolean isOn() {
		return true;
	}

	// --- Swaps -------------------------------------------------------------------------------------------------

	private static final String SWAPS_SYSTEM = """
			You suggest ingredient swaps for a home cook in the UK, in British English.
			Give up to three swaps for the ingredient asked about. Prefer things on the cook's cupboard list when they \
			would work well; otherwise use ingredients any big UK supermarket sells. Don't suggest the ingredient itself.
			For each swap:
			- name: what to use, as it would be written on a shopping list, such as "Smoked paprika and a pinch of sugar".
			- how: the ratio as a short instruction, such as "Use half as much" or "Use the same amount".
			- effect: how the dish changes, in a few lowercase words, such as "less smoky, a little sweeter". Empty if it barely changes.
			- allergens: only those of the UK's 14 major allergens that the swap may add and the original usually lacks.
			- parts: each thing to buy for the swap, by its everyday name, with factor: how much of it to use for one \
			unit of the original, in the original's unit (0.5 for half as much). Use null when the units differ or you aren't sure.
			Never say a swap is safe for people with allergies.""";

	@Override
	public Answer<List<SwapIdea>> swaps(SwapQuestion q) {
		StringBuilder ask = new StringBuilder("Ingredient: ").append(q.ingredient()).append('\n');
		if (q.recipeTitle() != null) {
			ask.append("Recipe: ").append(q.recipeTitle()).append('\n');
		}
		if (q.recipeLine() != null) {
			ask.append("As the recipe lists it: ").append(q.recipeLine()).append('\n');
		}
		ask.append("Cupboard: ").append(q.cupboard().isEmpty() ? "(empty)" : String.join(", ", q.cupboard()));

		Map<String, Object> part = object(props("name", STRING, "factor", nullable(NUMBER)));
		Map<String, Object> swap = object(props("name", STRING, "how", STRING, "effect", STRING, "allergens",
				array(Map.of("type", "string", "enum", ALLERGENS)), "parts", array(part)));
		Map<String, Object> schema = object(props("swaps", array(swap)));

		MessageCreateParams params = base(ideasModel, SWAPS_SYSTEM, schema).addUserMessage(ask.toString()).build();
		return ask(params, json -> {
			List<SwapIdea> out = new ArrayList<>();
			for (JsonNode s : json.path("swaps")) {
				List<Part> parts = new ArrayList<>();
				for (JsonNode p : s.path("parts")) {
					String name = text(p, "name", 80);
					if (name != null) {
						JsonNode f = p.path("factor");
						Double factor = f.isNumber() && f.asDouble() > 0 && f.asDouble() <= 100 ? f.asDouble() : null;
						parts.add(new Part(name, factor));
					}
				}
				Set<String> allergens = new LinkedHashSet<>();
				s.path("allergens").forEach(a -> {
					String known = a.asString("").toLowerCase(Locale.ROOT);
					if (ALLERGENS.contains(known)) {
						allergens.add(known);
					}
				});
				String name = text(s, "name", 120);
				String how = text(s, "how", 200);
				if (name != null && how != null && !parts.isEmpty()) {
					out.add(new SwapIdea(name, how, text(s, "effect", 200), List.copyOf(allergens), parts));
				}
			}
			return out.size() > 3 ? out.subList(0, 3) : out;
		});
	}

	// --- Places ------------------------------------------------------------------------------------------------

	private static final String PLACES_SYSTEM = """
			You help a home cook in the UK find where to buy an ingredient that is hard to find.
			Search the web, at most twice, for UK shops that sell it: specialist and world food shops, smaller chains, \
			and online shops that deliver in the UK. The big supermarkets' own websites are not searched.
			Return up to four places. Include a place only if your search results show it sells the ingredient, and give \
			the address of the page that shows it. Don't say it is in stock and don't give prices.
			For each place:
			- name: the shop's name.
			- where: a few words, such as "Online, delivers across the UK" or "Shops in London and Manchester".
			- url: the page in your search results that shows it.""";

	@Override
	public Answer<Places> places(String ingredient) {
		Map<String, Object> place = object(props("name", STRING, "where", STRING, "url", STRING));
		Map<String, Object> schema = object(props("places", array(place)));
		MessageCreateParams.Builder params = base(ideasModel, PLACES_SYSTEM, schema)
			.addTool(WebSearchTool20260318.builder()
				.maxUses(2L)
				.blockedDomains(SUPERMARKETS)
				.userLocation(UserLocation.builder().type(JsonValue.from("approximate")).country("GB")
					.timezone("Europe/London").build())
				// Results come straight back, rather than through code that filters them, so every page seen is listed.
				.addAllowedCaller(WebSearchTool20260318.AllowedCaller.DIRECT)
				.build());

		List<MessageParam> history = new ArrayList<>();
		history.add(MessageParam.ofUser("Where in the UK can I buy " + ingredient + "?"));
		Usage usage = Usage.NONE;
		Map<String, Source> sources = new LinkedHashMap<>();
		try {
			for (int turn = 0;; turn++) {
				Message m = client.messages().create(params.messages(history).build());
				usage = usage.plus(usage(m));
				for (ContentBlock block : m.content()) {
					block.webSearchToolResult().flatMap(r -> r.content().resultBlocks()).ifPresent(results -> {
						for (WebSearchResultBlock r : results) {
							sources.putIfAbsent(r.url(), new Source(r.title(), r.url()));
						}
					});
				}
				if (stop(m) == StopReason.PAUSE_TURN && turn < MAX_CONTINUES) {
					history.add(m.toParam());
					continue;
				}
				Usage used = usage;
				Answer<JsonNode> json = parsed(m, used);
				if (json.outcome() != Outcome.OK) {
					return Answer.not(json.outcome(), used);
				}
				List<Place> places = new ArrayList<>();
				for (JsonNode p : json.value().path("places")) {
					String name = text(p, "name", 120);
					String url = text(p, "url", 2000);
					// Only a page the search really returned: never an address the model made up.
					if (name != null && url != null && sources.containsKey(url) && url.matches("(?i)^https?://.+")) {
						places.add(new Place(name, text(p, "where", 200), url));
					}
				}
				return Answer.ok(new Places(places.size() > 4 ? places.subList(0, 4) : places, List.copyOf(sources.values())),
						used);
			}
		}
		catch (AnthropicException e) {
			log.warn("Places request failed: {}", e.toString());
			return Answer.not(Outcome.FAILED, usage);
		}
	}

	// --- Photos ------------------------------------------------------------------------------------------------

	private static final String PHOTO_SYSTEM = """
			You copy a recipe from a photo of a printed or handwritten page into text, word for word.
			- title: the recipe's name as printed, or null if there is none.
			- servings: the number in "Serves 4" or "Makes 12", or null.
			- prep_minutes and cook_minutes: only if the page gives them, in minutes; otherwise null.
			- ingredients: each ingredient line exactly as printed, in order, one item per line. Keep amounts, units, \
			fractions (as ½, ¼, ¾, ⅓ and so on) and both metric and imperial amounts as printed. Join a line that wraps \
			onto the next. Keep headings inside the list, such as "For the sauce", as lines of their own. Don't correct, \
			convert or add anything.
			- unsure: true for a line where you had to guess at any word or number, because it is blurred, curved, \
			cut off, covered or hard to read.
			- steps: the method, one item per numbered step or paragraph, as printed, with words split across lines joined up.
			- is_recipe: false if the photo shows no recipe, and then leave the lists empty.""";

	@Override
	public Answer<PhotoReading> readPhoto(PhotoQuestion q) {
		List<ContentBlockParam> content = new ArrayList<>();
		content.add(image(q.page()));
		String ask;
		if (q.ingredients() == null) {
			ask = "Copy the recipe in this photo.";
		}
		else {
			content.add(image(q.ingredients()));
			if (q.method() != null) {
				content.add(image(q.method()));
				ask = "The first image is the whole page; take the title, servings and times from it. The second is the "
						+ "part marked as the ingredients: take the ingredients only from it. The third is the part "
						+ "marked as the method: take the steps only from it.";
			}
			else {
				ask = "The first image is the whole page; take the title, servings and times from it. The second is the "
						+ "part marked as the ingredients: take the ingredients only from it. Leave the steps empty.";
			}
		}
		content.add(ContentBlockParam.ofText(TextBlockParam.builder().text(ask).build()));

		Map<String, Object> line = object(props("text", STRING, "unsure", BOOLEAN));
		Map<String, Object> schema = object(props("is_recipe", BOOLEAN, "title", nullable(STRING), "servings",
				nullable(INTEGER), "prep_minutes", nullable(INTEGER), "cook_minutes", nullable(INTEGER), "ingredients",
				array(line), "steps", array(STRING)));
		MessageCreateParams params = base(photoModel, PHOTO_SYSTEM, schema).addUserMessageOfContentBlockParams(content)
			.build();
		return ask(params, json -> {
			List<ReadLine> lines = new ArrayList<>();
			for (JsonNode l : json.path("ingredients")) {
				String text = text(l, "text", 500);
				if (text != null) {
					lines.add(new ReadLine(text, l.path("unsure").asBoolean(false)));
				}
			}
			List<String> steps = new ArrayList<>();
			for (JsonNode s : json.path("steps")) {
				String step = s.asString("").strip();
				if (!step.isEmpty()) {
					steps.add(step.length() > 5000 ? step.substring(0, 5000) : step);
				}
			}
			return new PhotoReading(json.path("is_recipe").asBoolean(true), text(json, "title", 200),
					count(json, "servings", 1000), count(json, "prep_minutes", 10_000), count(json, "cook_minutes", 10_000),
					lines, steps);
		});
	}

	private static ContentBlockParam image(byte[] jpeg) {
		return ContentBlockParam.ofImage(ImageBlockParam.builder()
			.source(Base64ImageSource.builder()
				.mediaType(Base64ImageSource.MediaType.IMAGE_JPEG)
				.data(Base64.getEncoder().encodeToString(jpeg))
				.build())
			.build());
	}

	// --- Shared ------------------------------------------------------------------------------------------------

	private interface Reader<T> {
		T read(JsonNode json);
	}

	private static MessageCreateParams.Builder base(String model, String system, Map<String, Object> schema) {
		JsonOutputFormat.Schema.Builder s = JsonOutputFormat.Schema.builder();
		schema.forEach((k, v) -> s.putAdditionalProperty(k, JsonValue.from(v)));
		return MessageCreateParams.builder()
			.model(model)
			.maxTokens(MAX_TOKENS)
			.system(system)
			.outputConfig(OutputConfig.builder()
				.effort(OutputConfig.Effort.MEDIUM)
				.format(JsonOutputFormat.builder().schema(s.build()).build())
				.build());
	}

	private <T> Answer<T> ask(MessageCreateParams params, Reader<T> reader) {
		Message m;
		try {
			m = client.messages().create(params);
		}
		catch (AnthropicException e) {
			log.warn("AI request failed: {}", e.toString());
			return Answer.not(Outcome.FAILED, Usage.NONE);
		}
		Usage used = usage(m);
		Answer<JsonNode> json = parsed(m, used);
		if (json.outcome() != Outcome.OK) {
			return Answer.not(json.outcome(), used);
		}
		try {
			return Answer.ok(reader.read(json.value()), used);
		}
		catch (RuntimeException e) {
			log.warn("AI answer in the wrong shape: {}", e.toString());
			return Answer.not(Outcome.BAD_OUTPUT, used);
		}
	}

	/** The JSON in the last text block, only when the turn ended normally. */
	private static Answer<JsonNode> parsed(Message m, Usage used) {
		StopReason stop = stop(m);
		if (stop == StopReason.REFUSAL) {
			m.stopDetails().ifPresent(d -> log.info("AI refused: {}", d));
			return Answer.not(Outcome.REFUSED, used);
		}
		if (stop != StopReason.END_TURN) {
			log.info("AI stopped early: {}", stop);
			return Answer.not(Outcome.BAD_OUTPUT, used);
		}
		Optional<String> text = m.content().stream().flatMap(b -> b.text().stream()).reduce((a, b) -> b)
			.map(t -> t.text());
		if (text.isEmpty()) {
			return Answer.not(Outcome.BAD_OUTPUT, used);
		}
		try {
			JsonNode json = JSON.readTree(text.get());
			return json.isObject() ? Answer.ok(json, used) : Answer.not(Outcome.BAD_OUTPUT, used);
		}
		catch (JacksonException e) {
			return Answer.not(Outcome.BAD_OUTPUT, used);
		}
	}

	private static StopReason stop(Message m) {
		return m.stopReason().orElse(null);
	}

	private static Usage usage(Message m) {
		var u = m.usage();
		return new Usage(m.model().asString(), u.inputTokens(), u.outputTokens(), u.cacheCreationInputTokens().orElse(0L),
				u.cacheReadInputTokens().orElse(0L), u.serverToolUse().map(s -> s.webSearchRequests()).orElse(0L));
	}

	/** A trimmed string no longer than max, or null when it is missing or blank. */
	private static String text(JsonNode node, String field, int max) {
		JsonNode v = node.path(field);
		if (!v.isString()) {
			return null;
		}
		String s = v.asString().strip();
		if (s.isEmpty()) {
			return null;
		}
		return s.length() > max ? s.substring(0, max) : s;
	}

	private static Integer count(JsonNode node, String field, int max) {
		JsonNode v = node.path(field);
		return v.isIntegralNumber() && v.asInt() > 0 && v.asInt() <= max ? v.asInt() : null;
	}

	// JSON schemas: every property required, with null allowed where a value may be missing.

	private static final Map<String, Object> STRING = Map.of("type", "string");
	private static final Map<String, Object> NUMBER = Map.of("type", "number");
	private static final Map<String, Object> INTEGER = Map.of("type", "integer");
	private static final Map<String, Object> BOOLEAN = Map.of("type", "boolean");

	private static Map<String, Object> props(Object... pairs) {
		Map<String, Object> out = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			out.put((String) pairs[i], pairs[i + 1]);
		}
		return out;
	}

	static Map<String, Object> object(Map<String, Object> properties) {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("type", "object");
		out.put("properties", properties);
		out.put("required", List.copyOf(properties.keySet()));
		out.put("additionalProperties", false);
		return out;
	}

	private static Map<String, Object> array(Map<String, Object> items) {
		return Map.of("type", "array", "items", items);
	}

	private static Map<String, Object> nullable(Map<String, Object> type) {
		return Map.of("anyOf", List.of(type, Map.of("type", "null")));
	}
}
