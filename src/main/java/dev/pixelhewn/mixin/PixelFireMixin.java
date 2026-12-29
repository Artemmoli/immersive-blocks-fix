package dev.pixelhewn.mixin;

import dev.pixelhewn.VoxelFire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({FireBlock.class})
abstract class PixelFireMixin {
   @Inject(
      method = {"tryCatchFire"},
      at = {@At("HEAD")},
      cancellable = true,
      remap = false
   )
   private void pixelhewn$burnPixels(Level level, BlockPos pos, int chance, RandomSource random, int age, Direction face, CallbackInfo callback) {
      if (level instanceof ServerLevel server && VoxelFire.contact(server, pos, face)) {
         callback.cancel();
      }
   }
}
