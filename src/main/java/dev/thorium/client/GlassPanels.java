package dev.thorium.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.thorium.Thorium;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Inventory, chest and workbench panels as glass. Each panel's picture is read once: its slots
 * become rounded tiles, its grey goes, and only its other art (arrows, flames, icons) is kept.
 */
public final class GlassPanels {
  private static final int PANEL = 0xC6C6C6;
  private static final int FILL = 0x8B8B8B;
  private static final int DARK = 0x373737;
  private static final int SHADE = 0x555555;
  private static final int WHITE = 0xFFFFFF;
  private static final int RADIUS = 10;
  private static final int ART = 0x90E4E9EE;
  private static final int WELL = 0x50000000;
  private static final int SMALLEST_WELL = 8;

  /** Outline, highlight and rounded corner of a panel. */
  private static final int BORDER = 4;

  private static final int SMALLEST_PANEL = 1000;
  private static final int LONG_LINE = 20;

  /** Marks a place that something else is always drawn over. */
  private static final int COVERED = 0xFF0000;

  /**
   * Panels whose slots run into other art and can't be found by their edges: the slots, and the
   * grey art to leave out.
   */
  private static final Map<String, Known> KNOWN =
      Map.of(
          "textures/gui/container/brewing_stand.png",
              new Known(List.of(slot(56, 51), slot(79, 58), slot(102, 51)), new Well(0, 0, 0, 0)),
          "textures/gui/container/loom.png",
              new Known(List.of(slot(13, 26), slot(33, 26), slot(23, 45)), new Well(4, 12, 56, 62)),
          "textures/gui/container/grindstone.png",
              new Known(List.of(slot(49, 19), slot(49, 40)), new Well(24, 12, 68, 62)),
          "textures/gui/container/beacon.png", new Known(List.of(), new Well(0, 0, 230, 102)));

  private static final Known FOUND = new Known(List.of(), new Well(0, 0, 0, 0));
  private static final String BOOK = "textures/gui/recipe_book.png";

  /** The recipe book has a second outline around its dark middle. */
  private static final int BOOK_BORDER = 10;

  private static final Map<Identifier, Panel> PANELS = new HashMap<>();
  @Nullable private static Screen lastScreen;
  private static List<String> lastPacks = List.of();

  private record Well(int x, int y, int width, int height) {
    boolean holds(int px, int py) {
      return px >= this.x && py >= this.y && px < this.x + this.width && py < this.y + this.height;
    }

    boolean inside(float u, float v, int w, int h) {
      return this.x >= u
          && this.y >= v
          && this.x + this.width <= u + w
          && this.y + this.height <= v + h;
    }
  }

  private record Known(List<Well> wells, Well leaveOut) {}

  private static Well slot(int itemX, int itemY) {
    return new Well(itemX - 1, itemY - 1, 18, 18);
  }

  /** Without a picture of its own, the panel isn't one that can turn to glass. */
  private record Panel(
      @Nullable GpuTexture texture, @Nullable GpuTextureView view, List<Well> wells) {
    static final Panel NONE = new Panel(null, null, List.of());

    void close() {
      if (this.view != null && this.texture != null) {
        this.view.close();
        this.texture.close();
      }
    }
  }

  private GlassPanels() {}

  private static boolean on() {
    return Features.GLASS_MENUS.on() && Features.GLASS_MENUS.inventories.get();
  }

  public static void background(GuiGraphicsExtractor g, int x, int y, int width, int height) {
    if (on()) {
      Glass.thickPane(g, x, y, width, height, RADIUS, Features.GLASS_MENUS.tint.get());
    }
  }

