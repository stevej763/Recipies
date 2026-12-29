package uk.recipes.photo;

import java.util.Optional;

/**
 * Where photo files live: a local folder in development, S3-compatible storage otherwise. Keys are made
 * by the app, never taken from a request.
 */
public interface PhotoStore {

	void put(String key, byte[] bytes, String contentType);

	/** Empty if nothing is stored under the key. */
	Optional<byte[]> get(String key);

	/** Does nothing if nothing is stored under the key. */
	void delete(String key);
}
