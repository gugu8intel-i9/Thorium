package dev.thorium.mixin.boot;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.DSL.TypeReference;
import dev.thorium.boot.ClassesAhead;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.main.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Main.class)
class MainMixin {
  @Inject(method = "main", at = @At("HEAD"))
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static void thoriumBegin(CallbackInfo unusedCi) {
    ClassesAhead.begin();
  }

  @WrapOperation(
      method = "main",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/util/datafix/DataFixers;optimize(Ljava/util/Set;)"
                      + "Ljava/util/concurrent/CompletableFuture;"))
  @SuppressWarnings("unused") // Mixin calls it, and wants it private.
  private static CompletableFuture<?> thoriumLater(
      Set<TypeReference> unusedTypes, Operation<CompletableFuture<?>> unusedOriginal) {
    return CompletableFuture.completedFuture(null);
  }
}
