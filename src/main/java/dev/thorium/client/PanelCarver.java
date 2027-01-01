package dev.thorium.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Finds the slots and boxes in a grey panel's picture, and clears the grey around them. */
final class PanelCarver {
  private static final String BOOK = "textures/gui/recipe_book.png";

  /** Outline, highlight and rounded corner of a panel. */
  private static final int BORDER = 4;

  /** The recipe book has a second outline around its dark middle. */
  private static final int BOOK_BORDER = 10;

  private static final int OPAQUE = 0xFF000000;
  private static final int RGB = 0xFFFFFF;
  private static final int PANEL = 0xC6C6C6;
  private static final int FILL = 0x8B8B8B;
  private static final int DARK = 0x373737;
  private static final int SHADE = 0x555555;
  private static final int WHITE = 0xFFFFFF;
  private static final int BLACK = 0;
  private static final int ART = 0x90E4E9EE;
  private static final int WELL = 0x50000000;
  private static final int SMALLEST_WELL = 8;
  private static final int SMALLEST_PANEL = 1000;
  private static final int SMALLEST_SHEET = 128;
  private static final int LONG_LINE = 20;

  /** A row and a column that cross every panel. */
  private static final int MIDDLE = 20;

  private static final int SLOT = 18;
  private static final Box NOTHING = new Box(0, 0, 0, 0);
  private static final Known FOUND = new Known(List.of(), NOTHING);

  /** The brown parts of the villager's and smith's panels that become dark glass. */
  private static final List<Integer> BROWNS =
      List.of(0xFF51493A, 0xFF6B614C, 0xFF211D17, 0xFFA09172, 0xFF544C3B, 0xFFE0CA9F, 0xFF212121);

  /**
   * Panels whose slots run into other art and can't be found by their edges: the slots, and the
   * grey art to leave out.
   */
  private static final Map<String, Known> KNOWN =
      Map.of(
          "textures/gui/container/brewing_stand.png",
              new Known(List.of(slot(56, 51), slot(79, 58), slot(102, 51)), NOTHING),
          "textures/gui/container/loom.png",
              new Known(List.of(slot(13, 26), slot(33, 26), slot(23, 45)), new Box(4, 12, 56, 62)),
          "textures/gui/container/grindstone.png",
              new Known(List.of(slot(49, 19), slot(49, 40)), new Box(24, 12, 68, 62)),
          "textures/gui/container/beacon.png", new Known(List.of(), new Box(0, 0, 230, 102)));

  private record Known(List<Box> wells, Box leaveOut) {}

  private final NativeImage image;
  private final int width;
  private final int height;
  private final Known known;
  private final List<Box> wells;

  private PanelCarver(NativeImage image, Known known) {
    this.image = image;
    this.width = image.getWidth();
    this.height = image.getHeight();
    this.known = known;
    this.wells = new ArrayList<>(known.wells);
  }

  /**
   * Clears everything Minecraft draws to look like a grey panel, and returns where the slots and
   * boxes were.
   */
  static List<Box> carve(NativeImage image, String path) {
    PanelCarver carver = new PanelCarver(image, KNOWN.getOrDefault(path, FOUND));
    if (!carver.isPanel()) {
      return List.of();
    }
    carver.clearBorder(path.equals(BOOK) ? BOOK_BORDER : BORDER);
    carver.findWells();
    for (Box well : carver.wells) {
      carver.clear(well, image.getPixel(well.x() + 2, well.y() + 2) & RGB);
    }
    carver.clear(carver.known.leaveOut, BLACK);
    carver.clearLines();
    carver.recolour();
    return carver.wells;
  }

  private static Box slot(int itemX, int itemY) {
    return new Box(itemX - 1, itemY - 1, SLOT, SLOT);
  }

  private boolean isPanel() {
    if (this.width < SMALLEST_SHEET || this.height < SMALLEST_SHEET) {
      return false;
    }
    int panel = 0;
    for (int pixel : this.image.getPixels()) {
      panel += pixel == (OPAQUE | PANEL) ? 1 : 0;
    }
    return panel >= SMALLEST_PANEL;
  }

  private boolean is(int x, int y, int grey) {
    return x >= 0
        && y >= 0
        && x < this.width
        && y < this.height
        && this.image.getPixel(x, y) == (OPAQUE | grey);
  }

