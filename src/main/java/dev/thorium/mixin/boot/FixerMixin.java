package dev.thorium.mixin.boot;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.DataFixer;
import dev.thorium.boot.LateDataFixer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
class FixerMixin {
  @WrapOperation(
      method = "<init>",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/util/datafix/DataFixers;getDataFixer()"
                      + "Lcom/mojang/datafixers/DataFixer;"))
  DataFixer thoriumLateFixer(Operation<DataFixer> unusedOriginal) {
    return new LateDataFixer();
  }
}
