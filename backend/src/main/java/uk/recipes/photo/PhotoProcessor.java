package uk.recipes.photo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.concurrent.Semaphore;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import uk.recipes.web.ProblemException;

/**
 * Turns an uploaded photo into the two JPEGs the app serves. Decoding to pixels and encoding again keeps
 * nothing of the original file but the picture: no EXIF, so no location, camera or time.
 */
@Component
public class PhotoProcessor {

	static final int LARGE = 2048;
	static final int SMALL = 640;
	/** Phones save 12 to 50 megapixels by default. Anything far beyond is refused before decoding. */
	static final long MAX_PIXELS = 100_000_000L;

	enum Format {
		JPEG, PNG, WEBP
	}

	record Encoded(byte[] bytes, int width, int height) {
	}

	record Processed(Encoded large, Encoded small) {
	}

	/** Decoding a big photo takes a lot of memory, so only a couple run at once. */
	private final Semaphore running = new Semaphore(2);

	PhotoProcessor() {
		// Registers the WebP and extra JPEG readers, which a packaged app doesn't always find on its own.
		ImageIO.scanForPlugins();
		ImageIO.setUseCache(false);
	}

	Processed process(byte[] upload) {
		Format format = format(upload);
		if (format == null) {
			throw unusable(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Use a JPEG, PNG or WebP photo.");
		}
		running.acquireUninterruptibly();
		try {
			BufferedImage image = decode(upload, format);
			if (format == Format.JPEG) {
				image = ExifOrientation.upright(image, ExifOrientation.of(upload));
			}
			BufferedImage large = fit(image, LARGE);
			BufferedImage small = fit(large, SMALL);
			return new Processed(encode(large), encode(small));
		}
		finally {
			running.release();
		}
	}

	/** By the file's first bytes. The name and type the browser sent aren't trusted. */
	static Format format(byte[] b) {
		if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
			return Format.JPEG;
		}
		if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G' && b[4] == 0x0D
				&& b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
			return Format.PNG;
		}
		if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E'
				&& b[10] == 'B' && b[11] == 'P') {
			return Format.WEBP;
		}
		return null;
	}

	private static BufferedImage decode(byte[] upload, Format format) {
		try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(upload))) {
			Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format.name().toLowerCase());
			if (!readers.hasNext()) {
				throw new IllegalStateException("No image reader for " + format);
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(in, true, true); // ignore metadata: it isn't kept
				int width = reader.getWidth(0);
				int height = reader.getHeight(0);
				if (width <= 0 || height <= 0) {
					throw unreadable();
				}
				if ((long) width * height > MAX_PIXELS) {
					throw unusable(HttpStatus.UNPROCESSABLE_CONTENT, "That photo is too large. Try a smaller one.");
				}
				// Skip pixels while reading anything much bigger than needed, to keep memory down.
				ImageReadParam param = reader.getDefaultReadParam();
				int step = Math.max(1, Math.max(width, height) / LARGE);
				if (step > 1) {
					param.setSourceSubsampling(step, step, 0, 0);
				}
				return reader.read(0, param);
			}
			finally {
				reader.dispose();
			}
		}
		catch (IOException | RuntimeException e) {
			if (e instanceof ProblemException problem) {
				throw problem;
			}
			throw unreadable();
		}
	}

	/**
	 * Part of a stored JPEG, for sending to the photo reader: the box is in fractions of the photo from its
	 * top left. With no box, the whole photo. Either way scaled to at most {@code max} on its longer side.
	 */
	public static byte[] part(byte[] jpeg, double x, double y, double width, double height, int max) {
		BufferedImage image;
		try {
			image = ImageIO.read(new java.io.ByteArrayInputStream(jpeg));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		if (image == null) {
			throw unreadable();
		}
		int left = (int) Math.floor(Math.clamp(x, 0, 1) * image.getWidth());
		int top = (int) Math.floor(Math.clamp(y, 0, 1) * image.getHeight());
		int w = Math.max(1, Math.min(image.getWidth() - left, (int) Math.ceil(width * image.getWidth())));
		int h = Math.max(1, Math.min(image.getHeight() - top, (int) Math.ceil(height * image.getHeight())));
		BufferedImage cut = left == 0 && top == 0 && w == image.getWidth() && h == image.getHeight() ? image
				: image.getSubimage(left, top, w, h);
		return encode(fit(cut, max)).bytes();
	}

	/** Scaled down so the longer side is at most {@code max}, on white where the image is see-through. */
	static BufferedImage fit(BufferedImage image, int max) {
		int w = image.getWidth();
		int h = image.getHeight();
		double scale = Math.min(1.0, (double) max / Math.max(w, h));
		int targetW = Math.max(1, (int) Math.round(w * scale));
		int targetH = Math.max(1, (int) Math.round(h * scale));

		BufferedImage current = image;
		// Halve in steps first: one big bilinear step leaves jagged edges.
		while (current.getWidth() / 2 >= targetW && current.getHeight() / 2 >= targetH) {
			current = draw(current, current.getWidth() / 2, current.getHeight() / 2);
		}
		if (current.getWidth() != targetW || current.getHeight() != targetH || current.getType() != BufferedImage.TYPE_INT_RGB) {
			current = draw(current, targetW, targetH);
		}
		return current;
	}

	private static BufferedImage draw(BufferedImage source, int w, int h) {
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			g.setColor(Color.WHITE);
			g.fillRect(0, 0, w, h);
			g.drawImage(source, 0, 0, w, h, null);
		}
		finally {
			g.dispose();
		}
		return out;
	}

	/** A plain JPEG. No metadata is passed to the writer, so none is written beyond the basic JFIF header. */
	private static Encoded encode(BufferedImage image) {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
			writer.setOutput(out);
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(0.85f);
			writer.write(null, new IIOImage(image, null, null), param);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		finally {
			writer.dispose();
		}
		return new Encoded(bytes.toByteArray(), image.getWidth(), image.getHeight());
	}

	private static ProblemException unreadable() {
		return unusable(HttpStatus.UNPROCESSABLE_CONTENT, "That photo couldn’t be read. Try another one.");
	}

	private static ProblemException unusable(HttpStatus status, String message) {
		return new ProblemException(status, message, java.util.Map.of("file", message));
	}
}
