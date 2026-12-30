package dev.pixelhewn;

import java.util.BitSet;
import java.util.Comparator;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class MiningChips {
   static ItemStack fullBlock(
      ServerLevel level, ServerPlayer player, BlockState state, int originalCells, boolean harvest, BlockPos pos
   ) {
      return shareReward(level, player, state, originalCells, harvest, pos, CarvedBlock.Layer.FULL_SHARE);
   }

   static ItemStack shareReward(
      ServerLevel level, ServerPlayer player, BlockState state, int originalCells, boolean harvest, BlockPos pos, int share
   ) {
      if (share <= 0) {
         return ItemStack.EMPTY;
      }

      Block source = state.getBlock();
      ItemStack material;
      int batch;
      int resultCount;
      if (!harvest) {
         material = new ItemStack(Items.GRAVEL);
         batch = 256;
         resultCount = 1;
      } else if (state.is(BlockTags.LOGS)) {
         material = new ItemStack((ItemLike)Pixelhewn.SPLINTER.get());
         batch = 4;
         resultCount = 8;
      } else if (state.is(Blocks.STONE) || state.is(Blocks.COBBLESTONE)) {
         material = new ItemStack((ItemLike)Pixelhewn.STONE_SHARD.get());
         batch = 18;
         resultCount = 4;
      } else {
         material = new ItemStack(source.asItem());
         batch = Mth.clamp(originalCells / 16, 16, 128);
         boolean useLoot = state.is(net.minecraftforge.common.Tags.Blocks.ORES)
            || material.isEmpty()
            || state.is(BlockTags.LEAVES)
            || state.is(Blocks.CLAY)
            || state.is(Blocks.GLOWSTONE);
         if (useLoot && !state.hasBlockEntity() && level != null) {
            Optional<ItemStack> found = Block.getDrops(
                     state, level, pos, null, player, player == null ? ItemStack.EMPTY : player.getMainHandItem()
                  )
               .stream()
               .filter(stack -> !stack.isEmpty())
               .max(Comparator.comparingInt(ItemStack::getCount));
            if (found.isPresent()) {
               material = found.get().copy();
            }

            if (state.is(net.minecraftforge.common.Tags.Blocks.ORES)) {
               if (material.is(Items.GOLD_NUGGET) || material.is(Items.REDSTONE) || material.is(Items.LAPIS_LAZULI)) {
                  batch = 1024;
               } else if (material.is(Items.RAW_COPPER)) {
                  batch = 2048;
               } else {
                  batch = 4096;
               }
            }
         }

         if (material.isEmpty()) {
            material = new ItemStack(Items.GRAVEL);
         }

         resultCount = Mth.clamp(material.getCount(), 1, Math.max(1, 36864 / Math.max(1, batch)));
      }

      batch = Mth.clamp(batch, 1, 4096);
      batch = Math.min(4096, (batch + 3) & ~3);
      long basePixels = (long)batch * (long)resultCount;
      long fullShare = CarvedBlock.Layer.FULL_SHARE;
      // A full block is represented by four recoverable chip items. Each chip
      // carries one quarter of the block's material, so recovery still yields
      // exactly the original one-block value while ordinary blocks no longer
      // appear as one immediately craftable fragment.
      long scaledPerChip = (basePixels * (long)Math.max(0, share)) / (fullShare * 4L);
      int pixelsPerChip = (int)Math.min(36864L, scaledPerChip);
      if (pixelsPerChip <= 0) {
         return ItemStack.EMPTY;
      }

      ItemStack reward = MaterialChipItem.chip(source, material, pixelsPerChip, batch);
      reward.setCount(4);
      return reward;
   }

   static void dropMinedReward(ServerLevel level, BlockPos pos, ItemStack reward) {
      // Mining completion drops real items immediately. Physical falling
      // debris remains handled separately by the physics and blast paths.
      if (!reward.isEmpty()) {
         Block.popResource(level, pos, reward);
      }
   }

   static void spawnReward(
      ServerLevel level,
      ServerPlayer player,
      BlockState state,
      BitSet cells,
      Vec3 source,
      Direction face,
      ItemStack reward
   ) {
      if (reward.isEmpty()) {
         return;
      }

      VoxelGrid chip = cells == null || cells.isEmpty()
         ? PlaceableChip.pattern(level.random, 32)
         : VoxelGrid.fromCells(cells);
      if (chip.count() < 24) {
         chip = PlaceableChip.pattern(level.random, 32);
      }

      MiningMaterial kind = MiningMaterial.of(state, level, BlockPos.containing(source));
      emit(level, player, state, chip, source, face, reward.copy(), kind, 0.0);
   }

   static boolean blastDebris(
      ServerLevel level,
      ServerPlayer player,
      BlockState state,
      BitSet cells,
      int sourceSize,
      int share,
      Vec3 source,
      Vec3 away,
      double radius,
      boolean harvest
   ) {
      ItemStack reward = shareReward(level, player, state, sourceSize, harvest, BlockPos.containing(source), share);
      if (reward.isEmpty()) {
         return false;
      }

      VoxelGrid shape = VoxelGrid.fromCells(cells);
      Vec3 direction = away.lengthSqr() < 0.01 ? new Vec3(0.17, 1.0, -0.19).normalize() : away.normalize();
      Vec3 openSpace = source.subtract(direction.scale(0.62)).add(0.0, 0.23, 0.0);
      Vec3 anchor = findLandingArea(level, null, shape, openSpace, direction);
      if (anchor == null) {
         Block.popResource(level, BlockPos.containing(source), reward);
         return true;
      } else {
         Vec3 launch = direction.scale(Math.min(0.53, 0.24 + radius * 0.055))
            .add((level.random.nextDouble() - 0.5) * 0.21, 0.29 + level.random.nextDouble() * 0.22, (level.random.nextDouble() - 0.5) * 0.21);
         boolean spawned = MaterialPiece.spawn(level, state, shape, anchor, launch, reward, true);
         if (!spawned) {
            Block.popResource(level, BlockPos.containing(source), reward);
         }

         return true;
      }
   }

   private static MaterialPiece emit(
      ServerLevel level,
      ServerPlayer player,
      BlockState state,
      VoxelGrid chip,
      Vec3 source,
      Direction face,
      ItemStack reward,
      MiningMaterial kind,
      double scatter
   ) {
      AABB cut = chip.shape().bounds();
      Axis axis = face.getAxis();
      Vec3 outward = Vec3.atLowerCornerOf(face.getNormal());
      double clearance = face.getAxisDirection() == AxisDirection.POSITIVE ? 1.0 - cut.min(axis) + 0.025 : cut.max(axis) + 0.025;
      Vec3 velocity = outward.scale(kind.kick).add(0.0, face == Direction.DOWN ? -0.04 : 0.07, 0.0);
      if (scatter != 0.0) {
         Vec3 lateral = face.getAxis() == Axis.X ? new Vec3(0.0, 0.0, scatter) : new Vec3(scatter, 0.0, 0.0);
         velocity = velocity.add(lateral).add(0.0, 0.025, 0.0);
      }

      if (axis == Axis.Y && player != null) {
         Vec3 sweep = new Vec3(player.getLookAngle().x, 0.0, player.getLookAngle().z).normalize();
         velocity = velocity.add(sweep.scale(0.08));
      }

      Vec3 origin = findLandingArea(level, player, chip, source.add(outward.scale(clearance)), outward);
      if (origin == null) {
         Block.popResource(level, BlockPos.containing(source), reward);
         return null;
      } else {
         MaterialPiece piece = MaterialPiece.spawnTracked(level, state, chip, origin, velocity, reward, true);
         if (piece == null) {
            Block.popResource(level, BlockPos.containing(source), reward);
         }

         return piece;
      }
   }

   private static Vec3 findLandingArea(ServerLevel level, ServerPlayer player, VoxelGrid chip, Vec3 point, Vec3 outward) {
      if (freeAt(level, chip, point)) {
         return point;
      } else {
         AABB cut = chip.shape().bounds();
         Vec3 side = Math.abs(outward.x) > 0.5 ? new Vec3(0.0, 0.0, 1.0) : new Vec3(1.0, 0.0, 0.0);
         double lateralSpace = Math.max(cut.getXsize(), cut.getZsize()) + 0.045;
         double headroom = cut.getYsize() + 0.045;

         for (int height = 0; height < 5; height++) {
            Vec3 row = point.add(0.0, (double)height * headroom, 0.0);
            if (freeAt(level, chip, row)) {
               return row;
            }

            for (int sideIndex = 1; sideIndex <= 2; sideIndex++) {
               Vec3 offset = side.scale((double)sideIndex * lateralSpace);
               Vec3 left = row.add(offset);
               Vec3 right = row.subtract(offset);
               if (freeAt(level, chip, left)) {
                  return left;
               }

               if (freeAt(level, chip, right)) {
                  return right;
               }
            }
         }

         if (player == null) {
            return null;
         } else {
            Vec3 near = player.position().add(0.0, 0.5, 0.0).subtract(player.getLookAngle().scale(0.45)).subtract(cut.getCenter());

            for (int shift = 0; shift < 4; shift++) {
               Vec3 candidate = near.add(0.0, (double)shift * headroom, 0.0);
               if (freeAt(level, chip, candidate)) {
                  return candidate;
               }
            }

            return null;
         }
      }
   }

   private static boolean freeAt(ServerLevel level, VoxelGrid grid, Vec3 origin) {
      AABB bounds = grid.shape().bounds().move(origin).deflate(0.001);
      return level.isLoaded(BlockPos.containing(bounds.getCenter()))
         && !level.getBlockCollisions(null, bounds).iterator().hasNext()
         && level.getEntitiesOfClass(MaterialPiece.class, bounds, MaterialPiece::solidPiece).isEmpty();
   }
}
