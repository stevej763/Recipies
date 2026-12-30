package uk.recipes.ai;

import java.util.List;

/**
 * Every call to the AI service goes through here: swap ideas, places to buy an ingredient, and reading a
 * photo of a recipe. Implementations hold no data; {@link AiCalls} checks the monthly limit and records
 * each call. {@link FakeIdeasService} stands in for tests.
 *
 * <p>Only what each question holds is sent: never the user's email address or name.
 */
public interface IdeasService {

	/** An API key is set (or this is the fake). With none, the app hides AI. */
	boolean isOn();

	Answer<List<SwapIdea>> swaps(SwapQuestion question);

	Answer<Places> places(String ingredient);

	Answer<PhotoReading> readPhoto(PhotoQuestion question);

	/** What the service was asked about one ingredient. Recipe line and title are empty without a recipe. */
	record SwapQuestion(String ingredient, String recipeLine, String recipeTitle, List<String> cupboard) {
	}

	/**
	 * One swap. {@code allergens} are the UK's major allergens it may add that the original usually lacks;
	 * {@code factor} is how much of a part to use per unit of the original, in the original's unit, or empty.
	 */
	record SwapIdea(String name, String how, String effect, List<String> allergens, List<Part> parts) {
	}

	record Part(String name, Double factor) {
	}

	/** Places found by searching the web, each with the page it was found on, and every page the search saw. */
	record Places(List<Place> places, List<Source> sources) {
	}

	record Place(String name, String where, String url) {
	}

	record Source(String title, String url) {
	}

	/**
	 * The photo as JPEGs. With boxes there are up to three: the whole page, then the ingredients, then the
	 * method. Without, just the whole page.
	 */
	record PhotoQuestion(byte[] page, byte[] ingredients, byte[] method) {
	}

	record PhotoReading(boolean isRecipe, String title, Integer servings, Integer prepMinutes, Integer cookMinutes,
			List<ReadLine> ingredients, List<String> steps) {
	}

	/** A line as printed, and whether the reader had to guess at any of it. */
	record ReadLine(String text, boolean unsure) {
	}

	/** Tokens and searches, for the cost of the call. The model is the one that answered. */
	record Usage(String model, long inputTokens, long outputTokens, long cacheWriteTokens, long cacheReadTokens,
			long searches) {

		public static final Usage NONE = new Usage(null, 0, 0, 0, 0, 0);

		Usage plus(Usage other) {
			return new Usage(other.model != null ? other.model : model, inputTokens + other.inputTokens,
					outputTokens + other.outputTokens, cacheWriteTokens + other.cacheWriteTokens,
					cacheReadTokens + other.cacheReadTokens, searches + other.searches);
		}
	}

	enum Outcome {
		/** Answered in full, in the expected shape. */
		OK,
		/** The service declined. */
		REFUSED,
		/** Cut off, or not in the expected shape. */
		BAD_OUTPUT,
		/** The service couldn't be reached or returned an error. */
		FAILED
	}

	/** {@code value} is set only when the outcome is OK. Usage is billed whatever the outcome. */
	record Answer<T>(Outcome outcome, T value, Usage usage) {

		public static <T> Answer<T> ok(T value, Usage usage) {
			return new Answer<>(Outcome.OK, value, usage);
		}

		public static <T> Answer<T> not(Outcome outcome, Usage usage) {
			return new Answer<>(outcome, null, usage);
		}
	}
}
