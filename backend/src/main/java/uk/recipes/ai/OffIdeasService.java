package uk.recipes.ai;

import java.util.List;

/** No API key: nothing is ever sent. {@link AiCalls} refuses every call before it gets here. */
class OffIdeasService implements IdeasService {

	@Override
	public boolean isOn() {
		return false;
	}

	@Override
	public Answer<List<SwapIdea>> swaps(SwapQuestion question) {
		return Answer.not(Outcome.FAILED, Usage.NONE);
	}

	@Override
	public Answer<Places> places(String ingredient) {
		return Answer.not(Outcome.FAILED, Usage.NONE);
	}

	@Override
	public Answer<PhotoReading> readPhoto(PhotoQuestion question) {
		return Answer.not(Outcome.FAILED, Usage.NONE);
	}
}
