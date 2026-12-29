package dev.pixelhewn;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Plane;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.level.BlockEvent.EntityMultiPlaceEvent;
import net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
   modid = "pixelhewn"
)
final class StructurePhysics {
   static final TagKey<Block> CAVE_ROCK = TagKey.create(Registries.BLOCK, Pixelhewn.id("cave_rock"));
   private static final Map<ServerLevel, ArrayDeque<StructurePhysics.Rubble>> PENDING = new WeakHashMap<>();
   private static final Map<ServerPlayer, Long> WARNED = new WeakHashMap<>();

   @SubscribeEvent(
      priority = EventPriority.LOWEST
   )
   public static void placed(EntityPlaceEvent event) {
      if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level) {
         ExcavationData var4 = ExcavationData.get(level);
         if (event instanceof EntityMultiPlaceEvent multi) {
            multi.getReplacedBlockSnapshots().forEach(snapshot -> {
               BlockPos pos = snapshot.getPos();
               var4.markPlaced(pos, track(level.getBlockState(pos)));
            });
         } else {
            var4.markPlaced(event.getPos(), track(event.getPlacedBlock()));
         }
      }
   }

   private static boolean track(BlockState state) {
      return state.is(BlockTags.LOGS) || state.is(CAVE_ROCK);
   }

   static void supportChanged(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState original, VoxelGrid grid) {
      ExcavationData data = ExcavationData.get(level);
      if (original.is(BlockTags.LOGS)
         && (Boolean)Pixelhewn.TREES.get()
         && !data.placed(pos)
         && (grid == null || grid.removedCount() >= 170)
         && severed(grid, 24)) {
         topple(level, player, pos, data);
      }

      PixelGravity.changed(level, player, pos);
      if (!(Boolean)Pixelhewn.SETTLING.get()) {
         if (grid == null || grid.removedCount() >= 170) {
            if ((Boolean)Pixelhewn.CAVES.get() && severed(grid, 88)) {
               checkRubble(level, player, pos.above(), 0);

               for (Direction direction : Plane.HORIZONTAL) {
                  checkRubble(level, player, pos.above().relative(direction), 0);
                  checkRubble(level, player, pos.relative(direction), 0);
               }
            }
         }
      }
   }

   private static boolean severed(VoxelGrid grid, int threshold) {
      if (grid == null) {
         return true;
      } else {
         for (int layer = 0; layer < 16; layer++) {
            int supports = 0;

            for (int z = 0; z < 16; z++) {
               for (int x = 0; x < 16; x++) {
                  if (grid.solid(x, layer, z)) {
                     supports++;
                  }
               }
            }

            if (supports <= threshold) {
               return true;
            }
         }

         return false;
      }
   }

   private static void checkRubble(ServerLevel level, ServerPlayer player, BlockPos pos, int chain) {
      if (loaded(level, pos) && loaded(level, pos.below())) {
         BlockState state = level.getBlockState(pos);
         ExcavationData data = ExcavationData.get(level);
         if (state.is(CAVE_ROCK) && !state.hasBlockEntity() && !data.placed(pos) && level.mayInteract(player, pos) && loose(level, pos)) {
            ArrayDeque<StructurePhysics.Rubble> queue = PENDING.computeIfAbsent(level, ignored -> new ArrayDeque<>());
            if (queue.size() < 64
               && !queue.stream().anyMatch(entry -> entry.pos.equals(pos))
               && Mining.permits(level, player, pos, state)
               && level.getBlockState(pos) == state) {
               long fallAt = level.getGameTime() + 12L + (long)level.random.nextInt(9);
               queue.add(new StructurePhysics.Rubble(pos.immutable(), state, player, fallAt, chain));
               warn(level, player, pos);
               level.playSound(null, pos, state.getSoundType(level, pos, player).getHitSound(), SoundSource.BLOCKS, 0.95F, 0.48F);
               level.sendParticles(
                  new BlockParticleOption(ParticleTypes.BLOCK, state),
                  (double)pos.getX() + 0.5,
                  (double)pos.getY() - 0.06,
                  (double)pos.getZ() + 0.5,
                  14,
                  0.31,
                  0.02,
                  0.31,
                  0.045
               );
            }
         }
      }
   }

   static void warn(ServerLevel level, ServerPlayer player, BlockPos pos) {
      long now = level.getGameTime();
      if (player.distanceToSqr((double)pos.getX() + 0.5, (double)pos.getY(), (double)pos.getZ() + 0.5) <= 64.0
         && WARNED.getOrDefault(player, Long.MIN_VALUE) <= now) {
         player.displayClientMessage(Component.translatable("status.pixelhewn.unstable_roof"), true);
         WARNED.put(player, now + 55L);
      }
   }

   private static boolean loose(ServerLevel level, BlockPos pos) {
      BlockState below;
      boolean var10000;
      label50: {
         BlockPos base = pos.below();
         below = level.getBlockState(base);
         if (level.getBlockEntity(base) instanceof CarvedBlock.Data data && data.originalCells == 4096 && severed(data.grid, 88)) {
            var10000 = true;
            break label50;
         }

         var10000 = false;
      }

      boolean cutBase = var10000;
      if (!cutBase && !FallingBlock.isFree(below)) {
         return false;
      } else {
         int anchors = 0;

         for (Direction facing : Plane.HORIZONTAL) {
            BlockPos side = pos.relative(facing);
            if (!loaded(level, side)) {
               return false;
            }

            if (level.getBlockEntity(side) instanceof CarvedBlock.Data carved) {
               if (carved.grid.faceCoverage(facing.getOpposite()) >= 123) {
                  anchors++;
               }
            } else if (level.getBlockState(side).isFaceSturdy(level, side, facing.getOpposite())) {
               anchors++;
            }
         }

         return anchors < 2 && !braced(level, pos);
      }
   }

   static boolean braced(ServerLevel level, BlockPos rock) {
      for (BlockPos pos : BlockPos.betweenClosed(rock.offset(-2, -2, -2), rock.offset(2, -1, 2))) {
         int distance = Math.abs(rock.getX() - pos.getX()) + Math.abs(rock.getZ() - pos.getZ());
         if (distance <= 2 && loaded(level, pos) && level.getBlockState(pos).is((Block)Pixelhewn.BRACE.get()) && MineBrace.anchored(level, pos)) {
            return true;
         }
      }

      return false;
   }

   @SubscribeEvent
   public static void tick(LevelTickEvent event) {
      if (event.phase == Phase.END && event.level instanceof ServerLevel level) {
         ArrayDeque<StructurePhysics.Rubble> queue = PENDING.get(level);
         if (queue != null) {
            List<StructurePhysics.Rubble> due = new ArrayList<>();
            Iterator<StructurePhysics.Rubble> iterator = queue.iterator();

            while (iterator.hasNext() && due.size() < 4) {
               StructurePhysics.Rubble entry = iterator.next();
               long until = entry.fallAt - level.getGameTime();
               if (until <= 0L) {
                  iterator.remove();
                  due.add(entry);
               } else if (until == 5L && (Boolean)Pixelhewn.CAVES.get() && loaded(level, entry.pos) && level.getBlockState(entry.pos) == entry.state) {
                  BlockPos dust = entry.pos;
                  level.sendParticles(
                     new BlockParticleOption(ParticleTypes.FALLING_DUST, entry.state),
                     (double)dust.getX() + 0.5,
                     (double)dust.getY() - 0.03,
                     (double)dust.getZ() + 0.5,
                     12,
                     0.35,
                     0.04,
                     0.35,
                     0.01
                  );
               }
            }

            if ((Boolean)Pixelhewn.CAVES.get()) {
               for (StructurePhysics.Rubble entry : due) {
                  ServerPlayer player = entry.actor;
                  BlockPos pos = entry.pos;
                  if (!player.isRemoved()
                     && player.level() == level
                     && loaded(level, pos)
                     && loaded(level, pos.below())
                     && level.getBlockState(pos) == entry.state
                     && !ExcavationData.get(level).placed(pos)
                     && loose(level, pos)
                     && Mining.permits(level, player, pos, entry.state)
                     && level.getBlockState(pos) == entry.state) {
                     FallingBlockEntity rock = FallingBlockEntity.fall(level, pos, entry.state);
                     rock.setHurtsEntities(2.5F, 12);
                     rock.dropItem = false;
                     level.playSound(null, pos, entry.state.getSoundType(level, pos, player).getBreakSound(), SoundSource.BLOCKS, 0.73F, 0.63F);
                     if (level.getBlockEntity(pos.below()) instanceof CarvedBlock.Data) {
                        rock.setDeltaMovement(0.13 * (double)(level.random.nextBoolean() ? 1 : -1), -0.12, 0.08);
                     }

                     if (entry.chain < 4) {
                        checkRubble(level, player, pos.above(), entry.chain + 1);
                     }
                  }
               }
            }
         }
      }
   }

   private static void topple(ServerLevel level, ServerPlayer player, BlockPos stump, ExcavationData data) {
      BlockPos first = stump.above();
      if (loaded(level, first)) {
         List<FallingTree.Piece> pieces = new ArrayList<>();
         Set<BlockPos> visited = new HashSet<>();
         ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
         frontier.add(first);
         boolean crown = false;

         while (!frontier.isEmpty() && pieces.size() < 48) {
            BlockPos pos = frontier.remove();
            if (pos.getY() >= first.getY()
               && pos.getY() <= first.getY() + 20
               && near(pos, first, 6)
               && visited.add(pos)
               && loaded(level, pos)
               && !data.placed(pos)) {
               BlockState state = level.getBlockState(pos);
               if (state.is(BlockTags.LOGS) && !state.hasBlockEntity()) {
                  pieces.add(new FallingTree.Piece(pos.subtract(first), state));

                  for (Direction facing : Direction.values()) {
                     BlockPos next = pos.relative(facing);
                     if (loaded(level, next)) {
                        if (wildLeaves(level.getBlockState(next))) {
                           crown = true;
                        }

                        frontier.add(next);
                     }
                  }
               }
            }
         }

         if (pieces.size() >= 2 && crown && frontier.isEmpty()) {
            for (FallingTree.Piece log : pieces) {
               if (log.offset().getY() == 0 && !log.offset().equals(BlockPos.ZERO)) {
                  BlockPos otherBase = first.offset(log.offset()).below();
                  BlockState base = Mining.source(level, otherBase);
                  if (base.is(BlockTags.LOGS) && (!(level.getBlockEntity(otherBase) instanceof CarvedBlock.Data carving) || !severed(carving.grid, 24))) {
                     return;
                  }
               }
            }

            List<FallingTree.Piece> logs = List.copyOf(pieces);
            Set<BlockPos> canopy = new HashSet<>();

            for (FallingTree.Piece logx : logs) {
               BlockPos center = first.offset(logx.offset());

               for (BlockPos neighbor : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(2, 2, 2))) {
                  if (pieces.size() >= 100) {
                     break;
                  }

                  if (neighbor.getY() >= first.getY() && loaded(level, neighbor)) {
                     BlockState state = level.getBlockState(neighbor);
                     if (wildLeaves(state) && canopy.add(neighbor.immutable())) {
                        pieces.add(new FallingTree.Piece(neighbor.subtract(first), state));
                     }
                  }
               }
            }

            for (FallingTree.Piece piece : pieces) {
               BlockPos pos = first.offset(piece.offset());
               if (!level.mayInteract(player, pos) || !Mining.permits(level, player, pos, piece.state())) {
                  return;
               }
            }

            for (FallingTree.Piece piecex : pieces) {
               if (level.getBlockState(first.offset(piecex.offset())) != piecex.state()) {
                  return;
               }
            }

            double direction = Math.atan2((double)first.getZ() + 0.5 - player.getZ(), (double)first.getX() + 0.5 - player.getX());
            FallingTree tree = new FallingTree((EntityType<? extends FallingTree>)Pixelhewn.TREE.get(), level);
            tree.configure(first, pieces, direction);
            if (level.addFreshEntity(tree)) {
               for (FallingTree.Piece piecexx : pieces) {
                  level.setBlock(first.offset(piecexx.offset()), Blocks.AIR.defaultBlockState(), 50);
               }

               BlockState trunk = pieces.get(0).state();
               level.playSound(null, first, trunk.getSoundType(level, first, player).getBreakSound(), SoundSource.BLOCKS, 1.4F, 0.48F);
            }
         }
      }
   }

   private static boolean wildLeaves(BlockState state) {
      return state.is(BlockTags.LEAVES)
         && !state.hasBlockEntity()
         && (!state.hasProperty(LeavesBlock.PERSISTENT) || !(Boolean)state.getValue(LeavesBlock.PERSISTENT));
   }

   private static boolean near(BlockPos pos, BlockPos first, int width) {
      return Math.abs(pos.getX() - first.getX()) <= width && Math.abs(pos.getZ() - first.getZ()) <= width;
   }

   private static boolean loaded(ServerLevel level, BlockPos pos) {
      return !level.isOutsideBuildHeight(pos) && level.isLoaded(pos) && level.getWorldBorder().isWithinBounds(pos);
   }

   private static record Rubble(BlockPos pos, BlockState state, ServerPlayer actor, long fallAt, int chain) {
   }
}
