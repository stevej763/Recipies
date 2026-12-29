package uk.recipes.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;

import uk.recipes.web.ProblemException;

class PhotoProcessorTests {

	private final PhotoProcessor processor = new PhotoProcessor();

	@Test
	void aPhonePhotoLosesItsLocationAndCameraButStaysUpright() {
		// Stored sideways, as phones do, with orientation 6: turn a quarter clockwise to view.
		byte[] upload = TestPhotos.phoneJpeg(400, 300, 6);
		assertThat(TestPhotos.contains(upload, TestPhotos.CAMERA)).isTrue();
		assertThat(ExifOrientation.of(upload)).isEqualTo(6);

		PhotoProcessor.Processed result = processor.process(upload);

		for (PhotoProcessor.Encoded encoded : new PhotoProcessor.Encoded[] { result.large(), result.small() }) {
			byte[] out = encoded.bytes();
			assertThat(PhotoProcessor.format(out)).isEqualTo(PhotoProcessor.Format.JPEG);
			assertThat(TestPhotos.hasApp1(out)).as("no EXIF or XMP segment").isFalse();
			assertThat(TestPhotos.contains(out, "Exif")).isFalse();
			assertThat(TestPhotos.contains(out, TestPhotos.CAMERA)).isFalse();
			assertThat(ExifOrientation.of(out)).isEqualTo(1);
		}
		assertThat(result.large().width()).isEqualTo(300);
		assertThat(result.large().height()).isEqualTo(400);
		// The red left half is now on top.
		BufferedImage seen = TestPhotos.read(result.large().bytes());
		assertThat(isRed(seen.getRGB(150, 20))).isTrue();
		assertThat(isBlue(seen.getRGB(150, 380))).isTrue();
	}

	@ParameterizedTest(name = "orientation {0}")
	@CsvSource({
			// orientation, then where the stored top-left corner is seen
			"1, top-left", "2, top-right", "3, bottom-right", "4, bottom-left",
			"5, top-left", "6, top-right", "7, bottom-right", "8, bottom-left" })
	void turnsEveryOrientationUpright(int orientation, String corner) {
		BufferedImage stored = new BufferedImage(30, 20, BufferedImage.TYPE_INT_RGB);
		stored.setRGB(0, 0, Color.RED.getRGB());
		for (int x = 1; x < 30; x++) {
			stored.setRGB(x, 0, Color.GREEN.getRGB()); // the stored top edge, to tell 5 from 1
		}

		BufferedImage seen = ExifOrientation.upright(stored, orientation);

		boolean sideways = orientation >= 5;
		assertThat(seen.getWidth()).isEqualTo(sideways ? 20 : 30);
		assertThat(seen.getHeight()).isEqualTo(sideways ? 30 : 20);
		int right = seen.getWidth() - 1;
		int bottom = seen.getHeight() - 1;
		int x = corner.endsWith("right") ? right : 0;
		int y = corner.startsWith("bottom") ? bottom : 0;
		assertThat(seen.getRGB(x, y)).as(corner).isEqualTo(Color.RED.getRGB());
		// The stored top edge runs across when upright, and down when sideways.
		int alongX = corner.endsWith("right") ? x - 1 : x + 1;
		int alongY = corner.startsWith("bottom") ? y - 1 : y + 1;
		int next = sideways ? seen.getRGB(x, alongY) : seen.getRGB(alongX, y);
		assertThat(next).isEqualTo(Color.GREEN.getRGB());
	}

	@Test
	void scalesALargePhotoToTwoSizes() {
		PhotoProcessor.Processed result = processor.process(TestPhotos.png(TestPhotos.halves(4100, 3000)));
		assertThat(result.large().width()).isEqualTo(2048);
		assertThat(result.large().height()).isEqualTo(1499);
		assertThat(result.small().width()).isEqualTo(640);
		assertThat(result.small().height()).isEqualTo(468);
		BufferedImage small = TestPhotos.read(result.small().bytes());
		assertThat(small.getWidth()).isEqualTo(640);
		assertThat(isRed(small.getRGB(100, 200))).isTrue();
		assertThat(isBlue(small.getRGB(540, 200))).isTrue();
	}

