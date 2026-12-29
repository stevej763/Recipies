package uk.recipes.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FolderPhotoStoreTests {

	@TempDir
	Path folder;

	@Test
	void storesReadsAndDeletesAPhoto() {
		FolderPhotoStore store = new FolderPhotoStore(folder);
		byte[] photo = { 1, 2, 3 };
		store.put("households/a/photos/b-large.jpg", photo, "image/jpeg");
		assertThat(folder.resolve("households/a/photos/b-large.jpg")).exists();
		assertThat(store.get("households/a/photos/b-large.jpg")).hasValueSatisfying(b -> assertThat(b).isEqualTo(photo));
		store.delete("households/a/photos/b-large.jpg");
		assertThat(store.get("households/a/photos/b-large.jpg")).isEmpty();
		store.delete("households/a/photos/b-large.jpg");
	}

	@Test
	void refusesKeysThatLeaveTheFolder() {
		FolderPhotoStore store = new FolderPhotoStore(folder);
		for (String key : new String[] { "../x.jpg", "/etc/passwd", "a/../../x", "a//b", "" }) {
			assertThatThrownBy(() -> store.get(key)).as(key).isInstanceOf(IllegalArgumentException.class);
		}
	}
}
