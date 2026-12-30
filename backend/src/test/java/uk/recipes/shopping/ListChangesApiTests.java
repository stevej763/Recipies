package uk.recipes.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ApiClient;
import uk.recipes.TestcontainersConfiguration;

/**
 * Milestone 8: changes made on a phone with no signal, sent later. Each applies once, even if sent twice, and a
 * tick's purchase has the time of the tick.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ListChangesApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort
	int port;

	@Autowired
	JdbcClient jdbc;

	ApiClient cook;
	Map<String, String> shops = new LinkedHashMap<>();

	@BeforeEach
	void signUp() {
		cook = ApiClient.newAccount(port);
		for (JsonNode shop : ok(cook.get("/api/shops"))) {
			shops.put(shop.get("name").asString(), shop.get("id").asString());
		}
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private static JsonNode ok(ApiClient.Response response) {
		assertThat(response.status()).as(response.body()).isBetween(200, 299);
		return response.body().isEmpty() ? null : response.json();
	}

	private JsonNode list() {
		return ok(cook.get("/api/list"));
	}

	private static JsonNode item(JsonNode list, String name) {
		for (JsonNode item : list.get("items")) {
			if (item.get("name").asString().equalsIgnoreCase(name)) {
				return item;
			}
		}
		throw new AssertionError("No " + name + " on " + list);
	}

	private static boolean has(JsonNode list, String name) {
		for (JsonNode item : list.get("items")) {
			if (item.get("name").asString().equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	private JsonNode addByHand(String text) {
		return item(ok(cook.post("/api/list/items", json(Map.of("text", text)))), text.replaceFirst("^\\d+ ", ""));
	}

	/** One change, as the phone makes it: its own id, and the time it was made. */
	private static Map<String, Object> change(String type, Instant at, Object... fields) {
		Map<String, Object> change = new LinkedHashMap<>();
		change.put("changeId", UUID.randomUUID().toString());
		change.put("type", type);
		change.put("at", at.toString());
		for (int i = 0; i < fields.length; i += 2) {
			change.put((String) fields[i], fields[i + 1]);
		}
		return change;
	}

	@SafeVarargs
	private JsonNode send(ApiClient client, Map<String, Object>... changes) {
		return ok(client.post("/api/list/changes", json(Map.of("changes", List.of(changes)))));
	}

	@SafeVarargs
	private JsonNode send(Map<String, Object>... changes) {
		return send(cook, changes);
	}

	private List<Instant> purchaseTimes(String ingredientId) {
		return jdbc.sql("select purchased_at from purchase where ingredient_id = :id order by purchased_at")
			.param("id", UUID.fromString(ingredientId))
			.query((rs, n) -> rs.getTimestamp(1).toInstant()).list();
	}

	@Test
	void aTickSentTwiceRecordsOnePurchaseAtTheTimeOfTheTick() {
		JsonNode roll = addByHand("kitchen roll");
		Instant tickedAt = Instant.now().minus(Duration.ofHours(3)).truncatedTo(ChronoUnit.MILLIS);
		Map<String, Object> tick = change("tick", tickedAt, "itemId", roll.get("id").asString(), "checked", true,
				"boughtAt", shops.get("Lidl"));

		JsonNode first = send(tick);
		JsonNode again = send(tick);

		assertThat(item(first.get("list"), "kitchen roll").get("checked").asBoolean()).isTrue();
		assertThat(item(again.get("list"), "kitchen roll").get("recorded").asBoolean()).isTrue();
		assertThat(purchaseTimes(roll.get("ingredientId").asString())).containsExactly(tickedAt);
		assertThat(jdbc.sql("select count(*) from list_change where change_id = :id")
			.param("id", UUID.fromString((String) tick.get("changeId"))).query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void aBatchSentAgainAfterItsAnswerWasLostChangesNothingMore() {
		JsonNode roll = addByHand("kitchen roll");
		Instant t = Instant.now().minus(Duration.ofMinutes(20));
		Map<String, Object> tick = change("tick", t, "itemId", roll.get("id").asString(), "checked", true, "boughtAt", shops.get("Tesco"));
		Map<String, Object> untick = change("tick", t.plusSeconds(5), "itemId", roll.get("id").asString(), "checked", false);
		Map<String, Object> retick = change("tick", t.plusSeconds(9), "itemId", roll.get("id").asString(), "checked", true,
				"boughtAt", shops.get("Aldi"));

		send(tick, untick, retick);
		send(tick, untick, retick);

		List<Instant> times = purchaseTimes(roll.get("ingredientId").asString());
		assertThat(times).containsExactly(t.plusSeconds(9).truncatedTo(ChronoUnit.MICROS));
		assertThat(jdbc.sql("select s.name from purchase p join shop s on s.id = p.shop_id where p.shopping_item_id = :item")
			.param("item", UUID.fromString(roll.get("id").asString())).query(String.class).single()).isEqualTo("Aldi");
	}

	@Test
	void aTickTimeAheadOfTheServerIsTakenAsNow() {
		JsonNode roll = addByHand("kitchen roll");
		Instant before = Instant.now();

		send(change("tick", Instant.now().plus(Duration.ofDays(2)), "itemId", roll.get("id").asString(), "checked", true,
				"boughtAt", shops.get("Tesco")));

		assertThat(purchaseTimes(roll.get("ingredientId").asString()).getFirst())
			.isBetween(before.minusSeconds(1), Instant.now().plusSeconds(1));
	}

	@Test
	void aChangeToAnItemThatHasBeenDeletedIsIgnored() {
		JsonNode roll = addByHand("kitchen roll");
		JsonNode soap = addByHand("washing up liquid");
		ok(cook.delete("/api/list/items/" + roll.get("id").asString()));

		JsonNode result = send(
				change("tick", Instant.now(), "itemId", roll.get("id").asString(), "checked", true, "boughtAt", shops.get("Tesco")),
				change("move", Instant.now(), "itemId", roll.get("id").asString(), "shopId", shops.get("Aldi")),
				change("remove", Instant.now(), "itemId", roll.get("id").asString()),
				change("tick", Instant.now(), "itemId", soap.get("id").asString(), "checked", true));

		assertThat(has(result.get("list"), "kitchen roll")).isFalse();
		assertThat(item(result.get("list"), "washing up liquid").get("checked").asBoolean()).isTrue();
		assertThat(purchaseTimes(roll.get("ingredientId").asString())).isEmpty();
	}

	@Test
	void whenTwoDevicesMoveTheSameItemTheLastChangeToArriveWins() {
		JsonNode roll = addByHand("kitchen roll");
		String id = roll.get("id").asString();
		// The phone moved it first but sent it last.
		Map<String, Object> phone = change("move", Instant.now().minusSeconds(60), "itemId", id, "shopId", shops.get("Lidl"));
		Map<String, Object> laptop = change("move", Instant.now().minusSeconds(10), "itemId", id, "shopId", shops.get("Aldi"));

		send(laptop);
		JsonNode result = send(phone);

		assertThat(item(result.get("list"), "kitchen roll").get("shopName").asString()).isEqualTo("Lidl");
	}

	@Test
	void anItemAddedOfflineKeepsThePhonesIdAndCanBeTickedByIt() {
		String phoneId = UUID.randomUUID().toString();

		JsonNode result = send(
				change("add", Instant.now(), "itemId", phoneId, "text", "2 kitchen roll"),
				change("tick", Instant.now(), "itemId", phoneId, "checked", true, "boughtAt", shops.get("Lidl")));

		JsonNode roll = item(result.get("list"), "kitchen roll");
		assertThat(roll.get("id").asString()).isEqualTo(phoneId);
		assertThat(roll.get("amounts").get(0).get("quantity").asDouble()).isEqualTo(2.0);
		assertThat(roll.get("checked").asBoolean()).isTrue();
		assertThat(purchaseTimes(roll.get("ingredientId").asString())).hasSize(1);
	}

	@Test
	void anItemAddedOfflineThatJoinsARowAlreadyThereIsTickedAndRemovedThroughThatRow() {
		JsonNode roll = addByHand("1 kitchen roll");
		String phoneId = UUID.randomUUID().toString();

		JsonNode added = send(change("add", Instant.now(), "itemId", phoneId, "text", "2 kitchen roll"));
		assertThat(added.get("list").get("items")).hasSize(1);
		assertThat(item(added.get("list"), "kitchen roll").get("amounts").get(0).get("quantity").asDouble()).isEqualTo(3.0);

		JsonNode ticked = send(change("tick", Instant.now(), "itemId", phoneId, "checked", true));
		assertThat(item(ticked.get("list"), "kitchen roll").get("checked").asBoolean()).isTrue();

		// Taking off what the phone added leaves what was there before.
		JsonNode removed = send(change("remove", Instant.now(), "itemId", phoneId));
		JsonNode left = item(removed.get("list"), "kitchen roll");
		assertThat(left.get("id").asString()).isEqualTo(roll.get("id").asString());
		assertThat(left.get("amounts").get(0).get("quantity").asDouble()).isEqualTo(1.0);
	}

	@Test
	void finishingOfflineClearsOnlyWhatWasTickedOnThePhone() {
		JsonNode roll = addByHand("kitchen roll");
		JsonNode soap = addByHand("washing up liquid");
		// Ticked on the phone with no signal...
		Map<String, Object> tick = change("tick", Instant.now().minusSeconds(120), "itemId", roll.get("id").asString(), "checked", true);
		// ...while the soap was ticked on another device, after the phone finished.
		ok(cook.patch("/api/list/items/" + soap.get("id").asString(),
				json(Map.of("version", soap.get("version").asLong(), "checked", true, "boughtAt", shops.get("Tesco")))));
		Map<String, Object> finish = change("finish", Instant.now().minusSeconds(60),
				"itemIds", List.of(roll.get("id").asString()),
				"shops", List.of(Map.of("itemId", roll.get("id").asString(), "shopId", shops.get("Waitrose"))));

		JsonNode result = send(tick, finish);

		assertThat(has(result.get("list"), "kitchen roll")).isFalse();
		assertThat(item(result.get("list"), "washing up liquid").get("checked").asBoolean()).isTrue();
		JsonNode finished = result.get("finished").get(0);
		assertThat(finished.get("changeId").asString()).isEqualTo(finish.get("changeId"));
		assertThat(finished.get("cleared").asInt()).isEqualTo(1);
		assertThat(jdbc.sql("select s.name from purchase p join shop s on s.id = p.shop_id where p.ingredient_id = :g")
			.param("g", UUID.fromString(roll.get("ingredientId").asString())).query(String.class).single()).isEqualTo("Waitrose");

		JsonNode again = send(tick, finish);
		assertThat(again.get("finished")).isEmpty();
		assertThat(item(again.get("list"), "washing up liquid").get("checked").asBoolean()).isTrue();
	}

	@Test
	void keepsAndRemoveWorkFromThePhoneToo() {
		JsonNode roll = addByHand("kitchen roll");
		JsonNode soap = addByHand("washing up liquid");

		JsonNode result = send(
				change("keeps", Instant.now(), "itemId", roll.get("id").asString(), "keeps", true),
				change("remove", Instant.now(), "itemId", soap.get("id").asString()));

		assertThat(item(result.get("list"), "kitchen roll").get("keeps").asBoolean()).isTrue();
		assertThat(has(result.get("list"), "washing up liquid")).isFalse();
	}

	@Test
	void aChangeThatCannotApplyIsSkippedAndTheRestStillApply() {
		JsonNode roll = addByHand("kitchen roll");
		JsonNode soap = addByHand("washing up liquid");
		// Another household's local shop isn't one of yours.
		ApiClient other = ApiClient.newAccount(port);
		String gone = null;
		for (JsonNode shop : ok(other.post("/api/shops", json(Map.of("name", "Corner shop"))))) {
			if (shop.get("name").asString().equals("Corner shop")) {
				gone = shop.get("id").asString();
			}
		}

		JsonNode result = send(
				change("move", Instant.now(), "itemId", roll.get("id").asString(), "shopId", gone),
				change("tick", Instant.now(), "itemId", soap.get("id").asString(), "checked", true));

		assertThat(item(result.get("list"), "kitchen roll").get("shopId").isNull()).isTrue();
		assertThat(item(result.get("list"), "washing up liquid").get("checked").asBoolean()).isTrue();
	}

	@Test
	void anotherHouseholdCannotChangeYourItems() {
		JsonNode roll = addByHand("kitchen roll");
		ApiClient other = ApiClient.newAccount(port);
		Map<String, Object> tick = change("tick", Instant.now(), "itemId", roll.get("id").asString(), "checked", true);

		send(other, tick, change("remove", Instant.now(), "itemId", roll.get("id").asString()));
		// The same change id from this household is still applied: ids are kept per household.
		send(tick);

		assertThat(item(list(), "kitchen roll").get("checked").asBoolean()).isTrue();
	}

	@Test
	void anAddUsingAnIdAlreadyTakenGetsANewRow() {
		JsonNode roll = addByHand("kitchen roll");
		ApiClient other = ApiClient.newAccount(port);

		JsonNode theirs = send(other, change("add", Instant.now(), "itemId", roll.get("id").asString(), "text", "bin bags"));

		JsonNode bags = item(theirs.get("list"), "bin bags");
		assertThat(bags.get("id").asString()).isNotEqualTo(roll.get("id").asString());
		assertThat(item(list(), "kitchen roll").get("id").asString()).isEqualTo(roll.get("id").asString());
	}

	@Test
	void badChangesAreRefusedWithFieldMessages() {
		List<Map<String, Object>> tooMany = new ArrayList<>();
		for (int i = 0; i < 501; i++) {
			tooMany.add(change("remove", Instant.now(), "itemId", UUID.randomUUID().toString()));
		}
		assertThat(cook.post("/api/list/changes", json(Map.of("changes", tooMany))).status()).isEqualTo(400);

		Map<String, Object> noId = change("remove", Instant.now(), "itemId", UUID.randomUUID().toString());
		noId.remove("changeId");
		ApiClient.Response response = cook.post("/api/list/changes", json(Map.of("changes", List.of(noId))));
		assertThat(response.status()).isEqualTo(400);
		assertThat(response.contentType()).startsWith("application/problem+json");
	}

	@Test
	void signedOutChangesAreRefused() {
		ApiClient stranger = new ApiClient(port);
		assertThat(stranger.post("/api/list/changes", json(Map.of("changes", List.of()))).status()).isEqualTo(401);
	}
}
