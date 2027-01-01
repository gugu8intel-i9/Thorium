package dev.thorium.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.thorium.mixin.client.GuiAccess;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

/**
 * Rounded shapes, and glass that shows a blurred picture of the world behind it. The blur is made
 * once a frame, at a fraction of the screen's size, and only where there is glass.
 */
public final class Glass {
  private static final int GLASS = 0;
  private static final int PLAIN_GLASS = 1;
  private static final int CARD = 2;
  private static final int FLAT = 3;
  private static final int RING = 4;
  private static final int THICK_GLASS = 5;

  /** Bits for the kind; above them is how much of a fading pane is hidden, out of 127. */
  private static final int KIND_BITS = 3;

  /** Room around glass for its shadow. */
  private static final int MARGIN = 5;

  /** Pixels around glass and its shadow that its blur reaches. */
  private static final int REACH = 24;

  private static final GuiPipeline PIPELINE = GuiPipeline.of(Glass::shapes);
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

  @Nullable private static ScreenRectangle clip;

  private Glass() {}

  /**
   * Glass shapes only draw inside this until it is set to null. Kept the same as the interface's
   * own clipping, which doesn't reach them.
   */
  public static void clip(@Nullable ScreenRectangle area) {
    clip = area;
  }

  private static RenderPipeline shapes() {
    return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
        .withLocation(ThoriumClient.id("pipeline/glass"))
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withVertexShader(ThoriumClient.id("core/glass"))
        .withFragmentShader(ThoriumClient.id("core/glass"))
        .withVertexBinding(0, DefaultVertexFormat.ENTITY)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .build();
  }

  /** A pane of glass; the tint's opacity says how much of the world it hides. */
  public static void pane(
      GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int tint) {
    pane(g, x, y, width, height, radius, GLASS, tint);
  }

  /** A pane that is fading: 1 shows all of it, 0 nothing. */
  public static void fadingPane(
      GuiGraphicsExtractor g,
      int x,
      int y,
      int width,
      int height,
      int radius,
      int tint,
      float shown) {
    int hidden = Math.round(127.0F * (1.0F - Math.clamp(shown, 0.0F, 1.0F)));
    if (hidden < 127) {
      pane(g, x, y, width, height, radius, GLASS | hidden << KIND_BITS, tint);
    }
  }

  /** Glass with a stronger blur, for something as big as the menu. */
  public static void thickPane(
      GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int tint) {
    pane(g, x, y, width, height, radius, THICK_GLASS, tint);
  }

  private static void pane(
      GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int kind, int tint) {
    if (Profiles.blur()) {
      ScreenRectangle bounds = add(g, x, y, width, height, radius, kind, tint);
      if (bounds != null) {
        addPane(bounds);
      }
    } else {
      // Without the blur, whatever is behind the menu would make its text hard to read.
      int opacity = kind == THICK_GLASS ? Math.max(tint >>> 24, 0xEC) : tint >>> 24;
      add(
          g,
          x,
          y,
          width,
          height,
          radius,
          kind == THICK_GLASS ? PLAIN_GLASS : kind | PLAIN_GLASS,
          opacity << 24 | (tint & 0xFFFFFF));
    }
  }

