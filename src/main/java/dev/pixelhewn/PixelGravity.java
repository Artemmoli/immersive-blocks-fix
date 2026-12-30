package dev.pixelhewn;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Plane;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
   modid = "pixelhewn"
)
final class PixelGravity {
   private static final int SIDE = 16;
   private static final int AREA = 256;
   private static final int UPDATE = 50;
   private static final VoxelGrid FULL = new VoxelGrid(new long[0]);
   private static final VoxelGrid EMPTY = VoxelGrid.fromCells(new BitSet());
   private static final Map<ServerLevel, Map<BlockPos, PixelGravity.Pending>> PENDING = new WeakHashMap<>();

   static void changed(ServerLevel level, ServerPlayer player, BlockPos pos) {
      if ((Boolean)Pixelhewn.SETTLING.get()) {
         check(level, player, pos, 0);
         check(level, player, pos.above(), 0);

         for (Direction face : Plane.HORIZONTAL) {
            check(level, player, pos.relative(face), 0);
            check(level, player, pos.above().relative(face), 0);
         }
      }
   }

   static boolean check(ServerLevel level, ServerPlayer player, BlockPos pos, int chain) {
      if ((Boolean)Pixelhewn.SETTLING.get() && loaded(level, pos) && loaded(level, pos.below())) {
         BlockState state = level.getBlockState(pos);
         List<CarvedBlock.Layer> layers = layers(level, pos);
         if (!layers.isEmpty() && !loose(level, pos, layers).isEmpty()) {
            if (player == null || level.mayInteract(player, pos) && !player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer())) {
               Map<BlockPos, PixelGravity.Pending> queue = PENDING.computeIfAbsent(level, ignored -> new LinkedHashMap<>());
               if (queue.containsKey(pos)) {
                  return true;
               } else if (queue.size() >= 96) {
                  return false;
               } else {
                  int delay = layers.get(0).state().is(StructurePhysics.CAVE_ROCK) ? 12 + level.random.nextInt(5) : 4 + level.random.nextInt(4);
                  queue.put(pos.immutable(), new PixelGravity.Pending(new WeakReference<>(player), player == null, level.getGameTime() + (long)delay, chain, state));
                  if (layers.stream().mapToInt(layer -> layer.grid().count()).sum() > 250) {
                     BlockState source = layers.get(0).state();
                     if (player != null && source.is(StructurePhysics.CAVE_ROCK) && (double)pos.getY() >= player.getY() + 1.0) {
                        StructurePhysics.warn(level, player, pos);
                     }

                     level.playSound(null, pos, source.getSoundType(level, pos, player).getHitSound(), SoundSource.BLOCKS, 0.66F, 0.57F);
                     level.sendParticles(
                        new BlockParticleOption(ParticleTypes.FALLING_DUST, source),
                        (double)pos.getX() + 0.5,
                        (double)pos.getY() + 0.13,
                        (double)pos.getZ() + 0.5,
                        9,
                        0.29,
                        0.1,
                        0.29,
                        0.028
                     );
                  }

                  return true;
               }
            } else {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   @SubscribeEvent
   public static void tick(LevelTickEvent event) {
      if (event.phase == Phase.END && event.level instanceof ServerLevel level) {
         Map<BlockPos, PixelGravity.Pending> queue = PENDING.get(level);
         if (queue != null && (Boolean)Pixelhewn.SETTLING.get()) {
            ArrayList<Entry<BlockPos, PixelGravity.Pending>> due = new ArrayList<>();
            Iterator<Entry<BlockPos, PixelGravity.Pending>> entries = queue.entrySet().iterator();

            while (entries.hasNext() && due.size() < 5) {
               Entry<BlockPos, PixelGravity.Pending> entry = entries.next();
               if (entry.getValue().at <= level.getGameTime()) {
                  due.add(Map.entry(entry.getKey(), entry.getValue()));
                  entries.remove();
               }
            }

            for (Entry<BlockPos, PixelGravity.Pending> entry : due) {
               BlockPos pos = entry.getKey();
               PixelGravity.Pending pending = entry.getValue();
               ServerPlayer player = pending.player.get();
               if ((pending.environment || player != null && !player.isRemoved() && player.level() == level && level.mayInteract(player, pos))
                  && loaded(level, pos)
                  && loaded(level, pos.below())
                  && level.getBlockState(pos) == pending.state
                  && detach(level, player, pos, pending.state)
                  && pending.chain < 20) {
                  check(level, player, pos.above(), pending.chain + 1);

                  for (Direction face : Plane.HORIZONTAL) {
                     check(level, player, pos.relative(face), pending.chain + 1);
                  }
               }
            }

            if (queue.isEmpty()) {
               PENDING.remove(level);
            }
         }
      }
   }

   private static boolean detach(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState current) {
      List<CarvedBlock.Layer> layers = layers(level, pos);
      List<BitSet> unsupported = loose(level, pos, layers);
      if (!unsupported.isEmpty() && (player == null || Mining.permits(level, player, pos, layers.get(0).state())) && level.getBlockState(pos) == current) {
         List<CarvedBlock.Layer> remaining = new ArrayList<>();
         List<MaterialPiece> spawned = new ArrayList<>();
         BitSet soot = level.getBlockEntity(pos) instanceof CarvedBlock.Data data ? data.soot : null;

         for (CarvedBlock.Layer layer : layers) {
            BitSet cells = layer.grid().cells();
            int totalCells = layer.grid().count();
            int detachedShare = 0;
            int detachedCells = 0;

            for (BitSet group : unsupported) {
               BitSet chunk = (BitSet)group.clone();
               chunk.and(cells);
               if (!chunk.isEmpty()) {
                  int chunkShare = totalCells <= 0
                     ? 0
                     : (int)((long)Math.max(0, layer.share()) * (long)chunk.cardinality() / (long)totalCells);
                  MaterialPiece piece = MaterialPiece.spawnFalling(
                     level, player, pos, layer.state(), VoxelGrid.fromCells(chunk), layer.sourceSize(), chunkShare
                  );
                  if (piece == null) {
                     spawned.forEach(Entity::discard);
                     return false;
                  }

                  if (soot != null) {
                     piece.charPixels(soot);
                  }

                  spawned.add(piece);
                  detachedShare += chunkShare;
                  detachedCells += chunk.cardinality();
                  cells.andNot(chunk);
               }
            }

            if (!cells.isEmpty()) {
               remaining.add(
                  new CarvedBlock.Layer(
                     layer.state(),
                     VoxelGrid.fromCells(cells),
                     layer.sourceSize(),
                     Math.max(0, layer.share() - detachedShare),
                     ExcavationProgress.afterDetach(layer.progressSize(), detachedCells)
                  )
               );
            }
         }

         if (remaining.isEmpty()) {
            if (!level.setBlock(pos, Blocks.AIR.defaultBlockState(), 50)) {
               spawned.forEach(Entity::discard);
               return false;
            }

            ExcavationData.get(level).markPlaced(pos, false);
            level.updateNeighborsAt(pos, current.getBlock());
         } else {
            if (!(level.getBlockEntity(pos) instanceof CarvedBlock.Data datax)) {
               spawned.forEach(Entity::discard);
               return false;
            }

            datax.setLayers(remaining);
            datax.update();
         }

         return true;
      } else {
         return false;
      }
   }

   private static List<BitSet> loose(ServerLevel level, BlockPos pos, List<CarvedBlock.Layer> layers) {
      if (layers.isEmpty()) {
         return List.of();
      } else if (layers.get(0).state().is(StructurePhysics.CAVE_ROCK) && StructurePhysics.braced(level, pos)) {
         return List.of();
      } else {
         VoxelGrid union;
         if (layers.size() == 1) {
            union = layers.get(0).grid();
         } else {
            BitSet cells = new BitSet(4096);

            for (CarvedBlock.Layer layer : layers) {
               cells.or(layer.grid().cells());
            }

            union = VoxelGrid.fromCells(cells);
         }

         VoxelGrid bottom = occupancy(level, pos.below());
         if (union.count() == 4096 && bottom == FULL) {
            return List.of();
         } else {
            List<BitSet> falling = new ArrayList<>();

            for (BitSet group : union.components()) {
               if (group.cardinality() != 0 && !touchesFloor(group, bottom)) {
                  VoxelGrid part = VoxelGrid.fromCells(group);
                  int walls = 0;

                  for (Direction face : Plane.HORIZONTAL) {
                     if (part.faceCoverage(face) != 0 && anchoredSide(level, pos.relative(face), face, part)) {
                        walls++;
                     }
                  }

                  if (walls < 2) {
                     falling.add(group);
                     if (falling.size() >= 12) {
                        break;
                     }
                  }
               }
            }

            return falling;
         }
      }
   }

   private static boolean touchesFloor(BitSet group, VoxelGrid floor) {
      if (floor == EMPTY) {
         return false;
      } else {
         for (int z = 0; z < 16; z++) {
            int start = z * 256;

            for (int cell = group.nextSetBit(start); cell >= start && cell < start + 16; cell = group.nextSetBit(cell + 1)) {
               if (floor.solid(cell - start, 15, z)) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   private static boolean anchoredSide(ServerLevel level, BlockPos side, Direction face, VoxelGrid part) {
      if (!loaded(level, side)) {
         return true;
      } else {
         VoxelGrid neighbor = occupancy(level, side);
         if (neighbor == EMPTY) {
            return false;
         } else {
            Direction back = face.getOpposite();
            int plane = face.getAxisDirection().getStep() > 0 ? 15 : 0;
            int contact = 0;

            for (int u = 0; u < 16; u++) {
               for (int v = 0; v < 16; v++) {
                  if (part.solid(face, plane, u, v) && neighbor.solid(back, 15 - plane, u, v)) {
                     contact++;
                  }
               }
            }

            return contact >= 32 && (neighbor == FULL || occupancy(level, side.below()) != EMPTY);
         }
      }
   }

   private static List<CarvedBlock.Layer> layers(ServerLevel level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data) {
         return data.layers();
      } else {
         BlockState state = level.getBlockState(pos);
         if (!state.isAir()
            && !(state.getDestroySpeed(level, pos) < 0.0F)
            && !state.is(Mining.NO_EXCAVATION)
            && Mining.carveModel(state, level, pos)
            && !(state.getBlock() instanceof FallingBlock)) {
            VoxelGrid grid = Mining.initialGrid(state, level, pos);
            return grid.count() == 0 ? List.of() : List.of(new CarvedBlock.Layer(state, grid, grid.count()));
         } else {
            return List.of();
         }
      }
   }

   private static VoxelGrid occupancy(ServerLevel level, BlockPos pos) {
      if (level.isOutsideBuildHeight(pos)) {
         return FULL;
      } else if (!loaded(level, pos)) {
         return FULL;
      } else if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data) {
         return data.grid;
      } else {
         BlockState state = level.getBlockState(pos);
         if (state.isAir()) {
            return EMPTY;
         } else if (!state.getFluidState().isEmpty()) {
            return FULL;
         } else if (state.canBeReplaced() && state.getCollisionShape(level, pos).isEmpty()) {
            return EMPTY;
         } else {
            VoxelShape shape = state.getCollisionShape(level, pos);
            return !Block.isShapeFullBlock(shape) && Mining.carveModel(state, level, pos) ? Mining.initialGrid(state, level, pos) : FULL;
         }
      }
   }

   static int clearance(ServerLevel level, BlockPos block, int startY, VoxelGrid shape, int steps) {
      int lowest = Math.floorDiv(startY - steps, 16);
      int highest = Math.floorDiv(startY + 16 - 1, 16);
      int offset = startY - lowest * 16;
      VoxelGrid[] surroundings = new VoxelGrid[highest - lowest + 1];

      for (int n = 0; n < surroundings.length; n++) {
         surroundings[n] = occupancy(level, new BlockPos(block.getX(), lowest + n, block.getZ()));
      }

      int clear = steps;

      for (int z = 0; z < 16; z++) {
         for (int x = 0; x < 16; x++) {
            long subject = (long)column(shape, x, z);
            if (subject != 0L) {
               long other = 0L;

               for (int n = 0; n < surroundings.length; n++) {
                  other |= (long)column(surroundings[n], x, z) << n * 16;
               }

               for (int distance = 1; distance <= clear; distance++) {
                  if ((other & subject << offset - distance) != 0L) {
                     clear = distance - 1;
                     break;
                  }
               }

               if (clear == 0) {
                  return 0;
               }
            }
         }
      }

      return clear;
   }

   private static int column(VoxelGrid grid, int x, int z) {
      if (grid == FULL) {
         return 65535;
      } else if (grid == EMPTY) {
         return 0;
      } else {
         int bits = 0;

         for (int y = 0; y < 16; y++) {
            if (grid.solid(x, y, z)) {
               bits |= 1 << y;
            }
         }

         return bits;
      }
   }

   static boolean settle(ServerLevel level, MaterialPiece piece, int y, int size, ServerPlayer actor) {
      Map<BlockPos, BitSet> destinations = new LinkedHashMap<>();
      Map<BlockPos, BitSet> scorched = new LinkedHashMap<>();
      BlockPos origin = piece.blockPosition();
      BitSet cells = piece.grid.cells();

      for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
         int absolute = y + cell / 16 % 16;
         BlockPos target = new BlockPos(origin.getX(), Math.floorDiv(absolute, 16), origin.getZ());
         int local = cell / 256 * 256 + Math.floorMod(absolute, 16) * 16 + cell % 16;
         destinations.computeIfAbsent(target, ignored -> new BitSet(4096)).set(local);
         if (piece.soot.get(cell)) {
            scorched.computeIfAbsent(target, ignored -> new BitSet(4096)).set(local);
         }
      }

      Map<BlockPos, List<CarvedBlock.Layer>> result = new LinkedHashMap<>();
      int totalArrived = 0;

      for (BitSet arrived : destinations.values()) {
         totalArrived += arrived.cardinality();
      }

      int pieceShare = piece.sourceShare();
      Map<BlockPos, Integer> shares = new LinkedHashMap<>();
      int assignedShare = 0;
      BlockPos largest = null;
      int largestCells = -1;

      for (Entry<BlockPos, BitSet> entry : destinations.entrySet()) {
         int arrivedCells = entry.getValue().cardinality();
         int partShare = totalArrived <= 0 || pieceShare <= 0
            ? 0
            : (int)((long)pieceShare * (long)arrivedCells / (long)totalArrived);
         shares.put(entry.getKey(), partShare);
         assignedShare += partShare;
         if (arrivedCells > largestCells) {
            largestCells = arrivedCells;
            largest = entry.getKey();
         }
      }

      if (largest != null && pieceShare > assignedShare) {
         shares.put(largest, shares.getOrDefault(largest, 0) + (pieceShare - assignedShare));
      }

      for (Entry<BlockPos, BitSet> entry : destinations.entrySet()) {
         BlockPos pos = entry.getKey();
         if (!loaded(level, pos) || actor != null && (!level.mayInteract(actor, pos) || actor.blockActionRestricted(level, pos, actor.gameMode.getGameModeForPlayer()))) {
            return false;
         }

         VoxelGrid occupied = occupancy(level, pos);
         BitSet arrived = entry.getValue();
         if (occupied.cells().intersects(arrived)) {
            return false;
         }

         List<CarvedBlock.Layer> merged = new ArrayList<>(layers(level, pos));
         BlockState state = level.getBlockState(pos);
         if (merged.isEmpty() && !state.canBeReplaced() && !state.isAir()) {
            return false;
         }

         int partShare = shares.getOrDefault(pos, 0);
         boolean sameMaterial = false;
         int n = 0;

         while (true) {
            if (n < merged.size()) {
               CarvedBlock.Layer layer = merged.get(n);
               if (layer.state() != piece.original) {
                  n++;
                  continue;
               }

               BitSet combined = layer.grid().cells();
               combined.or(arrived);
               merged.set(
                  n,
                  new CarvedBlock.Layer(
                     piece.original,
                     VoxelGrid.fromCells(combined),
                     Math.max(size, layer.sourceSize()),
                     layer.share() + partShare,
                     layer.progressSize()
                  )
               );
               sameMaterial = true;
            }

            if (!sameMaterial) {
               merged.add(
                  new CarvedBlock.Layer(
                     piece.original, VoxelGrid.fromCells(arrived), size, partShare, Math.max(1, arrived.cardinality())
                  )
               );
            }

            result.put(pos, merged);
            break;
         }
      }

      for (Entry<BlockPos, List<CarvedBlock.Layer>> entry : result.entrySet()) {
         BlockPos posx = entry.getKey();
         if (!(level.getBlockEntity(posx) instanceof CarvedBlock.Data)) {
            level.setBlock(posx, ((Block)Pixelhewn.CARVED.get()).defaultBlockState(), 50);
         }

         if (!(level.getBlockEntity(posx) instanceof CarvedBlock.Data data)) {
            return false;
         }

         data.setLayers(entry.getValue());
         BitSet marks = scorched.get(posx);
         if (marks != null) {
            data.soot.or(marks);
         }

         data.update();
      }

      for (BlockPos posxx : result.keySet()) {
         level.updateNeighborsAt(posxx, (Block)Pixelhewn.CARVED.get());
      }

      return true;
   }

   static void impact(ServerLevel level, MaterialPiece piece, double speed) {
      Vec3 center = piece.getBoundingBox().getCenter();
      double y = piece.getBoundingBox().minY;
      BlockState state = piece.original;
      MiningMaterial material = MiningMaterial.of(state, level, piece.blockPosition());
      int density = Mth.clamp(5 + piece.grid.count() / 105 + (int)(speed * 16.0), 7, 45);
      level.sendParticles(
         new BlockParticleOption(ParticleTypes.BLOCK, state), center.x, y + 0.07, center.z, density, 0.28, 0.07, 0.28, 0.12 + speed * 0.12
      );
      level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, state), center.x, y + 0.025, center.z, density / 2, 0.42, 0.08, 0.42, 0.035);
      SoundType sounds = state.getSoundType(level, piece.blockPosition(), piece);
      level.playSound(
         null,
         center.x,
         y,
         center.z,
         sounds.getFallSound(),
         SoundSource.BLOCKS,
         (float)Mth.clamp(0.35 + (double)density / 32.0, 0.4, 1.52),
         material.pitch * 0.67F
      );
      if (speed > 0.25 && piece.grid.count() > 650) {
         level.playSound(null, center.x, y, center.z, sounds.getBreakSound(), SoundSource.BLOCKS, 0.8F, material.pitch * 0.63F);
         BlockPos anchor = piece.blockPosition();
         StrikeFX.collapse(
            level,
            anchor,
            piece.getBoundingBox().move((double)(-anchor.getX()), (double)(-anchor.getY()), (double)(-anchor.getZ())),
            (int)((double)piece.grid.count() * speed),
            material
         );
      }
   }

   private static boolean loaded(ServerLevel level, BlockPos pos) {
      return !level.isOutsideBuildHeight(pos) && level.isLoaded(pos) && level.getWorldBorder().isWithinBounds(pos);
   }

   private static record Pending(WeakReference<ServerPlayer> player, boolean environment, long at, int chain, BlockState state) {
   }
}