  /** Draws the glass version of part of a panel's picture; false when Minecraft should draw it. */
  public static boolean draw(
      GuiGraphicsExtractor g,
      Identifier id,
      int x,
      int y,
      float u,
      float v,
      int width,
      int height,
      int sheetWidth,
      int sheetHeight) {
    boolean book = id.getPath().equals(BOOK);
    if ((!book && !id.getPath().startsWith("textures/gui/container/")) || !on()) {
      return false;
    }
    Panel panel = panel(id);
    if (panel.view == null) {
      return false;
    }
    if (book) {
      background(g, x, y, width, height);
    }
    for (Well well : panel.wells) {
      if (well.inside(u, v, width, height)) {
        Glass.card(g, x + well.x - (int) u, y + well.y - (int) v, well.width, well.height, 4, WELL);
      }
    }
    g.blit(
        panel.view,
        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST),
        x,
        y,
        x + width,
        y + height,
        u / sheetWidth,
        (u + width) / sheetWidth,
        v / sheetHeight,
        (v + height) / sheetHeight);
    return true;
  }

  private static Panel panel(Identifier id) {
    Minecraft mc = Minecraft.getInstance();
    Screen screen = mc.gui.screen();
    if (!Objects.equals(screen, lastScreen)) {
      lastScreen = screen;
      List<String> packs = List.copyOf(mc.getResourcePackRepository().getSelectedIds());
      if (!packs.equals(lastPacks)) {
        lastPacks = packs;
        PANELS.values().forEach(Panel::close);
        PANELS.clear();
      }
    }
    return PANELS.computeIfAbsent(id, GlassPanels::read);
  }

  private static Panel read(Identifier id) {
    try (InputStream in = Minecraft.getInstance().getResourceManager().open(id);
        NativeImage image = NativeImage.read(in)) {
      List<Well> wells =
          carve(
              image,
              KNOWN.getOrDefault(id.getPath(), FOUND),
              id.getPath().equals(BOOK) ? BOOK_BORDER : BORDER);
      if (wells.isEmpty()) {
        return Panel.NONE;
      }
      int width = image.getWidth();
      int height = image.getHeight();
      GpuTexture texture =
          RenderSystem.getDevice()
              .createTexture(
                  "Thorium glass panel",
                  GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                  GpuFormat.RGBA8_UNORM,
                  width,
                  height,
                  1,
                  1);
      RenderSystem.getDevice()
          .createCommandEncoder()
          .writeToTexture(texture, image.getPixelBytes(), 0, 0, 0, 0, width, height);
      return new Panel(texture, RenderSystem.getDevice().createTextureView(texture), wells);
    } catch (IOException | RuntimeException e) {
      Thorium.LOGGER.warn("Leaving {} as it is", id, e);
      return Panel.NONE;
    }
  }

  private static boolean is(NativeImage image, int x, int y, int grey) {
    return x >= 0
        && y >= 0
        && x < image.getWidth()
        && y < image.getHeight()
        && image.getPixel(x, y) == (0xFF000000 | grey);
  }

  /**
   * Clears everything Minecraft draws to look like a grey panel, and returns where the slots and
   * boxes were.
   */
  private static List<Well> carve(NativeImage image, Known known, int border) {
    if (!isPanel(image)) {
      return new ArrayList<>();
    }
    List<Well> wells = new ArrayList<>(known.wells);
    clearBorder(image, border);
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        // A box starts where a dark line to the right and one down meet.
        if (is(image, x, y, DARK)
            && !is(image, x - 1, y, DARK)
            && !is(image, x, y - 1, DARK)
            && !inOther(wells, x, y)
            && !known.leaveOut.holds(x, y)) {
          int across = 1;
          int down = 1;
          while (is(image, x + across, y, DARK)) {
            across++;
          }
          while (is(image, x, y + down, DARK)) {
            down++;
          }
          if (across >= SMALLEST_WELL && down >= SMALLEST_WELL) {
            wells.add(
                new Well(
                    x,
                    y,
                    Math.min(across + 1, image.getWidth() - x),
                    Math.min(down + 1, image.getHeight() - y)));
          }
        }
      }
    }
    for (Well well : wells) {
      clear(image, well, image.getPixel(well.x + 2, well.y + 2) & 0xFFFFFF);
    }
    clear(image, known.leaveOut, 0);
    clearLines(image);
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        switch (image.getPixel(x, y)) {
          case 0xFF000000 | PANEL, 0xFF000000 | COVERED -> image.setPixel(x, y, 0);
          case 0xFF51493A, 0xFF6B614C, 0xFF211D17, 0xFFA09172, 0xFF544C3B, 0xFFE0CA9F, 0xFF212121 ->
              image.setPixel(x, y, WELL);
          case 0xFF000000 | FILL -> image.setPixel(x, y, ART);
          default -> {}
        }
      }
    }
    return wells;
  }

  /** Empties part of the picture of Minecraft's greys and of one more colour. */
  private static void clear(NativeImage image, Well part, int also) {
    for (int y = part.y; y < part.y + part.height; y++) {
      for (int x = part.x; x < part.x + part.width; x++) {
        int colour = image.getPixel(x, y) & 0xFFFFFF;
        if (colour == also
            || colour == DARK
            || colour == FILL
            || colour == WHITE
            || colour == PANEL
            || colour == SHADE
            || colour == 0) {
          image.setPixel(x, y, 0);
        }
      }
    }
  }

  private static boolean isPanel(NativeImage image) {
    int panel = 0;
    for (int pixel : image.getPixels()) {
      panel += pixel == (0xFF000000 | PANEL) ? 1 : 0;
    }
    return panel >= SMALLEST_PANEL;
  }

  /**
   * Frames around lists and boxes: any long straight line in the colours Minecraft uses for edges.
   */
  private static void clearLines(NativeImage image) {
    int width = image.getWidth();
    int height = image.getHeight();
    boolean[] line = new boolean[width * height];
    for (int grey : new int[] {DARK, SHADE, WHITE, 0}) {
      for (int y = 0; y < height; y++) {
        for (int x = 0, run = 0; x <= width; x++) {
          if (is(image, x, y, grey)) {
            run++;
          } else {
            for (int i = 1; run >= LONG_LINE && i <= run; i++) {
              line[y * width + x - i] = true;
            }
            run = 0;
          }
        }
      }
      for (int x = 0; x < width; x++) {
        for (int y = 0, run = 0; y <= height; y++) {
          if (is(image, x, y, grey)) {
            run++;
          } else {
            for (int i = 1; run >= LONG_LINE && i <= run; i++) {
              line[(y - i) * width + x] = true;
            }
            run = 0;
          }
        }
      }
    }
    for (int i = 0; i < line.length; i++) {
      if (line[i]) {
        image.setPixel(i % width, i / width, 0);
      }
    }
  }

  private static boolean inOther(List<Well> wells, int x, int y) {
    for (Well well : wells) {
      if (well.holds(x, y)) {
        return true;
      }
    }
    return false;
  }

  private static void clearBorder(NativeImage image, int border) {
    int right = 0;
    int bottom = 0;
    while ((right < image.getWidth() && image.getPixel(right, 20) >>> 24 != 0) || right < 2) {
      right++;
    }
    while ((bottom < image.getHeight() && image.getPixel(20, bottom) >>> 24 != 0) || bottom < 2) {
      bottom++;
    }
    for (int y = 0; y < bottom; y++) {
      for (int x = 0; x < right; x++) {
        if (x < border || y < border || x >= right - border || y >= bottom - border) {
          int colour = image.getPixel(x, y) & 0xFFFFFF;
          if (colour == 0 || colour == WHITE || colour == SHADE) {
            image.setPixel(x, y, 0);
          }
        }
      }
    }
  }
}
