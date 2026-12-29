package dev.pixelhewn.mixin;

import dev.pixelhewn.VoxelBlast;
import net.minecraft.world.level.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Explosion.class})
abstract class VoxelExplosionMixin {
   @Inject(
      method = {"finalizeExplosion(Z)V"},
      at = {@At("HEAD")}
   )
   private void pixelhewn$carve(boolean particles, CallbackInfo callback) {
      VoxelBlast.finish((Explosion)(Object)this);
   }
}