  private void findWells() {
    for (int y = 0; y < this.height; y++) {
      for (int x = 0; x < this.width; x++) {
        if (this.isCorner(x, y)) {
          this.addWell(x, y);
        }
      }
    }
  }

  /** A box starts where a dark line to the right and one down meet. */
  private boolean isCorner(int x, int y) {
    return this.is(x, y, DARK)
        && !this.is(x - 1, y, DARK)
        && !this.is(x, y - 1, DARK)
        && !this.known.leaveOut.has(x, y)
        && this.wells.stream().noneMatch(well -> well.has(x, y));
  }

  private void addWell(int x, int y) {
    int across = 1;
    while (this.is(x + across, y, DARK)) {
      across++;
    }
    int down = 1;
    while (this.is(x, y + down, DARK)) {
      down++;
    }
    if (across >= SMALLEST_WELL && down >= SMALLEST_WELL) {
      this.wells.add(
          new Box(x, y, Math.min(across + 1, this.width - x), Math.min(down + 1, this.height - y)));
    }
  }

  /** Empties part of the picture of Minecraft's greys and of one more colour. */
  private void clear(Box part, int also) {
    for (int y = part.y(); y < Math.min(part.bottom(), this.height); y++) {
      for (int x = part.x(); x < Math.min(part.right(), this.width); x++) {
        int colour = this.image.getPixel(x, y) & RGB;
        if (colour == also || colour == DARK || colour == FILL || isEdge(colour)) {
          this.image.setPixel(x, y, 0);
        }
      }
    }
  }

  private static boolean isEdge(int colour) {
    return colour == WHITE || colour == PANEL || colour == SHADE || colour == BLACK;
  }

  /**
   * Frames around lists and boxes: any long straight line in the colours Minecraft uses for edges.
   */
  private void clearLines() {
    boolean[] line = new boolean[this.width * this.height];
    for (int grey : new int[] {DARK, SHADE, WHITE, BLACK}) {
      for (int y = 0; y < this.height; y++) {
        this.markLines(line, grey, new Scan(0, y, 1, 0, this.width));
      }
      for (int x = 0; x < this.width; x++) {
        this.markLines(line, grey, new Scan(x, 0, 0, 1, this.height));
      }
    }
    for (int i = 0; i < line.length; i++) {
      if (line[i]) {
        this.image.setPixel(i % this.width, i / this.width, 0);
      }
    }
  }

  /** One row or column of the picture. */
  private record Scan(int x, int y, int stepX, int stepY, int length) {}

  private void markLines(boolean[] line, int grey, Scan scan) {
    int run = 0;
    for (int i = 0; i <= scan.length; i++) {
      if (this.is(scan.x + i * scan.stepX, scan.y + i * scan.stepY, grey)) {
        run++;
        continue;
      }
      for (int back = run >= LONG_LINE ? run : 0; back > 0; back--) {
        int at = i - back;
        line[(scan.y + at * scan.stepY) * this.width + scan.x + at * scan.stepX] = true;
      }
      run = 0;
    }
  }

  private void clearBorder(int border) {
    int right = 2;
    while (right < this.width && this.image.getPixel(right, MIDDLE) >>> 24 != 0) {
      right++;
    }
    int bottom = 2;
    while (bottom < this.height && this.image.getPixel(MIDDLE, bottom) >>> 24 != 0) {
      bottom++;
    }
    Box inside = new Box(0, 0, right, bottom).grow(-border);
    for (int y = 0; y < bottom; y++) {
      for (int x = 0; x < right; x++) {
        int colour = this.image.getPixel(x, y) & RGB;
        if (!inside.has(x, y) && colour != PANEL && isEdge(colour)) {
          this.image.setPixel(x, y, 0);
        }
      }
    }
  }

  private void recolour() {
    for (int y = 0; y < this.height; y++) {
      for (int x = 0; x < this.width; x++) {
        int pixel = this.image.getPixel(x, y);
        if (pixel == (OPAQUE | PANEL)) {
          this.image.setPixel(x, y, 0);
        } else if (pixel == (OPAQUE | FILL)) {
          this.image.setPixel(x, y, ART);
        } else if (BROWNS.contains(pixel)) {
          this.image.setPixel(x, y, WELL);
        }
      }
    }
  }
}
