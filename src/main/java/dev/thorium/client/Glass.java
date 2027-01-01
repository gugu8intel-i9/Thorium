package dev.thorium.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.thorium.mixin.client.GuiAccess;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

/** Rounded shapes, and glass that shows a blurred picture of the world behind it. */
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

  /** How much of the world a big pane hides at least when it isn't blurred. */
  private static final int OPAQUE_ENOUGH = 0xEC;

  private static final int MOST_HIDDEN = 127;
  private static final int OPACITY_SHIFT = 24;
  private static final int RGB = 0xFFFFFF;

  private static final GuiPipeline PIPELINE = GuiPipeline.of(Glass::shapes);

  @Nullable private static ScreenRectangle clip;

  /** How much of everything drawn right now shows, from 0 to 1. */
  private static float shown = 1.0F;

  /** The corners and colour of a pane that fades. */
  record Tint(int radius, int colour) {}

  /** How a shape looks: one of the kinds above, how round its corners are, and its colour. */
  private record Look(int kind, int radius, int colour) {
    int margin() {
      int shape = this.kind & (1 << KIND_BITS) - 1;
      return shape <= PLAIN_GLASS || shape == THICK_GLASS ? MARGIN : 0;
    }

    Look hiding(int hidden) {
      return new Look(this.kind | hidden << KIND_BITS, this.radius, this.colour);
    }

    boolean thick() {
      return (this.kind & (1 << KIND_BITS) - 1) == THICK_GLASS;
    }

    /** Without the blur, whatever is behind the menu would make its text hard to read. */
    Look withoutBlur() {
      if (this.kind != THICK_GLASS) {
        return new Look(this.kind | PLAIN_GLASS, this.radius, this.colour);
      }
      int opacity = Math.max(this.colour >>> OPACITY_SHIFT, OPAQUE_ENOUGH);
      return new Look(PLAIN_GLASS, this.radius, opacity << OPACITY_SHIFT | (this.colour & RGB));
    }
  }

  private Glass() {}

  /**
   * Glass shapes only draw inside this until it is set to null. Kept the same as the interface's
   * own clipping, which doesn't reach them.
   */
  public static void clip(@Nullable ScreenRectangle area) {
    clip = area;
  }

  /** Draws something only partly there; inside another fade, they add up. */
  public static void faded(float part, Runnable drawing) {
    float before = shown;
    shown = before * Math.clamp(part, 0.0F, 1.0F);
    try {
      drawing.run();
    } finally {
      shown = before;
    }
  }

  /** A colour as it looks in the current fade. */
  public static int faded(int colour) {
    return Math.round((colour >>> OPACITY_SHIFT) * shown) << OPACITY_SHIFT | (colour & RGB);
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
  public static void pane(GuiGraphicsExtractor g, Box box, int radius, int tint) {
    glass(g, box, new Look(GLASS, radius, tint));
  }

  /** A pane that is fading: 1 shows all of it, 0 nothing. */
  static void fadingPane(GuiGraphicsExtractor g, Box box, Tint tint, float part) {
    faded(part, () -> pane(g, box, tint.radius, tint.colour));
  }

  /** Glass with a stronger blur, for something as big as the menu. */
  public static void thickPane(GuiGraphicsExtractor g, Box box, int radius, int tint) {
    glass(g, box, new Look(THICK_GLASS, radius, tint));
  }

  private static void glass(GuiGraphicsExtractor g, Box box, Look look) {
    int hidden = Math.round(MOST_HIDDEN * (1.0F - shown));
    if (hidden >= MOST_HIDDEN) {
      return;
    }
    if (!Profiles.blur()) {
      add(g, box, look.withoutBlur().hiding(hidden));
      return;
    }
    ScreenRectangle bounds = add(g, box, look.hiding(hidden));
    if (bounds != null) {
      GlassBlur.addPane(bounds);
    }
  }

  /** A see-through shape with a lit edge, for use on top of glass. */
  public static void card(GuiGraphicsExtractor g, Box box, int radius, int colour) {
    int hidden = Math.round(MOST_HIDDEN * (1.0F - shown));
    add(g, box, new Look(CARD, radius, colour).hiding(hidden));
  }

  /** A plain shape of one colour. */
  public static void flat(GuiGraphicsExtractor g, Box box, int radius, int colour) {
    add(g, box, new Look(FLAT, radius, faded(colour)));
  }

  /** Only the outline, one unit thick. */
  public static void ring(GuiGraphicsExtractor g, Box box, int radius, int colour) {
    add(g, box, new Look(RING, radius, faded(colour)));
  }

  @Nullable
  private static ScreenRectangle add(GuiGraphicsExtractor g, Box box, Look look) {
    Matrix3x2f pose = new Matrix3x2f(g.pose());
    Box room = box.grow(look.margin());
    ScreenRectangle bounds =
        new ScreenRectangle(room.x(), room.y(), room.width(), room.height())
            .transformMaxBounds(pose);
    if (clip != null) {
      bounds = clip.intersection(bounds);
    }
    if (bounds != null && g instanceof GuiAccess access) {
      TextureSetup behind =
          TextureSetup.singleTexture(
              GlassBlur.behind(look.thick()),
              RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
      access.thoriumState().addGuiElement(new Shape(pose, box, look, behind, clip, bounds));
    }
    return bounds;
  }

  private record Shape(
      Matrix3x2fc pose,
      Box box,
      Look look,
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
      float across = this.box.width() * 0.5F + this.look.margin();
      float down = this.box.height() * 0.5F + this.look.margin();
      this.corner(out, -across, -down);
      this.corner(out, -across, down);
      this.corner(out, across, down);
      this.corner(out, across, -down);
    }

    private void corner(VertexConsumer out, float dx, float dy) {
      int width = this.box.width();
      int height = this.box.height();
      int round = Math.min(this.look.radius, Math.min(width, height) / 2);
      out.addVertexWith2DPose(
              this.pose, this.box.x() + width * 0.5F + dx, this.box.y() + height * 0.5F + dy)
          .setColor(this.look.colour)
          .setUv(dx, dy)
          .setUv1(width, height)
          .setUv2(round, this.look.kind)
          .setNormal(0.0F, 0.0F, 1.0F);
    }
  }
}
