package dev.thorium.cache;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackFileTest {
  private static final byte[] PACKED = {1, 2, 3};
  @TempDir private Path folder;
  private Path path;
  private byte[] item;

  @BeforeEach
  void prepare() {
    this.path = this.folder.resolve("cache.pack");
    this.item = new PackFile.Item(new int[] {44_100, 2}, 9, PACKED).write("sound");
  }

  @Test
  void readsBackWhatWasWritten() throws IOException {
    Files.write(this.path, this.item);
    PackFile.Item found = PackFile.open(this.path).read("sound");
    assertNotNull(found);
    assertArrayEquals(new int[] {44_100, 2}, found.meta());
    assertEquals(9, found.rawLength());
    assertArrayEquals(PACKED, found.packed());
  }

  @Test
  void keepsWhatComesBeforeDamage() throws IOException {
    byte[] twice = Arrays.copyOf(this.item, this.item.length * 2 - 1);
    System.arraycopy(this.item, 0, twice, this.item.length, this.item.length - 1);
    Files.write(this.path, twice);
    assertTrue(PackFile.open(this.path).contains("sound"));
  }

  @Test
  void findsNothingInAnotherKindOfFile() throws IOException {
    Files.writeString(this.path, "this is no cache at all");
    assertFalse(PackFile.open(this.path).contains("sound"));
  }

  @Test
  void holdsNothingWhenEmpty() {
    assertNull(PackFile.empty().read("sound"));
  }
}
