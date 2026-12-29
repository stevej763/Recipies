package uk.recipes.photo;

import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;

/**
 * Reads the EXIF orientation of a JPEG and turns the pixels upright. Re-encoding drops all EXIF data, so
 * without this a phone photo taken on its side would come out sideways.
 */
final class ExifOrientation {

	private static final int ORIENTATION_TAG = 0x0112;

	private ExifOrientation() {
	}

	/** 1 (upright) to 8, or 1 if the file has no readable orientation. */
	static int of(byte[] jpeg) {
		try {
			int pos = 2; // after SOI
			while (pos + 4 <= jpeg.length) {
				if ((jpeg[pos] & 0xFF) != 0xFF) {
					return 1;
				}
				int marker = jpeg[pos + 1] & 0xFF;
				if (marker == 0xFF) { // fill byte
					pos++;
					continue;
				}
				if (marker == 0xDA || marker == 0xD9) { // image data or end: no EXIF before it
					return 1;
				}
				int length = u16(jpeg, pos + 2, false);
				if (length < 2) {
					return 1;
				}
				int start = pos + 4;
				if (marker == 0xE1 && length >= 8 && start + 6 <= jpeg.length && isExifHeader(jpeg, start)) {
					return fromTiff(jpeg, start + 6, Math.min(jpeg.length, pos + 2 + length));
				}
				pos += 2 + length;
			}
		}
		catch (IndexOutOfBoundsException e) {
			// A damaged header: treat as upright.
		}
		return 1;
	}

	private static boolean isExifHeader(byte[] b, int at) {
		return b[at] == 'E' && b[at + 1] == 'x' && b[at + 2] == 'i' && b[at + 3] == 'f' && b[at + 4] == 0
				&& b[at + 5] == 0;
	}

	private static int fromTiff(byte[] b, int tiff, int end) {
		boolean little;
		if (b[tiff] == 'I' && b[tiff + 1] == 'I') {
			little = true;
		}
		else if (b[tiff] == 'M' && b[tiff + 1] == 'M') {
			little = false;
		}
		else {
			return 1;
		}
		int ifd = tiff + (int) u32(b, tiff + 4, little);
		if (ifd + 2 > end) {
			return 1;
		}
		int entries = u16(b, ifd, little);
		for (int i = 0; i < entries; i++) {
			int entry = ifd + 2 + i * 12;
			if (entry + 12 > end) {
				return 1;
			}
			if (u16(b, entry, little) == ORIENTATION_TAG) {
				int value = u16(b, entry + 8, little);
				return value >= 1 && value <= 8 ? value : 1;
			}
		}
		return 1;
	}

	private static int u16(byte[] b, int at, boolean little) {
		int a = b[at] & 0xFF;
		int c = b[at + 1] & 0xFF;
		return little ? (c << 8) | a : (a << 8) | c;
	}

	private static long u32(byte[] b, int at, boolean little) {
		long hi = u16(b, little ? at + 2 : at, little);
		long lo = u16(b, little ? at : at + 2, little);
		return (hi << 16) | lo;
	}

	/** The image as it should be seen. Orientation 1, or anything unknown, returns it unchanged. */
	static BufferedImage upright(BufferedImage image, int orientation) {
		int w = image.getWidth();
		int h = image.getHeight();
		// Where a stored pixel (x, y) is seen: x' = m00 x + m01 y + m02, y' = m10 x + m11 y + m12.
		AffineTransform t = switch (orientation) {
			case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0); // mirrored left to right
			case 3 -> new AffineTransform(-1, 0, 0, -1, w, h); // upside down
			case 4 -> new AffineTransform(1, 0, 0, -1, 0, h); // mirrored top to bottom
			case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0); // transposed
			case 6 -> new AffineTransform(0, 1, -1, 0, h, 0); // needs turning a quarter clockwise
			case 7 -> new AffineTransform(0, -1, -1, 0, h, w); // transversed
			case 8 -> new AffineTransform(0, -1, 1, 0, 0, w); // needs turning a quarter anticlockwise
			default -> null;
		};
		if (t == null) {
			return image;
		}
		boolean swap = orientation >= 5;
		BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
		var g = out.createGraphics();
		try {
			g.drawImage(image, t, null);
		}
		finally {
			g.dispose();
		}
		return out;
	}
}
