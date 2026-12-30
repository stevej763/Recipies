package uk.recipes.shopping;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import uk.recipes.shopping.ShoppingApi.AddItemRequest;
import uk.recipes.shopping.ShoppingApi.ChangesResult;
import uk.recipes.shopping.ShoppingApi.Finished;
import uk.recipes.shopping.ShoppingApi.ItemShop;
import uk.recipes.shopping.ShoppingApi.ItemUpdate;
import uk.recipes.shopping.ShoppingApi.ListChange;
import uk.recipes.web.ProblemException;

/**
 * Applies changes made on a phone with poor signal. Each change has its own id and applies once, however often
 * it is sent. Changes carry no version: they apply in the order they arrive, so the last to reach the server
 * wins. A change that can't apply, such as one to an item that has been deleted, is skipped and counted as
 * done, so the phone stops sending it.
 */
@Service
class ListChanges {

	private static final Logger log = LoggerFactory.getLogger(ListChanges.class);

	private final JdbcClient jdbc;
	private final ShoppingListService list;
	private final TransactionTemplate transaction;
	private final Clock clock;

	ListChanges(JdbcClient jdbc, ShoppingListService list, PlatformTransactionManager transactions, Clock clock) {
		this.jdbc = jdbc;
		this.list = list;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/** Where an item the phone knows by its own id is now, and for one added there, the amount it added. */
	private record Target(UUID itemId, UUID amountId) {
	}

	ChangesResult apply(UUID householdId, List<ListChange> changes) {
		List<Finished> finished = new ArrayList<>();
		for (ListChange change : changes) {
			try {
				// Each change on its own, so one that fails leaves the others applied.
				transaction.executeWithoutResult(status -> applyOnce(householdId, change).ifPresent(finished::add));
			}
			catch (ProblemException e) {
				log.debug("Skipped list change {} ({}): {}", change.changeId(), change.type(), e.getMessage());
				transaction.executeWithoutResult(status -> record(householdId, change.changeId()));
			}
		}
		return new ChangesResult(list.view(householdId), finished);
	}

	private Optional<Finished> applyOnce(UUID householdId, ListChange change) {
		if (!record(householdId, change.changeId())) {
			return Optional.empty(); // applied before
		}
		Instant now = clock.instant();
		Instant at = change.at() == null || change.at().isAfter(now) ? now : change.at();
		switch (change.type()) {
			case "tick" -> list.changeItem(householdId, target(householdId, change.itemId()).itemId(),
					new ItemUpdate(null, required(change.checked(), "checked"), null,
							Boolean.TRUE.equals(change.checked()) ? change.boughtAt() : null, null), at);
			case "move" -> list.changeItem(householdId, target(householdId, change.itemId()).itemId(),
					new ItemUpdate(null, null, required(change.shopId(), "shopId"), null, null), at);
			case "keeps" -> list.changeItem(householdId, target(householdId, change.itemId()).itemId(),
					new ItemUpdate(null, null, null, null, required(change.keeps(), "keeps")), at);
			case "add" -> add(householdId, change);
			case "remove" -> {
				Target target = target(householdId, change.itemId());
				if (target.amountId() != null) {
					list.removeAmount(householdId, target.itemId(), target.amountId());
				}
				else {
					list.removeRow(householdId, target.itemId());
				}
			}
			case "finish" -> {
				return Optional.of(finish(householdId, change));
			}
			default -> throw ProblemException.field("type", "Say what changed.");
		}
		return Optional.empty();
	}

	private void add(UUID householdId, ListChange change) {
		ShoppingListService.AddedRow row = list.addRow(householdId, new AddItemRequest(change.text(), null), change.itemId());
		if (change.itemId() != null) {
			boolean joined = !row.itemId().equals(change.itemId());
			jdbc.sql("""
					update list_change set client_item_id = :client, item_id = :item, amount_id = :amount
					where household_id = :household and change_id = :change
					""").param("client", change.itemId()).param("item", row.itemId())
				.param("amount", joined ? row.amountId() : null)
				.param("household", householdId).param("change", change.changeId()).update();
		}
	}

	private Finished finish(UUID householdId, ListChange change) {
		Set<UUID> only = new LinkedHashSet<>();
		for (UUID id : change.itemIds() == null ? List.<UUID>of() : change.itemIds()) {
			find(householdId, id).ifPresent(t -> only.add(t.itemId()));
		}
		Map<UUID, UUID> shops = new LinkedHashMap<>();
		for (ItemShop given : change.shops() == null ? List.<ItemShop>of() : change.shops()) {
			find(householdId, given.itemId()).ifPresent(t -> shops.put(t.itemId(), given.shopId()));
		}
		ShoppingApi.FinishResult result = list.finish(householdId, shops, only);
		return new Finished(change.changeId(), result.cleared(), result.toCupboard());
	}

	/** True the first time this household sends the change. */
	private boolean record(UUID householdId, UUID changeId) {
		return jdbc.sql("""
				insert into list_change (household_id, change_id, applied_at) values (:household, :change, :now)
				on conflict do nothing
				""").param("household", householdId).param("change", changeId)
			.param("now", java.sql.Timestamp.from(clock.instant())).update() == 1;
	}

	private Target target(UUID householdId, UUID itemId) {
		return find(householdId, itemId).orElseThrow(ProblemException::notFound);
	}

	/**
	 * The item by its own id, or an item the phone added with no signal by the phone's id. Only items on this
	 * household's active list are found.
	 */
	private Optional<Target> find(UUID householdId, UUID itemId) {
		if (itemId == null) {
			throw ProblemException.field("itemId", "Say which item.");
		}
		Optional<Target> own = jdbc.sql("""
				select i.id from shopping_item i join shopping_list l on l.id = i.list_id
				where i.id = :id and l.household_id = :household and l.status = 'active'
				""").param("id", itemId).param("household", householdId)
			.query((rs, n) -> new Target(rs.getObject(1, UUID.class), null)).optional();
		if (own.isPresent()) {
			return own;
		}
		return jdbc.sql("""
				select c.item_id, c.amount_id from list_change c
				join shopping_item i on i.id = c.item_id join shopping_list l on l.id = i.list_id
				where c.household_id = :household and c.client_item_id = :id and l.household_id = :household
				  and l.status = 'active'
				order by c.applied_at desc limit 1
				""").param("household", householdId).param("id", itemId)
			.query((rs, n) -> new Target(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class))).optional();
	}

	private static <T> T required(T value, String field) {
		if (value == null) {
			throw ProblemException.field(field, "Say what changed.");
		}
		return value;
	}
}
