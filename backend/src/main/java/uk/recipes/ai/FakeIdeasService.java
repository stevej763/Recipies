package uk.recipes.ai;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Stands in for Claude in tests and the end-to-end run (RECIPES_AI_FAKE=true). Nothing leaves the machine.
 * By default it answers with fixed, made-up ideas; tests can change each answer and see what was asked.
 */
public class FakeIdeasService implements IdeasService {

	/** What a fake call costs, so the monthly limit can be tested. */
	public static final Usage USAGE = new Usage("fake", 1000, 200, 0, 0, 0);

	public final List<Object> asked = new CopyOnWriteArrayList<>();

	private volatile boolean on = true;
	private volatile Function<SwapQuestion, Answer<List<SwapIdea>>> swaps = FakeIdeasService::defaultSwaps;
	private volatile Function<String, Answer<Places>> places = FakeIdeasService::defaultPlaces;
	private volatile Function<PhotoQuestion, Answer<PhotoReading>> photos = q -> Answer.ok(page(), USAGE);

	/** Back to the default answers, switched on, with nothing asked. */
	public void reset() {
		on = true;
		swaps = FakeIdeasService::defaultSwaps;
		places = FakeIdeasService::defaultPlaces;
		photos = q -> Answer.ok(page(), USAGE);
		asked.clear();
	}

	public void setOn(boolean on) {
		this.on = on;
	}

	public void answerSwaps(Function<SwapQuestion, Answer<List<SwapIdea>>> answer) {
		swaps = answer;
	}

	public void answerPlaces(Function<String, Answer<Places>> answer) {
		places = answer;
	}

	public void answerPhotos(Function<PhotoQuestion, Answer<PhotoReading>> answer) {
		photos = answer;
	}

	@Override
	public boolean isOn() {
		return on;
	}

	@Override
	public Answer<List<SwapIdea>> swaps(SwapQuestion question) {
		asked.add(question);
		return swaps.apply(question);
	}

	@Override
	public Answer<Places> places(String ingredient) {
		asked.add(ingredient);
		return places.apply(ingredient);
	}

	@Override
	public Answer<PhotoReading> readPhoto(PhotoQuestion question) {
		asked.add(question);
		return photos.apply(question);
	}

	private static Answer<List<SwapIdea>> defaultSwaps(SwapQuestion q) {
		return Answer.ok(List.of(new SwapIdea("Lemon juice and a pinch of sugar", "Use half as much",
				"sharper, less fruity", List.of(), List.of(new Part("lemon", null), new Part("sugar", null)))), USAGE);
	}

	private static Answer<Places> defaultPlaces(String ingredient) {
		String page = "https://example.com/shop/" + ingredient.toLowerCase().replaceAll("[^a-z0-9]+", "-");
		return Answer.ok(new Places(List.of(new Place("Example World Foods", "Online, delivers across the UK", page)),
				List.of(new Source("Example World Foods", page))), USAGE);
	}

	/** A made-up page: a fraction, and one line the reader was unsure of. */
	public static PhotoReading page() {
		return new PhotoReading(true, "Halloumi & pepper traybake", 4, null, 30,
				List.of(new ReadLine("2 blocks halloumi", false), new ReadLine("3 red peppers", false),
						new ReadLine("½ tsp dried oregano", false), new ReadLine("2 tbsp harlssa", true),
						new ReadLine("1 red onion", false)),
				List.of("Slice everything and toss with the harissa.", "Roast for 30 minutes."));
	}
}
