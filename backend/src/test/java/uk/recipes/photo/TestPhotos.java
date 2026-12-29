package uk.recipes.photo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

/** Photos made for tests, including one carrying the EXIF data a phone camera adds. */
public final class TestPhotos {

	/** Text written into the fake camera's EXIF, to look for in what the app stores. */
	public static final String CAMERA = "SecretPhone";

	private TestPhotos() {
	}

	/**
	 * A JPEG as a phone saves it: red on the left half, blue on the right, with EXIF holding the camera's
	 * name, a GPS position and the given orientation.
	 */
	public static byte[] phoneJpeg(int width, int height, int orientation) {
		byte[] plain = encode(halves(width, height), "jpeg");
		return withExif(plain, exif(orientation));
	}

	public static byte[] png(BufferedImage image) {
		return encode(image, "png");
	}

	public static BufferedImage halves(int width, int height) {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.setColor(Color.RED);
		g.fillRect(0, 0, width / 2, height);
		g.setColor(Color.BLUE);
		g.fillRect(width / 2, 0, width - width / 2, height);
		g.dispose();
		return image;
	}

	public static BufferedImage read(byte[] bytes) {
		try {
			return ImageIO.read(new ByteArrayInputStream(bytes));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** True if the bytes contain this text anywhere. */
	public static boolean contains(byte[] bytes, String text) {
		return new String(bytes, StandardCharsets.ISO_8859_1).contains(text);
	}

	/** True if the JPEG has an APP1 segment, which is where EXIF and XMP live. */
	public static boolean hasApp1(byte[] jpeg) {
		int pos = 2;
		while (pos + 4 <= jpeg.length && (jpeg[pos] & 0xFF) == 0xFF) {
			int marker = jpeg[pos + 1] & 0xFF;
			if (marker == 0xDA) {
				return false;
			}
			if (marker == 0xE1) {
				return true;
			}
			pos += 2 + (((jpeg[pos + 2] & 0xFF) << 8) | (jpeg[pos + 3] & 0xFF));
		}
		return false;
	}

	private static byte[] encode(BufferedImage image, String format) {
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, format, out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Big-endian TIFF: IFD0 with Make, Orientation and a GPS IFD holding a latitude reference. */
	private static byte[] exif(int orientation) {
		byte[] make = (CAMERA + "\0").getBytes(StandardCharsets.US_ASCII);
		ByteBuffer tiff = ByteBuffer.allocate(68 + make.length);
		tiff.put((byte) 'M').put((byte) 'M').putShort((short) 42).putInt(8);
		// IFD0 at 8: three entries, ends at 50
		tiff.putShort((short) 3);
		tiff.putShort((short) 0x010F).putShort((short) 2).putInt(make.length).putInt(68); // Make
		tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientation).putShort((short) 0);
		tiff.putShort((short) 0x8825).putShort((short) 4).putInt(1).putInt(50); // GPS IFD
		tiff.putInt(0);
		// GPS IFD at 50: GPSLatitudeRef "N", ends at 68
		tiff.putShort((short) 1);
		tiff.putShort((short) 0x0001).putShort((short) 2).putInt(2).put((byte) 'N').put((byte) 0).putShort((short) 0);
		tiff.putInt(0);
		tiff.put(make);
		return tiff.array();
	}

	/** Puts an APP1 EXIF segment after the JFIF header, where cameras put it. */
	private static byte[] withExif(byte[] jpeg, byte[] tiff) {
		int app0End = 4 + (((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF));
		int length = 2 + 6 + tiff.length;
		ByteBuffer out = ByteBuffer.allocate(jpeg.length + 2 + length);
		out.put(jpeg, 0, app0End);
		out.put((byte) 0xFF).put((byte) 0xE1).putShort((short) length);
		out.put("Exif\0\0".getBytes(StandardCharsets.US_ASCII)).put(tiff);
		out.put(jpeg, app0End, jpeg.length - app0End);
		return out.array();
	}
}
