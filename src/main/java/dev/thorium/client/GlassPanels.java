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
  private static final int RADIUS = 10;
  private static final int WELL_RADIUS = 4;
  private static final int WELL = 0x50000000;
  private static final String FOLDER = "textures/gui/container/";
  private static final String BOOK = "textures/gui/recipe_book.png";

  private static final Map<Identifier, Panel> PANELS = new HashMap<>();
  @Nullable private static Screen lastScreen;
  private static List<String> lastPacks = List.of();

  /** Which part of a panel's picture to draw: where it starts, and how big the whole sheet is. */
  public record Part(float u, float v, int sheetWidth, int sheetHeight) {}

  /** Without a picture of its own, the panel isn't one that can turn to glass. */
  private record Panel(
      @Nullable GpuTexture texture, @Nullable GpuTextureView view, List<Box> wells) {
    static final Panel NONE = new Panel(null, null, List.of());

    static Panel of(GpuTexture texture, List<Box> wells) {
      return new Panel(texture, RenderSystem.getDevice().createTextureView(texture), wells);
    }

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

  /** The pane behind a panel, if panels are glass. */
  public static void background(GuiGraphicsExtractor g, Box box) {
    if (on()) {
      Glass.thickPane(g, box, RADIUS, Features.GLASS_MENUS.tint.get());
    }
  }

  /** Draws the glass version of part of a panel's picture; false when Minecraft should draw it. */
  public static boolean draw(GuiGraphicsExtractor g, Identifier id, Box box, Part part) {
    boolean book = BOOK.equals(id.getPath());
    if ((!book && !id.getPath().startsWith(FOLDER)) || !on()) {
      return false;
    }
    Panel panel = panel(id);
    if (panel.view == null) {
      return false;
    }
    if (book) {
      background(g, box);
    }
    Box shown = new Box((int) part.u, (int) part.v, box.width(), box.height());
    for (Box well : panel.wells) {
      if (shown.holds(well)) {
        Box at = well.move(box.x() - shown.x(), box.y() - shown.y());
        Glass.card(g, at, WELL_RADIUS, WELL);
      }
    }
    art(g, panel.view, box, part);
    return true;
  }

  private static void art(GuiGraphicsExtractor g, GpuTextureView view, Box box, Part part) {
    g.blit(
        view,
        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST),
        box.x(),
        box.y(),
        box.right(),
        box.bottom(),
        part.u / part.sheetWidth,
        (part.u + box.width()) / part.sheetWidth,
        part.v / part.sheetHeight,
        (part.v + box.height()) / part.sheetHeight);
  }

  private static Panel panel(Identifier id) {
    Screen screen = Minecraft.getInstance().gui.screen();
    if (!Objects.equals(screen, lastScreen)) {
      lastScreen = screen;
      List<String> packs =
          List.copyOf(Minecraft.getInstance().getResourcePackRepository().getSelectedIds());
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
      List<Box> wells = PanelCarver.carve(image, id.getPath());
      if (wells.isEmpty()) {
        return Panel.NONE;
      }
      return Panel.of(upload(image), wells);
    } catch (IOException e) {
      Thorium.LOGGER.warn("Leaving {} as it is", id, e);
      return Panel.NONE;
    }
  }

  private static GpuTexture upload(NativeImage image) {
    int width = image.getWidth();
    int height = image.getHeight();
    int usage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    GpuTexture texture =
        RenderSystem.getDevice()
            .createTexture(
                "Thorium glass panel", usage, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
    RenderSystem.getDevice()
        .createCommandEncoder()
        .writeToTexture(texture, image.getPixelBytes(), 0, 0, 0, 0, width, height);
    return texture;
  }
}
