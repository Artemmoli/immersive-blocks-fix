package dev.pixelhewn;

import java.util.BitSet;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

final class FenceCuts {
   private static final Map<Direction, BooleanProperty> CONNECTIONS = Map.of(
      Direction.NORTH,
      CrossCollisionBlock.NORTH,
      Direction.SOUTH,
      CrossCollisionBlock.SOUTH,
      Direction.WEST,
      CrossCollisionBlock.WEST,
      Direction.EAST,
      CrossCollisionBlock.EAST
   );

   static boolean isFence(BlockState state) {
      return state.getBlock() instanceof FenceBlock && state.getFluidState().isEmpty();
   }

   static VoxelGrid shape(BlockState state) {
      BitSet cells = new BitSet(4096);
      VoxelGrid.fill(cells, 6, 0, 6, 10, 16, 10);
      CONNECTIONS.forEach((direction, property) -> {
         if (state.hasProperty(property) && (Boolean)state.getValue(property)) {
            int x = direction == Direction.WEST ? 0 : (direction == Direction.EAST ? 10 : 7);
            int z = direction == Direction.NORTH ? 0 : (direction == Direction.SOUTH ? 10 : 7);
            int endX = direction == Direction.EAST ? 16 : (direction == Direction.WEST ? 6 : 9);
            int endZ = direction == Direction.SOUTH ? 16 : (direction == Direction.NORTH ? 6 : 9);
            if (direction == Direction.WEST) {
               endX++;
            }

            if (direction == Direction.NORTH) {
               endZ++;
            }

            if (direction == Direction.EAST) {
               x--;
            }

            if (direction == Direction.SOUTH) {
               z--;
            }

            VoxelGrid.fill(cells, x, 6, z, endX, 9, endZ);
            VoxelGrid.fill(cells, x, 12, z, endX, 15, endZ);
         }
      });
      return VoxelGrid.fromCells(cells);
   }

   static void detachUnsupported(VoxelGrid grid) {
      if (grid.count() != 0) {
         for (BitSet part : grid.components()) {
            if (!VoxelGrid.touchesBottom(part)) {
               grid.detach(part);
            }
         }
      }
   }
}
