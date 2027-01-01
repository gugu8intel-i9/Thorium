package dev.thorium.mixin.cache;

import com.mojang.blaze3d.audio.Listener;
import dev.thorium.cache.AssetCaches;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngine.PlayResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({SoundEngine.class})
abstract class SoundEngineMixin {
  /** More of the same sound in one tick only get louder. */
  @Unique private static final int THORIUM_MOST_ALIKE = 6;

  @Shadow @Final private Listener listener;

  @Unique private final Object2IntMap<Object> thoriumPlayedThisTick = new Object2IntOpenHashMap<>();

  @Unique private long thoriumTick = -1L;

  @Inject(
      method = {"play"},
      at = {
        @At(
            value = "INVOKE",
            target =
                "Lnet/minecraft/client/resources/sounds/SoundInstance;getSource()"
                    + "Lnet/minecraft/sounds/SoundSource;")
      },
      cancellable = true)
  void thoriumSkipInaudible(SoundInstance instance, CallbackInfoReturnable<PlayResult> cir) {
    Sound sound = instance.getSound();
    if (sound != null
        && AssetCaches.soundsEnabled()
        && thoriumStaysPut(instance, sound)
        && instance.getAttenuation() == Attenuation.LINEAR
        && (this.thoriumOutOfRange(instance, sound) || this.thoriumOneTooMany(sound))) {
      cir.setReturnValue(PlayResult.NOT_STARTED);
    }
  }

  /** Long, looping and moving sounds can come within earshot after they start. */
  @Unique
  private static boolean thoriumStaysPut(SoundInstance instance, Sound sound) {
    return !instance.isRelative()
        && !instance.isLooping()
        && !sound.shouldStream()
        && !(instance instanceof TickableSoundInstance);
  }

  @Unique
  private boolean thoriumOutOfRange(SoundInstance instance, Sound sound) {
    Vec3 ear = this.listener.getTransform().position();
    double range = sound.getAttenuationDistance(instance.getVolume()) + 1.0;
    return ear.distanceToSqr(instance.getX(), instance.getY(), instance.getZ()) > range * range;
  }

  @Unique
  private boolean thoriumOneTooMany(Sound sound) {
    long tick =
        Minecraft.getInstance().level == null ? 0L : Minecraft.getInstance().level.getGameTime();
    if (tick != this.thoriumTick) {
      this.thoriumTick = tick;
      this.thoriumPlayedThisTick.clear();
    }
    return this.thoriumPlayedThisTick.mergeInt(sound.getLocation(), 1, Integer::sum)
        > THORIUM_MOST_ALIKE;
  }
}
