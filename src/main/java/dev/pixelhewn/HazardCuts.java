package dev.pixelhewn;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

final class HazardCuts {
   private static final int FLAGS = 50;

   static List<CarvedBlock.Layer> at(ServerLevel level, BlockPos pos, BlockState state) {
      if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data) {
         return data.layers();
      } else if (!eligible(level, pos, state)) {
         return List.of();
      } else {
         VoxelGrid grid = Mining.initialGrid(state, level, pos);
         return grid.count() == 0 ? List.of() : List.of(new CarvedBlock.Layer(state, grid, grid.count()));
      }
   }

   static boolean eligible(ServerLevel level, BlockPos pos, BlockState state) {
      return !state.isAir()
         && !state.is(Mining.NO_EXCAVATION)
         && state.getDestroySpeed(level, pos) >= 0.0F
         && (state.is((Block)Pixelhewn.CARVED.get()) || Mining.carveModel(state, level, pos));
   }

   static boolean apply(ServerLevel level, BlockPos pos, BlockState previous, List<CarvedBlock.Layer> remaining) {
      if (level.getBlockState(pos) != previous) {
         return false;
      }

      ArrayList<CarvedBlock.Layer> kept = new ArrayList<>();
      for (CarvedBlock.Layer layer : remaining) {
         if (!VoxelGrid.spent(layer.grid(), layer.progressSize())) {
            kept.add(layer);
         }
      }

      if (kept.isEmpty()) {
         if (!level.setBlock(pos, Blocks.AIR.defaultBlockState(), 50)) {
            return false;
         } else {
            ExcavationData.get(level).markPlaced(pos, false);
            level.updateNeighborsAt(pos, previous.getBlock());
            return true;
         }
      } else if (!previous.is((Block)Pixelhewn.CARVED.get()) && !level.setBlock(pos, ((Block)Pixelhewn.CARVED.get()).defaultBlockState(), 50)) {
         return false;
      } else if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data) {
         data.setLayers(kept);
         return true;
      } else {
         return false;
      }
   }
}
