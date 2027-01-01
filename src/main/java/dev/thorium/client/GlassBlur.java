package dev.thorium.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import org.jspecify.annotations.Nullable;

/**
 * The blurred picture of the world that glass shows. Made once a frame, at a fraction of the
 * screen's size, and only where there is glass.
 */
public final class GlassBlur {
  /** Pixels around glass and its shadow that its blur reaches. */
  private static final int REACH = 24;

  private static final RenderPipeline SHRINK =
      RenderPipeline.builder()
          .withLocation(ThoriumClient.id("pipeline/glass_shrink"))
          .withVertexShader("core/screentriangle")
          .withFragmentShader(ThoriumClient.id("core/glass_shrink"))
          .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
          .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
          .withColorTargetState(ColorTargetState.DEFAULT)
          .build();

  /** A quarter and an eighth of the window's width and height. */
  @Nullable private static RenderTarget quarter;

  @Nullable private static RenderTarget eighth;
  private static final List<ScreenRectangle> PANES = new ArrayList<>();

  private GlassBlur() {}

  /** Panes that share enough ground are blurred as one. */
  static void addPane(ScreenRectangle pane) {
    for (int i = 0; i < PANES.size(); i++) {
      ScreenRectangle other = PANES.get(i);
      int left = Math.min(pane.left(), other.left());
      int top = Math.min(pane.top(), other.top());
      int width = Math.max(pane.right(), other.right()) - left;
      int height = Math.max(pane.bottom(), other.bottom()) - top;
      if (width * height <= pane.width() * pane.height() + other.width() * other.height()) {
        PANES.remove(i);
        addPane(new ScreenRectangle(left, top, width, height));
        return;
      }
    }
    PANES.add(pane);
  }

  /** The blurred picture, as big as an eighth of the window. */
  static GpuTextureView behind() {
    int width = Math.max(1, Minecraft.getInstance().getWindow().getWidth() / 4);
    int height = Math.max(1, Minecraft.getInstance().getWindow().getHeight() / 4);
    quarter = sized(quarter, "Thorium glass 1/4", width, height);
    eighth = sized(eighth, "Thorium glass 1/8", Math.max(1, width / 2), Math.max(1, height / 2));
    return eighth.getColorTextureView();
  }

  private static RenderTarget sized(
      @Nullable RenderTarget target, String name, int width, int height) {
    if (target == null) {
      return new TextureTarget(name, width, height, GpuFormat.RGBA8_UNORM, null);
    }
    if (target.width != width || target.height != height) {
      target.resize(width, height);
    }
    return target;
  }

  /**
   * Blurs the finished world behind this frame's glass; called just before the interface is drawn.
   */
  public static void blur() {
    if (PANES.isEmpty() || quarter == null || eighth == null) {
      return;
    }
    shrink(Minecraft.getInstance().gameRenderer.mainRenderTarget(), quarter);
    shrink(quarter, eighth);
    PANES.clear();
  }

  private static int scaled(int at, float part, int size) {
    return Math.clamp((int) (at * part), 0, size);
  }

  private static void shrink(RenderTarget from, RenderTarget to) {
    int guiScale = Minecraft.getInstance().getWindow().getGuiScale();
    float part = to.width / (float) Minecraft.getInstance().getWindow().getWidth();
    try (RenderPass pass =
        RenderSystem.getDevice()
            .createCommandEncoder()
            .createRenderPass(
                () -> "Thorium glass", RenderPassLayouts.COLOR_ONLY, to.getColorTextureView())) {
      pass.setPipeline(RenderSystem.getCompiledPipeline(SHRINK, pass.activeSubpass()));
      pass.setUniform(
          "Sampler0",
          from.getColorTextureView(),
          RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
      for (ScreenRectangle pane : PANES) {
        int left = scaled(pane.left() * guiScale - REACH, part, to.width);
        int right = scaled(pane.right() * guiScale + REACH, part, to.width - 1) + 1;
        int top = scaled(pane.top() * guiScale - REACH, part, to.height);
        int bottom = scaled(pane.bottom() * guiScale + REACH, part, to.height - 1) + 1;
        if (right > left && bottom > top) {
          pass.enableScissor(left, to.height - bottom, right - left, bottom - top);
          pass.draw(3, 1, 0, 0);
        }
      }
    }
  }
}