  /** Panes that share enough ground are blurred as one. */
  private static void addPane(ScreenRectangle pane) {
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

  /** A see-through shape with a lit edge, for use on top of glass. */
  public static void card(
      GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int colour) {
    add(g, x, y, width, height, radius, CARD, colour);
  }

  public static void flat(
      GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int colour) {
    add(g, x, y, width, height, radius, FLAT, colour);
  }

  /** Only the outline, one unit thick. */
  public static void ring(
      GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int colour) {
    add(g, x, y, width, height, radius, RING, colour);
  }

  @Nullable
  private static ScreenRectangle add(
      GuiGraphicsExtractor g,
      int x,
      int y,
      int width,
      int height,
      int radius,
      int kind,
      int colour) {
    Matrix3x2f pose = new Matrix3x2f(g.pose());
    int shape = kind & (1 << KIND_BITS) - 1;
    int margin = shape <= PLAIN_GLASS || shape == THICK_GLASS ? MARGIN : 0;
    ScreenRectangle bounds =
        new ScreenRectangle(x - margin, y - margin, width + 2 * margin, height + 2 * margin)
            .transformMaxBounds(pose);
    if (clip != null) {
      bounds = clip.intersection(bounds);
    }
    if (bounds != null) {
      int round = Math.min(radius, Math.min(width, height) / 2);
      TextureSetup behind =
          TextureSetup.singleTexture(
              behind(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
      ((GuiAccess) g)
          .thoriumState()
          .addGuiElement(
              new Shape(
                  pose, x, y, width, height, round, kind, margin, colour, behind, clip, bounds));
    }
    return bounds;
  }

  private static GpuTextureView behind() {
    Window window = Minecraft.getInstance().getWindow();
    int width = Math.max(1, window.getWidth() / 4);
    int height = Math.max(1, window.getHeight() / 4);
    if (quarter == null) {
      quarter = new TextureTarget("Thorium glass 1/4", width, height, GpuFormat.RGBA8_UNORM, null);
      eighth =
          new TextureTarget(
              "Thorium glass 1/8",
              Math.max(1, width / 2),
              Math.max(1, height / 2),
              GpuFormat.RGBA8_UNORM,
              null);
    } else if (quarter.width != width || quarter.height != height) {
      quarter.resize(width, height);
      eighth.resize(Math.max(1, width / 2), Math.max(1, height / 2));
    }
    return eighth.getColorTextureView();
  }

  /**
   * Blurs the finished world behind this frame's glass; called just before the interface is drawn.
   */
  public static void blur() {
    if (PANES.isEmpty() || quarter == null || eighth == null) {
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    shrink(mc.gameRenderer.mainRenderTarget(), quarter, mc);
    shrink(quarter, eighth, mc);
    PANES.clear();
  }

  private static void shrink(RenderTarget from, RenderTarget to, Minecraft mc) {
    int guiScale = mc.getWindow().getGuiScale();
    float part = to.width / (float) mc.getWindow().getWidth();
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
        int left = Math.clamp((int) ((pane.left() * guiScale - REACH) * part), 0, to.width);
        int right = Math.clamp((int) ((pane.right() * guiScale + REACH) * part) + 1, 0, to.width);
        int top = Math.clamp((int) ((pane.top() * guiScale - REACH) * part), 0, to.height);
        int bottom =
            Math.clamp((int) ((pane.bottom() * guiScale + REACH) * part) + 1, 0, to.height);
        if (right > left && bottom > top) {
          pass.enableScissor(left, to.height - bottom, right - left, bottom - top);
          pass.draw(3, 1, 0, 0);
        }
      }
    }
  }

  private record Shape(
      Matrix3x2fc pose,
      int x,
      int y,
      int width,
      int height,
      int radius,
      int kind,
      int margin,
      int colour,
      TextureSetup textureSetup,
      @Nullable ScreenRectangle scissorArea,
      ScreenRectangle bounds)
      implements GuiElementRenderState {
    @Override
    public GuiPipeline pipeline() {
      return PIPELINE;
    }

    @Override
    public void buildVertices(VertexConsumer out) {
      float across = this.width * 0.5F + this.margin;
      float down = this.height * 0.5F + this.margin;
      this.corner(out, -across, -down);
      this.corner(out, -across, down);
      this.corner(out, across, down);
      this.corner(out, across, -down);
    }

    private void corner(VertexConsumer out, float dx, float dy) {
      out.addVertexWith2DPose(
              this.pose, this.x + this.width * 0.5F + dx, this.y + this.height * 0.5F + dy)
          .setColor(this.colour)
          .setUv(dx, dy)
          .setUv1(this.width, this.height)
          .setUv2(this.radius, this.kind)
          .setNormal(0.0F, 0.0F, 1.0F);
    }
  }
}
