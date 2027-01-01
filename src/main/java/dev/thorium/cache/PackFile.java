package dev.thorium.cache;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileChannel.MapMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Cached items one after another in one file. Each: mark, key, numbers about it, and its packed
 * bytes.
 */
final class PackFile {
  private static final int MARK = 0x54484331;
  private static final int MAX_META = 16;
  private final Map<String, Integer> positions = new HashMap<>();
  private final ByteBuffer bytes;

  private PackFile(ByteBuffer bytes) {
    this.bytes = bytes;
  }

  static final class Item {
    private final int[] meta;
    private final int rawLength;
    private final byte[] packed;

    Item(int[] meta, int rawLength, byte[] packed) {
      this.meta = meta;
      this.rawLength = rawLength;
      this.packed = packed;
    }

    int[] meta() {
      return this.meta;
    }

    int rawLength() {
      return this.rawLength;
    }

    byte[] packed() {
      return this.packed;
    }

    byte[] write(String key) {
      byte[] name = key.getBytes(StandardCharsets.UTF_8);
      int ints = 1 + 1 + this.meta.length + 1 + 1;
      ByteBuffer out =
          ByteBuffer.allocate(
              ints * Integer.BYTES + Short.BYTES + name.length + this.packed.length);
      out.putInt(MARK).putShort((short) name.length).put(name).putInt(this.meta.length);
      for (int number : this.meta) {
        out.putInt(number);
      }
      return out.putInt(this.rawLength).putInt(this.packed.length).put(this.packed).array();
    }
  }

  static PackFile empty() {
    return new PackFile(ByteBuffer.allocate(0));
  }

  static PackFile open(Path path) throws IOException {
    try (FileChannel channel = FileChannel.open(path)) {
      PackFile file = new PackFile(channel.map(MapMode.READ_ONLY, 0L, channel.size()));
      ByteBuffer reader = file.bytes.duplicate();
      boolean more = true;
      while (more) {
        more = file.index(reader);
      }
      return file;
    }
  }

  boolean contains(String key) {
    return this.positions.containsKey(key);
  }

  @Nullable Item read(String key) {
    Integer position = this.positions.get(key);
    if (position == null) {
      return null;
    }
    ByteBuffer reader = this.bytes.duplicate().position(position);
    int[] meta = new int[reader.getInt()];
    for (int i = 0; i < meta.length; i++) {
      meta[i] = reader.getInt();
    }
    int rawLength = reader.getInt();
    byte[] packed = new byte[reader.getInt()];
    reader.get(packed);
    return new Item(meta, rawLength, packed);
  }

  private boolean index(ByteBuffer reader) {
    if (reader.remaining() < 2 * Integer.BYTES || reader.getInt() != MARK) {
      return false;
    }
    byte[] name = new byte[Short.toUnsignedInt(reader.getShort())];
    if (reader.remaining() < name.length + Integer.BYTES) {
      return false;
    }
    reader.get(name);
    int position = reader.position();
    int metaBytes = reader.getInt() * Integer.BYTES;
    if (metaBytes < 0
        || metaBytes > MAX_META * Integer.BYTES
        || reader.remaining() < metaBytes + 2 * Integer.BYTES) {
      return false;
    }
    reader.position(reader.position() + metaBytes + Integer.BYTES);
    int packedLength = reader.getInt();
    if (packedLength < 0 || reader.remaining() < packedLength) {
      return false;
    }
    reader.position(reader.position() + packedLength);
    this.positions.put(new String(name, StandardCharsets.UTF_8), position);
    return true;
  }
}
