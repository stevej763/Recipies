package uk.recipes.photo;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

import software.amazon.awssdk.services.s3.S3Client;

/** The S3 store against Garage, as compose.dev.yaml runs it. */
class S3PhotoStoreTests {

	static final String BUCKET = "recipes-photos";

	/** Keep in step with the Garage image and keys in compose.dev.yaml. */
	@SuppressWarnings("resource")
	static final GenericContainer<?> GARAGE = new GenericContainer<>("dxflrs/garage:v2.6.0")
		.withCommand("/garage", "server", "--single-node", "--default-bucket")
		.withEnv("GARAGE_RPC_SECRET", "4f1c2a7d9e0b3c6f8a1d2e4b7c9f0a3d5e6b8c1f2a4d7e9b0c3f5a6d8e1b2c4f")
		.withEnv("GARAGE_DEFAULT_BUCKET", BUCKET)
		.withEnv("GARAGE_DEFAULT_ACCESS_KEY", "GK0123456789abcdef01234567")
		.withEnv("GARAGE_DEFAULT_SECRET_KEY", "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef")
		.withCopyFileToContainer(MountableFile.forHostPath("../garage.toml"), "/etc/garage.toml")
		.withExposedPorts(3900)
		.waitingFor(Wait.forLogMessage(".*Initializing S3 API server.*", 1));

	static S3Client s3;
	static S3PhotoStore store;

	@BeforeAll
	static void start() throws InterruptedException {
		GARAGE.start();
		s3 = new PhotoConfig().photoS3Client("http://" + GARAGE.getHost() + ":" + GARAGE.getMappedPort(3900), "garage",
				"GK0123456789abcdef01234567", "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
		store = new S3PhotoStore(s3, BUCKET);
		// The default bucket and key are made just after the S3 server starts.
		Instant until = Instant.now().plus(Duration.ofSeconds(30));
		while (true) {
			try {
				s3.headBucket(b -> b.bucket(BUCKET));
				return;
			}
			catch (RuntimeException e) {
				if (Instant.now().isAfter(until)) {
					throw e;
				}
				Thread.sleep(250);
			}
		}
	}

	@AfterAll
	static void stop() {
		if (s3 != null) {
			s3.close();
		}
		GARAGE.stop();
	}

	@Test
	void storesReadsAndDeletesAPhoto() {
		byte[] photo = TestPhotos.phoneJpeg(20, 10, 1);
		String key = "households/test/photos/one-large.jpg";

		assertThat(store.get(key)).isEmpty();
		store.put(key, photo, "image/jpeg");
		assertThat(store.get(key)).hasValueSatisfying(bytes -> assertThat(bytes).isEqualTo(photo));
		assertThat(s3.headObject(b -> b.bucket(BUCKET).key(key)).contentType()).isEqualTo("image/jpeg");

		store.delete(key);
		assertThat(store.get(key)).isEmpty();
		store.delete(key); // nothing there: no error
	}
}
