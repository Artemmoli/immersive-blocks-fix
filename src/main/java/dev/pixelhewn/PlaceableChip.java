package dev.pixelhewn;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

class PlaceableChip extends Item {
   PlaceableChip(Properties properties) {
      super(properties);
   }

   public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flags) {
      tooltip.add(Component.translatable("tooltip.pixelhewn.place_chip").withStyle(ChatFormatting.GRAY));
   }

   public InteractionResult useOn(UseOnContext context) {
      ItemStack stack = context.getItemInHand();
      if (context.getPlayer() != null && !context.getPlayer().isSpectator() && !stack.isEmpty()) {
         MaterialChipItem.Contents contents = MaterialChipItem.contents(stack);
         if (contents == null && !stack.is((Item)Pixelhewn.SPLINTER.get()) && !stack.is((Item)Pixelhewn.STONE_SHARD.get())) {
            return InteractionResult.PASS;
         } else if (context.getLevel() instanceof ServerLevel level) {
            if (context.getPlayer() instanceof ServerPlayer player) {
               Direction var22 = context.getClickedFace();
               Vec3 hit = context.getClickLocation();
               BlockPos destination = BlockPos.containing(hit.add(Vec3.atLowerCornerOf(var22.getNormal()).scale(0.025)));
               if (level.getWorldBorder().isWithinBounds(destination)
                  && level.isLoaded(destination)
                  && level.mayInteract(player, destination)
                  && player.mayUseItemAt(destination, var22, stack)) {
                  int amount = Math.min(stack.getCount(), player.isShiftKeyDown() ? 8 : 1);
                  int pixels = contents != null ? contents.pixels() : (stack.is((Item)Pixelhewn.SPLINTER.get()) ? 4 : 18);
                  VoxelGrid grid = pattern(level.random, Mth.clamp(pixels * amount, 4, 640));
                  BlockState state = contents != null
                     ? contents.source().defaultBlockState()
                     : (stack.is((Item)Pixelhewn.SPLINTER.get()) ? Blocks.OAK_LOG.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState());
                  AABB shape = grid.shape().bounds();
                  Vec3 outward = Vec3.atLowerCornerOf(var22.getNormal());
                  Vec3 point = hit.add(outward.scale(var22.getAxis().isHorizontal() ? 0.24 : 0.018));
                  Vec3 origin = point.subtract(shape.getCenter().x, shape.minY, shape.getCenter().z);

                  for (int lift = 0; lift <= 5; lift++) {
                     Vec3 anchor = origin.add(0.0, (double)lift / 16.0, 0.0);
                     AABB space = shape.move(anchor).deflate(0.001);
                     if (!level.getBlockCollisions(null, space).iterator().hasNext() && level.getEntitiesOfClass(MaterialPiece.class, space, MaterialPiece::solidPiece).isEmpty()) {
                        MaterialPiece piece = MaterialPiece.spawnTracked(level, state, grid, anchor, Vec3.ZERO, stack.copyWithCount(amount), true);
                        if (piece == null) {
                           return InteractionResult.FAIL;
                        }

                        piece.placed();
                        if (!player.isCreative()) {
                           stack.shrink(amount);
                        }

                        level.playSound(
                           null,
                           destination,
                           state.getSoundType(level, destination, player).getPlaceSound(),
                           SoundSource.BLOCKS,
                           0.49F,
                           0.83F + level.random.nextFloat() * 0.24F
                        );
                        level.sendParticles(
                           new BlockParticleOption(ParticleTypes.BLOCK, state),
                           point.x,
                           point.y,
                           point.z,
                           4 + amount,
                           0.11,
                           0.045,
                           0.11,
                           0.052
                        );
                        return InteractionResult.CONSUME;
                     }
                  }

                  return InteractionResult.FAIL;
               } else {
                  return InteractionResult.FAIL;
               }
            } else {
               return InteractionResult.PASS;
            }
         } else {
            return InteractionResult.SUCCESS;
         }
      } else {
         return InteractionResult.PASS;
      }
   }

   static VoxelGrid pattern(RandomSource random, int pixels) {
      CutPattern profile = CutPattern.roll(random, null);
      int size = Mth.clamp(Mth.ceil(Math.cbrt((double)pixels) * 1.46), 3, 14);
      int height = profile == CutPattern.LINE ? Math.max(2, size / 2) : size;
      int depth = Mth.clamp(Mth.ceil((double)pixels / (double)(size * height) * 2.75), 1, 10);
      VoxelGrid.Stroke brush = new VoxelGrid.Stroke(8 - size / 2, 8 - height / 2, 0, size, height, VoxelGrid.Blade.from(profile));
      BitSet preferred = new VoxelGrid(new long[0]).cut(brush, Direction.DOWN, depth);
      BitSet cells = new BitSet(4096);
      BitSet looked = new BitSet(4096);
      ArrayList<Integer> frontier = new ArrayList<>();
      int initial = preferred.nextSetBit(0);
      if (initial < 0) {
         initial = VoxelGrid.index(Direction.DOWN, 0, 8, 8);
      }

      frontier.add(initial);
      looked.set(initial);

      for (int n = 0; n < pixels && !frontier.isEmpty(); n++) {
         int index = random.nextInt(frontier.size());

         for (int retry = 0; retry < 4 && !preferred.get(frontier.get(index)); retry++) {
            index = random.nextInt(frontier.size());
         }

         int cell = frontier.remove(index);
         cells.set(cell);
         int x = cell % 16;
         int y = cell / 16 % 16;
         int z = cell / 256;
         if (x > 1) {
            reach(frontier, looked, cell - 1);
         }

         if (x < 14) {
            reach(frontier, looked, cell + 1);
         }

         if (z > 1) {
            reach(frontier, looked, cell - 256);
         }

         if (z < 14) {
            reach(frontier, looked, cell + 256);
         }

         if (y > 0) {
            reach(frontier, looked, cell - 16);
         }

         if (y < 9) {
            reach(frontier, looked, cell + 16);
         }
      }

      return VoxelGrid.fromCells(cells);
   }

   private static void reach(ArrayList<Integer> frontier, BitSet seen, int cell) {
      if (!seen.get(cell)) {
         seen.set(cell);
         frontier.add(cell);
      }
   }
}
