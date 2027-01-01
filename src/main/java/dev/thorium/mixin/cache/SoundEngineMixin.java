package dev.thorium.mixin.cache;

import com.mojang.blaze3d.audio.Listener;
import dev.thorium.cache.AssetCaches;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngine.PlayResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({SoundEngine.class})
public abstract class SoundEngineMixin {
  /** More of the same sound in one tick only get louder. */
  @Unique private static final int THORIUM_MOST_ALIKE = 6;

  @Shadow @Final private Listener listener;

  @Unique
  private final Object2IntOpenHashMap<Object> thoriumPlayedThisTick = new Object2IntOpenHashMap<>();

  @Unique private long thoriumTick = -1L;

  @Inject(
      method = {"play"},
      at = {
        @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/resources/sounds/SoundInstance;isRelative()Z")
      },
      cancellable = true)
  private void thoriumSkipInaudible(
      SoundInstance instance, CallbackInfoReturnable<PlayResult> cir) {
    Sound sound = instance.getSound();
    if (sound != null
        && AssetCaches.soundsEnabled()
        && !instance.isRelative()
        && !instance.isLooping()
        && instance.getAttenuation() == Attenuation.LINEAR
        && (this.thoriumOutOfRange(instance, sound) || this.thoriumOneTooMany(sound))) {
      cir.setReturnValue(PlayResult.NOT_STARTED);
    }
  }

  @Unique
  private boolean thoriumOutOfRange(SoundInstance instance, Sound sound) {
    Vec3 ear = this.listener.getTransform().position();
    double range = Math.max(instance.getVolume(), 1.0F) * sound.getAttenuationDistance() + 1.0;
    return ear.distanceToSqr(instance.getX(), instance.getY(), instance.getZ()) > range * range;
  }

  @Unique
  private boolean thoriumOneTooMany(Sound sound) {
    Level level = Minecraft.getInstance().level;
    long tick = level == null ? 0L : level.getGameTime();
    if (tick != this.thoriumTick) {
      this.thoriumTick = tick;
      this.thoriumPlayedThisTick.clear();
    }
    return this.thoriumPlayedThisTick.addTo(sound.getLocation(), 1) >= THORIUM_MOST_ALIKE;
  }
}
