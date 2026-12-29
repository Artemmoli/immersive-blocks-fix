package dev.pixelhewn;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

enum MiningMaterial {
   TIMBER(0.11, 0.25, 0.55, 0, 0, 0.8F, 0, 15247715),
   LOOSE(0.092, 0.12, 0.43, 1, 1, 1.16F, 0, 14599830),
   BRITTLE(0.17, 0.42, 0.6, 0, 1, 1.22F, 0, 11790050),
   DENSE(0.13, 0.34, 0.59, 0, 0, 0.88F, 10, 14865337),
   SOFT(0.1, 0.18, 0.48, 0, 0, 0.96F, 0, 12233099);

   final double kick;
   final double bounce;
   final double friction;
   final int width;
   final int depth;
   final float pitch;
   final int jamChance;
   final int flash;

   private MiningMaterial(double kick, double bounce, double friction, int width, int depth, float pitch, int jamChance, int flash) {
      this.kick = kick;
      this.bounce = bounce;
      this.friction = friction;
      this.width = width;
      this.depth = depth;
      this.pitch = pitch;
      this.jamChance = jamChance;
      this.flash = flash;
   }

   static MiningMaterial of(BlockState state, LevelReader level, BlockPos pos) {
      SoundType sound = state.getSoundType(level, pos, null);
      if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_FENCES) || sound == SoundType.WOOD) {
         return TIMBER;
      } else if (state.getBlock() instanceof FallingBlock
         || sound == SoundType.SAND
         || sound == SoundType.GRAVEL
         || sound == SoundType.SNOW
         || sound == SoundType.POWDER_SNOW) {
         return LOOSE;
      } else if (sound == SoundType.GLASS
         || sound == SoundType.AMETHYST
         || sound == SoundType.AMETHYST_CLUSTER
         || state.is(BlockTags.ICE)
         || sound == SoundType.CALCITE) {
         return BRITTLE;
      } else {
         return !state.is(BlockTags.MINEABLE_WITH_PICKAXE) && sound != SoundType.STONE && sound != SoundType.METAL ? SOFT : DENSE;
      }
   }
}
