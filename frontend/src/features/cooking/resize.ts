/** The plan's limits: the browser shrinks a photo to 2048 pixels, and the server takes up to 10 MB. */
export const MAX_SIDE = 2048;
export const MAX_BYTES = 10 * 1024 * 1024;

export class PhotoProblem extends Error {}

/**
 * Shrinks a photo so its longer side is at most 2048 pixels, upright, as a JPEG. Drawing it again also
 * leaves its EXIF data behind, though the server strips that too. Where the browser can't decode the
 * photo, the original goes as it is and the server decides.
 */
export async function preparePhoto(file: File, turns = 0): Promise<Blob> {
  const resized = await resize(file, turns).catch(() => null);
  const photo = resized ?? file;
  if (photo.size > MAX_BYTES) throw new PhotoProblem('That photo is over 10 MB. Try a smaller one.');
  return photo;
}

/** Whether {@link preparePhoto} can turn a photo here. */
export const canTurn = () => typeof createImageBitmap === 'function';

/** `turns` is quarter turns clockwise, for straightening a photo of a recipe page. */
async function resize(file: File, turns: number): Promise<Blob | null> {
  if (typeof createImageBitmap !== 'function') return null;
  const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' });
  try {
    const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height));
    const width = Math.max(1, Math.round(bitmap.width * scale));
    const height = Math.max(1, Math.round(bitmap.height * scale));
    const quarter = ((turns % 4) + 4) % 4;
    const sideways = quarter % 2 === 1;
    const canvas = document.createElement('canvas');
    canvas.width = sideways ? height : width;
    canvas.height = sideways ? width : height;
    const context = canvas.getContext('2d');
    if (!context) return null;
    context.fillStyle = '#ffffff'; // see-through parts of a PNG would otherwise turn black
    context.fillRect(0, 0, canvas.width, canvas.height);
    context.translate(canvas.width / 2, canvas.height / 2);
    context.rotate((quarter * Math.PI) / 2);
    context.drawImage(bitmap, -width / 2, -height / 2, width, height);
    return await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9));
  } finally {
    bitmap.close();
  }
}
