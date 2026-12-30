package uk.recipes.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ai.IdeasService.Answer;
import uk.recipes.ai.IdeasService.Outcome;
import uk.recipes.ai.IdeasService.PhotoQuestion;
import uk.recipes.ai.IdeasService.PhotoReading;
import uk.recipes.ai.IdeasService.Places;
import uk.recipes.ai.IdeasService.SwapIdea;
import uk.recipes.ai.IdeasService.SwapQuestion;

/** The requests sent to Claude, and how its answers are read, against a stand-in for the API on this machine. */
class ClaudeIdeasServiceTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private HttpServer server;
	private final Deque<String> replies = new ArrayDeque<>();
	private final List<JsonNode> sent = new CopyOnWriteArrayList<>();
	private ClaudeIdeasService claude;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/v1/messages", exchange -> {
			sent.add(JSON.readTree(exchange.getRequestBody().readAllBytes()));
			byte[] body = replies.removeFirst().getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, body.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
		});
		server.start();
		claude = new ClaudeIdeasService(AnthropicOkHttpClient.builder()
			.baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
			.apiKey("test-key")
			.maxRetries(0)
			.build(), "claude-opus-5-6", "claude-sonnet-5-6");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private static String reply(String model, String stopReason, List<Map<String, Object>> content, long searches) {
		return JSON.writeValueAsString(Map.of("id", "msg_test", "type", "message", "role", "assistant", "model", model,
				"stop_reason", stopReason, "content", content, "usage", Map.of("input_tokens", 1200, "output_tokens", 300,
						"server_tool_use", Map.of("web_search_requests", searches))));
	}

	private static Map<String, Object> text(Object json) {
		return Map.of("type", "text", "text", json instanceof String s ? s : JSON.writeValueAsString(json));
	}

	private static final SwapQuestion SUMAC = new SwapQuestion("sumac", "1 tbsp sumac", "Fattoush",
			List.of("lemons", "salt"));

	@Test
	void asksForSwapsWithOnlyTheIngredientItsRecipeAndTheCupboard() {
		replies.add(reply("claude-opus-5-6", "end_turn", List.of(text(Map.of("swaps", List.of(
				Map.of("name", "Lemon zest and salt", "how", "Use half as much", "effect", "sharper", "allergens",
						List.of("Sulphites", "made up"), "parts", List.of(Map.of("name", "lemons", "factor", 0.5),
								Map.of("name", "salt", "factor", "a pinch"))),
				Map.of("name", "", "how", "No name", "effect", "", "allergens", List.of(), "parts",
						List.of(Map.of("name", "x"))))))),
				0));
		Answer<List<SwapIdea>> answer = claude.swaps(SUMAC);

		assertThat(answer.outcome()).isEqualTo(Outcome.OK);
		assertThat(answer.value()).hasSize(1);
		SwapIdea swap = answer.value().getFirst();
		assertThat(swap.name()).isEqualTo("Lemon zest and salt");
		// Only known allergens, whatever their case; factors only when they are numbers.
		assertThat(swap.allergens()).containsExactly("sulphites");
		assertThat(swap.parts()).extracting(IdeasService.Part::factor).containsExactly(0.5, null);
		assertThat(answer.usage().model()).isEqualTo("claude-opus-5-6");
		assertThat(answer.usage().inputTokens()).isEqualTo(1200);

		JsonNode request = sent.getFirst();
		assertThat(request.get("model").asString()).isEqualTo("claude-opus-5-6");
		assertThat(request.get("output_config").get("format").get("type").asString()).isEqualTo("json_schema");
		assertThat(request.get("output_config").get("format").get("schema").get("additionalProperties").asBoolean())
			.isFalse();
		// No sampling settings, which these models refuse, and no tools.
		assertThat(request.has("temperature")).isFalse();
		assertThat(request.has("tools")).isFalse();
		String asked = request.get("messages").toString();
		assertThat(asked).contains("sumac", "Fattoush", "1 tbsp sumac", "lemons, salt");
	}

	@Test
	void aRefusalOrACutOffAnswerIsNoAnswerButStillCosts() {
		replies.add(reply("claude-opus-5-6", "refusal", List.of(), 0));
		Answer<List<SwapIdea>> refused = claude.swaps(SUMAC);
		assertThat(refused.outcome()).isEqualTo(Outcome.REFUSED);
		assertThat(refused.value()).isNull();
		assertThat(refused.usage().outputTokens()).isEqualTo(300);

		replies.add(reply("claude-opus-5-6", "max_tokens", List.of(text("{\"swaps\": [")), 0));
		assertThat(claude.swaps(SUMAC).outcome()).isEqualTo(Outcome.BAD_OUTPUT);

		replies.add(reply("claude-opus-5-6", "end_turn", List.of(text("not json")), 0));
		assertThat(claude.swaps(SUMAC).outcome()).isEqualTo(Outcome.BAD_OUTPUT);
	}

	@Test
	void anErrorFromTheServiceIsFailed() {
		server.removeContext("/v1/messages");
		server.createContext("/v1/messages", exchange -> {
			exchange.sendResponseHeaders(500, -1);
			exchange.close();
		});
		assertThat(claude.swaps(SUMAC).outcome()).isEqualTo(Outcome.FAILED);
	}

	@Test
	void placesComeFromTheWebSearchOnlyAndKeepTheirSources() {
		Map<String, Object> search = Map.of("type", "server_tool_use", "id", "srvtoolu_1", "name", "web_search", "input",
				Map.of("query", "buy sumac UK"));
		Map<String, Object> results = Map.of("type", "web_search_tool_result", "tool_use_id", "srvtoolu_1", "content",
				List.of(Map.of("type", "web_search_result", "url", "https://spices.example/sumac", "title", "Sumac – Spice Shop",
						"encrypted_content", "abc", "page_age", "1 December 2026")));
		// The search pauses once, and is picked up again.
		replies.add(reply("claude-opus-5-6", "pause_turn", List.of(search, results), 1));
		replies.add(reply("claude-opus-5-6", "end_turn", List.of(text(Map.of("places", List.of(
				Map.of("name", "Spice Shop", "where", "Online, delivers across the UK", "url", "https://spices.example/sumac"),
				Map.of("name", "Made-up Market", "where", "Somewhere", "url", "https://made-up.example/"))))),
				1));

		Answer<Places> answer = claude.places("sumac");

		assertThat(answer.outcome()).isEqualTo(Outcome.OK);
		// A place whose page wasn't in the search results is dropped.
		assertThat(answer.value().places()).extracting(IdeasService.Place::name).containsExactly("Spice Shop");
		assertThat(answer.value().sources()).extracting(IdeasService.Source::url)
			.containsExactly("https://spices.example/sumac");
		assertThat(answer.usage().searches()).isEqualTo(2);
		assertThat(answer.usage().inputTokens()).isEqualTo(2400);

		JsonNode tool = sent.getFirst().get("tools").get(0);
		assertThat(tool.get("type").asString()).isEqualTo("web_search_20260318");
		assertThat(tool.get("max_uses").asInt()).isEqualTo(2);
		assertThat(tool.get("user_location").get("country").asString()).isEqualTo("GB");
		assertThat(tool.get("blocked_domains").toString()).contains("tesco.com", "sainsburys.co.uk", "ocado.com");
		assertThat(tool.get("allowed_callers").toString()).contains("direct");
		// The paused turn is sent back as it came.
		JsonNode second = sent.get(1).get("messages");
		assertThat(second).hasSize(2);
		assertThat(second.get(1).get("role").asString()).isEqualTo("assistant");
	}

	@Test
	void readsAPhotoAndSendsTheBoxesAsTheirOwnPictures() {
		replies.add(reply("claude-sonnet-5-6", "end_turn", List.of(text(Map.of("is_recipe", true, "title", "Fattoush",
				"servings", 4, "prep_minutes", 15, "cook_minutes", (Object) "soon", "ingredients",
				List.of(Map.of("text", "1 tbsp sumac", "unsure", false), Map.of("text", "½ cucumber", "unsure", true)),
				"steps", List.of("Toast the bread.", "  ", "Toss everything together.")))), 0));
		byte[] jpeg = { (byte) 0xFF, (byte) 0xD8, 1, 2, 3 };
		Answer<PhotoReading> answer = claude.readPhoto(new PhotoQuestion(jpeg, jpeg, jpeg));

		assertThat(answer.outcome()).isEqualTo(Outcome.OK);
		PhotoReading page = answer.value();
		assertThat(page.title()).isEqualTo("Fattoush");
		assertThat(page.servings()).isEqualTo(4);
		assertThat(page.cookMinutes()).isNull();
		assertThat(page.ingredients()).extracting(IdeasService.ReadLine::unsure).containsExactly(false, true);
		assertThat(page.steps()).containsExactly("Toast the bread.", "Toss everything together.");

		JsonNode request = sent.getFirst();
		assertThat(request.get("model").asString()).isEqualTo("claude-sonnet-5-6");
		JsonNode content = request.get("messages").get(0).get("content");
		assertThat(content).hasSize(4);
		assertThat(content.get(0).get("type").asString()).isEqualTo("image");
		assertThat(content.get(0).get("source").get("media_type").asString()).isEqualTo("image/jpeg");
		assertThat(content.get(3).get("text").asString()).contains("third is the part marked as the method");
	}
}
