package dev.thorium.mixin.entity;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How a kind of model is drawn. */
@Mixin(RenderType.class)
public interface RenderTypeAccess {
  /** The state it is drawn with. */
  @Accessor("nonOitPipeline")
  RenderPipeline thoriumPipeline();

  /** What it was made from; a {@link RenderSetupAccess}. */
  @Accessor("state")
  RenderSetup thoriumSetup();
}