	@Test
	void keepsASmallPhotoItsOwnSize() {
		PhotoProcessor.Processed result = processor.process(TestPhotos.phoneJpeg(500, 400, 1));
		assertThat(result.large().width()).isEqualTo(500);
		assertThat(result.large().height()).isEqualTo(400);
		assertThat(result.small().width()).isEqualTo(500);
	}

	@Test
	void putsSeeThroughPartsOnWhite() {
		BufferedImage clear = new BufferedImage(50, 50, BufferedImage.TYPE_INT_ARGB);
		PhotoProcessor.Processed result = processor.process(TestPhotos.png(clear));
		int rgb = TestPhotos.read(result.large().bytes()).getRGB(25, 25);
		assertThat(rgb & 0xFF).isGreaterThan(240);
		assertThat((rgb >> 8) & 0xFF).isGreaterThan(240);
	}

	@Test
	void readsWebP() throws IOException {
		byte[] webp;
		try (InputStream in = getClass().getResourceAsStream("/photos/dish.webp")) {
			webp = in.readAllBytes();
		}
		PhotoProcessor.Processed result = processor.process(webp);
		assertThat(result.large().width()).isEqualTo(40);
		assertThat(result.large().height()).isEqualTo(30);
		assertThat(PhotoProcessor.format(result.large().bytes())).isEqualTo(PhotoProcessor.Format.JPEG);
	}

	@Test
	void refusesWhatIsNotAPhotoWhateverItIsCalled() {
		assertThatThrownBy(() -> processor.process("GIF89a not allowed".getBytes()))
			.isInstanceOfSatisfying(ProblemException.class, e -> {
				assertThat(e.status()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
				assertThat(e.errors()).containsEntry("file", "Use a JPEG, PNG or WebP photo.");
			});
	}

	@Test
	void refusesABrokenPhoto() {
		byte[] broken = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 1, 2, 3 };
		assertThatThrownBy(() -> processor.process(broken))
			.isInstanceOfSatisfying(ProblemException.class, e -> {
				assertThat(e.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
				assertThat(e.getMessage()).isEqualTo("That photo couldn’t be read. Try another one.");
			});
	}

	/** A tiny file claiming to be enormous is refused from its header, before any pixels are decoded. */
	@Test
	void refusesAHugeImageBeforeDecodingIt() {
		assertThatThrownBy(() -> processor.process(pngHeader(20_000, 20_000)))
			.isInstanceOfSatisfying(ProblemException.class, e -> {
				assertThat(e.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
				assertThat(e.getMessage()).isEqualTo("That photo is too large. Try a smaller one.");
			});
	}

	@Test
	void anOrientationIsOnlyReadFromExif() {
		assertThat(ExifOrientation.of(TestPhotos.phoneJpeg(20, 20, 8))).isEqualTo(8);
		assertThat(ExifOrientation.of(TestPhotos.phoneJpeg(20, 20, 0))).isEqualTo(1);
		assertThat(ExifOrientation.of(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0, 40 })).isEqualTo(1);
	}

	private static boolean isRed(int rgb) {
		return ((rgb >> 16) & 0xFF) > 200 && (rgb & 0xFF) < 60;
	}

	private static boolean isBlue(int rgb) {
		return (rgb & 0xFF) > 200 && ((rgb >> 16) & 0xFF) < 60;
	}

	/** A PNG signature and IHDR chunk, and nothing else. */
	private static byte[] pngHeader(int width, int height) {
		ByteBuffer chunk = ByteBuffer.allocate(17);
		chunk.put("IHDR".getBytes()).putInt(width).putInt(height)
			.put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
		CRC32 crc = new CRC32();
		crc.update(chunk.array());
		ByteBuffer png = ByteBuffer.allocate(8 + 4 + 17 + 4);
		png.put(new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A });
		png.putInt(13).put(chunk.array()).putInt((int) crc.getValue());
		return png.array();
	}
}
