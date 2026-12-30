package dev.pixelhewn;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;

final class MiningTargets {
   private static final TagKey<Block> CROPS = TagKey.create(Registries.BLOCK, new ResourceLocation("minecraft", "crops"));

   private MiningTargets() {
   }

   static boolean normalBreak(BlockState state, BlockGetter level, BlockPos pos) {
      // Carved blocks have a block entity too and must remain excavatable.
      Block block = state.getBlock();
      if (block instanceof CarvedBlock) {
         return false;
      }

      // Containers and machines retain their own drops and interactions.
      // Plants, torches and other non-colliding objects use vanilla mining.
      return state.hasBlockEntity()
         || Botany.sculpted(state)
         || block instanceof TorchBlock
         || smallObject(state.getCollisionShape(level, pos))
         || state.is(CROPS)
         || block instanceof CropBlock
         || block instanceof StemBlock
         || block instanceof AttachedStemBlock
         || block instanceof SweetBerryBushBlock
         || block instanceof NetherWartBlock
         || block instanceof CocoaBlock
         || block instanceof PitcherCropBlock
         || block instanceof DoublePlantBlock
         || block instanceof DoorBlock
         || block instanceof BedBlock;
   }

   private static boolean smallObject(VoxelShape collision) {
      if (collision.isEmpty()) {
         return true;
      }

      AABB bounds = collision.bounds();
      // Thin ground decorations and compact objects also use normal breaking.
      return bounds.getYsize() <= 0.1875
         || bounds.getXsize() <= 0.875 && bounds.getZsize() <= 0.875 && bounds.getYsize() <= 1.0;
   }
}
