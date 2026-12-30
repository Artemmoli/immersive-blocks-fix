package dev.pixelhewn;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class MiningClassificationTest {
   public static void main(String[] args) {
      SharedConstants.tryDetectVersion();
      Bootstrap.bootStrap();
      check(Blocks.TORCH.defaultBlockState(), true, "torch");
      check(Blocks.WALL_TORCH.defaultBlockState(), true, "wall torch");
      check(Blocks.DANDELION.defaultBlockState(), true, "flower");
      check(Blocks.GRASS.defaultBlockState(), true, "grass");
      check(Blocks.CHEST.defaultBlockState(), true, "chest");
      check(Blocks.LANTERN.defaultBlockState(), true, "lantern");
      check(Blocks.DIRT.defaultBlockState(), false, "dirt");
      check(Blocks.COBBLESTONE.defaultBlockState(), false, "cobblestone");
      check(Blocks.OAK_SLAB.defaultBlockState(), false, "slab");
      check(Blocks.OAK_FENCE.defaultBlockState(), false, "fence");
   }

   private static void check(BlockState state, boolean expected, String name) {
      if (MiningTargets.normalBreak(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO) != expected) {
         throw new AssertionError(name);
      }
   }
}
