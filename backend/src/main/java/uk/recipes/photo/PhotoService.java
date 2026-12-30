package uk.recipes.photo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import uk.recipes.web.ProblemException;

/**
 * Dish photos. Files go to the {@link PhotoStore}; the photo table says whose they are. Every lookup is
 * by the session's household, so another household's photo is not found.
 */
@Service
public class PhotoService {

	private static final Logger log = LoggerFactory.getLogger(PhotoService.class);

	static final int MAX_PER_COOK = 20;
	static final String CONTENT_TYPE = "image/jpeg";

	public enum Size {
		LARGE("-large.jpg"), SMALL("-small.jpg");

		private final String suffix;

		Size(String suffix) {
			this.suffix = suffix;
		}
	}

	private final JdbcClient jdbc;
	private final PhotoStore store;
	private final PhotoProcessor processor;

	PhotoService(JdbcClient jdbc, PhotoStore store, PhotoProcessor processor) {
		this.jdbc = jdbc;
		this.store = store;
		this.processor = processor;
	}

	/**
	 * Adds a photo to a cook. Not one transaction: the image is processed and stored first, then the row
	 * is added only if the cook still exists. If that fails the files are removed again.
	 */
	public PhotoView addDishPhoto(UUID householdId, UUID cookId, byte[] upload) {
		int existing = jdbc.sql("""
				select count(p.id) from cook_event c
				join recipe r on r.id = c.recipe_id and r.archived_at is null
				left join photo p on p.cook_event_id = c.id
				where c.id = :cook and c.household_id = :household
				group by c.id
				""").param("cook", cookId).param("household", householdId)
			.query(Integer.class).optional().orElseThrow(ProblemException::notFound);
		if (existing >= MAX_PER_COOK) {
			throw new ProblemException(HttpStatus.CONFLICT, "You can add up to " + MAX_PER_COOK + " photos each time.");
		}

		PhotoProcessor.Processed processed = processor.process(upload);
		UUID id = UUID.randomUUID();
		String key = "households/" + householdId + "/photos/" + id;
		store.put(key + Size.LARGE.suffix, processed.large().bytes(), CONTENT_TYPE);
		try {
			store.put(key + Size.SMALL.suffix, processed.small().bytes(), CONTENT_TYPE);
			int added = jdbc.sql("""
					insert into photo (id, household_id, recipe_id, cook_event_id, kind, storage_key, width, height)
					select :id, c.household_id, c.recipe_id, c.id, 'dish', :key, :width, :height
					from cook_event c where c.id = :cook and c.household_id = :household
					""").param("id", id).param("key", key).param("width", processed.large().width())
				.param("height", processed.large().height()).param("cook", cookId).param("household", householdId)
				.update();
			if (added == 0) {
				throw ProblemException.notFound(); // the cook was deleted meanwhile
			}
		}
		catch (RuntimeException e) {
			removeFiles(List.of(key));
			throw e;
		}
		return new PhotoView(id, processed.large().width(), processed.large().height());
	}

	/** A photo kept in the store before it belongs to a recipe: a photo of a recipe page, in a draft. */
	public record Unattached(UUID id, String key, int width, int height) {
	}

	/**
	 * Processes and stores a photo of a recipe page with no row yet, so nothing shows it until a draft
	 * is saved with {@link #attachImported}. The caller keeps the key and must remove the files if it isn't.
	 */
	public Unattached storeUnattached(UUID householdId, byte[] upload) {
		PhotoProcessor.Processed processed = processor.process(upload);
		UUID id = UUID.randomUUID();
		String key = "households/" + householdId + "/photos/" + id;
		store.put(key + Size.LARGE.suffix, processed.large().bytes(), CONTENT_TYPE);
		try {
			store.put(key + Size.SMALL.suffix, processed.small().bytes(), CONTENT_TYPE);
		}
		catch (RuntimeException e) {
			removeFiles(List.of(key));
			throw e;
		}
		return new Unattached(id, key, processed.large().width(), processed.large().height());
	}

	public Optional<byte[]> readUnattached(String key, Size size) {
		return store.get(key + size.suffix);
	}

	/** Removes an unattached photo's files, once the current transaction commits. */
	public void removeUnattached(List<String> keys) {
		removeFilesAfterCommit(keys);
	}

	/** Where an imported photo came from: a photo of the page, or the picture on a recipe's web page. */
	public enum Imported {
		SOURCE("source"), WEB("web");

		private final String kind;

		Imported(String kind) {
			this.kind = kind;
		}
	}

	/** Gives a recipe a stored photo from its import: never a dish photo, but the cover until there is one. */
	@Transactional
	public void attachImported(UUID householdId, UUID recipeId, Unattached photo, Imported from) {
		jdbc.sql("""
				insert into photo (id, household_id, recipe_id, cook_event_id, kind, storage_key, width, height)
				select :id, r.household_id, r.id, null, :kind, :key, :width, :height
				from recipe r where r.id = :recipe and r.household_id = :household
				""").param("id", photo.id()).param("kind", from.kind).param("key", photo.key()).param("width", photo.width())
			.param("height", photo.height()).param("recipe", recipeId).param("household", householdId)
			.update();
	}

	@Transactional(readOnly = true)
	public boolean exists(UUID householdId, UUID photoId) {
		return jdbc.sql("select exists (select 1 from photo where id = :id and household_id = :household)")
			.param("id", photoId).param("household", householdId).query(Boolean.class).single();
	}

	@Transactional(readOnly = true)
	public Optional<byte[]> read(UUID householdId, UUID photoId, Size size) {
		return jdbc.sql("select storage_key from photo where id = :id and household_id = :household")
			.param("id", photoId).param("household", householdId)
			.query(String.class).optional()
			.flatMap(key -> store.get(key + size.suffix));
	}

	@Transactional
	public void delete(UUID householdId, UUID photoId) {
		String key = jdbc.sql("delete from photo where id = :id and household_id = :household returning storage_key")
			.param("id", photoId).param("household", householdId)
			.query(String.class).optional().orElseThrow(ProblemException::notFound);
		removeFilesAfterCommit(List.of(key));
	}

	/** Call before deleting a cook: its rows go with it, and its files go once that commits. */
	@Transactional
	public void forgetPhotosOfCook(UUID householdId, UUID cookId) {
		List<String> keys = jdbc.sql("select storage_key from photo where cook_event_id = :cook and household_id = :household")
			.param("cook", cookId).param("household", householdId)
			.query(String.class).list();
		removeFilesAfterCommit(keys);
	}

	private void removeFilesAfterCommit(List<String> keys) {
		if (keys.isEmpty()) {
			return;
		}
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			removeFiles(keys);
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				removeFiles(keys);
			}
		});
	}

	/** A file left behind costs only space, so a failure here is logged rather than shown. */
	private void removeFiles(List<String> keys) {
		for (String key : keys) {
			for (Size size : Size.values()) {
				try {
					store.delete(key + size.suffix);
				}
				catch (RuntimeException e) {
					log.warn("Couldn't delete photo file {}{}", key, size.suffix, e);
				}
			}
		}
	}
}
