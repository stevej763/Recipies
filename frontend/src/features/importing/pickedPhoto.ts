/**
 * The photo picked on Add a recipe, held in memory for the mark screen. It isn't sent anywhere until
 * the user asks for it to be read, and it goes if the page is reloaded.
 */
let picked: File | null = null;

export function pickPhoto(file: File) {
  picked = file;
}

export function pickedPhoto(): File | null {
  return picked;
}

export function forgetPickedPhoto() {
  picked = null;
}
