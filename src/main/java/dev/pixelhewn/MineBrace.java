package dev.pixelhewn;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class MineBrace extends Block {
   private static final VoxelShape FRAME = Shapes.or(
      box(5.0, 0.0, 5.0, 11.0, 2.0, 11.0),
      new VoxelShape[]{box(6.0, 2.0, 6.0, 10.0, 13.0, 10.0), box(2.0, 13.0, 5.0, 14.0, 16.0, 11.0), box(5.0, 13.0, 2.0, 11.0, 16.0, 14.0)}
   );

   MineBrace(Properties properties) {
      super(properties);
   }

   public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
      return FRAME;
   }

   static boolean anchored(BlockGetter level, BlockPos brace) {
      BlockPos foot = brace.below();
      if (!(level.getBlockEntity(foot) instanceof CarvedBlock.Data data)) {
         return level.getBlockState(foot).isFaceSturdy(level, foot, Direction.UP);
      } else {
         int support = 0;

         for (int z = 5; z < 11; z++) {
            for (int x = 5; x < 11; x++) {
               if (data.grid.solid(x, 15, z)) {
                  support++;
               }
            }
         }

         return support >= 23;
      }
   }
}
