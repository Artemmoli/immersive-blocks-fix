package dev.pixelhewn;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class VoxelFire {
   private static final int SIDE = 16;
   private static final int STEP_TICKS = 4;

   public static boolean contact(ServerLevel level, BlockPos pos, Direction direction) {
      if (enabled(level) && level.isLoaded(pos)) {
         BlockState state = level.getBlockState(pos);
         if (!HazardCuts.eligible(level, pos, state) || state.getFlammability(level, pos, direction) <= 0) {
            return false;
         } else if (wet(level, pos, direction)) {
            return true;
         } else {
            if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data && data.burningUntil > level.getGameTime()) {
               data.burningUntil = level.getGameTime() + 22L;
               return true;
            }

            // Only replace vanilla fire handling when this pixel burn actually
            // consumed material. If a random burn ray misses, let FireBlock's
            // normal tryCatchFire logic run so the block can still catch fire.
            return burn(level, pos, state, direction, true);
         }
      } else {
         return false;
      }
   }

   static void tick(ServerLevel level, BlockPos pos, CarvedBlock.Data data) {
      if (data.burningUntil != 0L) {
         Direction face = data.burnFace;
         if (enabled(level) && !wet(level, pos, face)) {
            boolean contact = level.getBlockState(pos.relative(face)).is(Blocks.FIRE);
            if (!contact) {
               for (Direction other : Direction.values()) {
                  if (level.getBlockState(pos.relative(other)).is(Blocks.FIRE)
                     && !wet(level, pos, other)
                     && flammability(data, level, pos, other, false) > 0) {
                     face = other;
                     contact = true;
                     break;
                  }
               }
            }

            if (!contact && data.burningUntil <= level.getGameTime() || !burn(level, pos, data.getBlockState(), face, contact)) {
               extinguish(data);
            }
         } else {
            extinguish(data);
         }
      }
   }

   static int flammability(CarvedBlock.Data data, BlockGetter level, BlockPos pos, Direction face, boolean spread) {
      int max = 0;

      for (CarvedBlock.Layer layer : data.layers()) {
         if (!layer.state().is((Block)Pixelhewn.CARVED.get())) {
            int strength = spread ? layer.state().getFireSpreadSpeed(level, pos, face) : layer.state().getFlammability(level, pos, face);
            max = Math.max(strength, max);
         }
      }

      return max;
   }

   private static boolean burn(ServerLevel level, BlockPos pos, BlockState previous, Direction face, boolean contact) {
      List<CarvedBlock.Layer> layers = HazardCuts.at(level, pos, previous);
      if (layers.isEmpty()) {
         return false;
      } else {
         BitSet[] material = new BitSet[layers.size()];
         BitSet[] loss = new BitSet[layers.size()];
         int[] fuel = new int[layers.size()];

         for (int index = 0; index < layers.size(); index++) {
            CarvedBlock.Layer layer = layers.get(index);
            material[index] = layer.grid().cells();
            loss[index] = new BitSet(4096);
            fuel[index] = layer.state().is((Block)Pixelhewn.CARVED.get()) ? 0 : layer.state().getFlammability(level, pos, face);
         }

         int inward = -face.getAxisDirection().getStep();
         int edge = inward < 0 ? 15 : 0;
         int offset = level.random.nextInt(256);
         int stride = level.random.nextInt(128) * 2 + 1;
         int used = 0;
         BitSet scorched = new BitSet(4096);
         ArrayList<Integer> eaten = new ArrayList<>();

         for (int ray = 0; ray < 256 && used < (contact ? 22 : 8); ray++) {
            int uv = offset + ray * stride & 0xFF;
            int u = uv % 16;
            int v = uv / 16;
            int plane = edge;
            int index = -1;
            int cell = 0;

            while (true) {
               if (plane >= 0 && plane < 16) {
                  cell = VoxelGrid.index(face, plane, u, v);
                  index = materialAt(material, cell);
                  if (index < 0) {
                     plane += inward;
                     continue;
                  }
               }

               if (index >= 0 && fuel[index] != 0) {
                  double spread = contact ? Mth.clamp(0.45 + (double)fuel[index] / 90.0, 0.45, 0.91) : 0.26;
                  if (!(level.random.nextDouble() > spread)) {
                     loss[index].set(cell);
                     eaten.add(cell);
                     used++;
                     scorch(scorched, cell);
                     int next = plane + inward;
                     if (contact && next >= 0 && next < 16 && level.random.nextInt(60) < 10 + fuel[index]) {
                        int deeper = VoxelGrid.index(face, next, u, v);
                        if (material[index].get(deeper)) {
                           loss[index].set(deeper);
                           scorch(scorched, deeper);
                        }
                     }
                  }
               }
               break;
            }
         }

         if (used == 0) {
            return false;
         } else {
            ArrayList<CarvedBlock.Layer> kept = new ArrayList<>();

            for (int index = 0; index < layers.size(); index++) {
               CarvedBlock.Layer layer = layers.get(index);
               material[index].andNot(loss[index]);
               if (!material[index].isEmpty()) {
                  kept.add(
                     new CarvedBlock.Layer(
                        layer.state(),
                        VoxelGrid.fromCells(material[index]),
                        layer.sourceSize(),
                        layer.share(),
                        layer.progressSize()
                     )
                  );
               }
            }

            if (!HazardCuts.apply(level, pos, previous, kept)) {
               return false;
            } else {
               if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data) {
                  for (int indexx = 0; indexx < material.length; indexx++) {
                     if (fuel[indexx] <= 0) {
                        scorched.andNot(material[indexx]);
                     }
                  }

                  data.soot.or(scorched);
                  data.soot.and(data.grid.cells());
                  data.burnFace = face;
                  if (contact) {
                     data.burningUntil = level.getGameTime() + 22L;
                  }

                  data.update();
                  level.scheduleTick(pos, (Block)Pixelhewn.CARVED.get(), 4);
               }

               effects(level, pos, face, eaten, contact);
               if (kept.isEmpty() || level.getGameTime() % 12L < 4L) {
                  PixelGravity.changed(level, null, pos);
               }

               return true;
            }
         }
      }
   }

   private static int materialAt(BitSet[] layers, int cell) {
      for (int k = 0; k < layers.length; k++) {
         if (layers[k].get(cell)) {
            return k;
         }
      }

      return -1;
   }

   private static void scorch(BitSet soot, int cell) {
      int x = cell % 16;
      int y = cell / 16 % 16;
      int z = cell / 256;
      if (x > 0) {
         soot.set(cell - 1);
      }

      if (x < 15) {
         soot.set(cell + 1);
      }

      if (y > 0) {
         soot.set(cell - 16);
      }

      if (y < 15) {
         soot.set(cell + 16);
      }

      if (z > 0) {
         soot.set(cell - 256);
      }

      if (z < 15) {
         soot.set(cell + 256);
      }
   }

   private static boolean enabled(ServerLevel level) {
      return (Boolean)Pixelhewn.BURNS.get() && level.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK);
   }

   private static boolean wet(ServerLevel level, BlockPos pos, Direction face) {
      return level.isRainingAt(pos.above())
         || level.getFluidState(pos.relative(face)).is(FluidTags.WATER)
         || level.getFluidState(pos.above()).is(FluidTags.WATER);
   }

   private static void extinguish(CarvedBlock.Data data) {
      if (data.burningUntil != 0L && !data.isRemoved()) {
         data.burningUntil = 0L;
         data.update();
      }
   }

   private static void effects(ServerLevel level, BlockPos pos, Direction face, List<Integer> eaten, boolean contact) {
      int sparks = Math.min(contact ? 6 : 3, eaten.size());

      for (int n = 0; n < sparks; n++) {
         int cell = eaten.get(n * eaten.size() / sparks);
         double x = (double)pos.getX() + ((double)(cell % 16) + 0.5) / 16.0 + (double)face.getStepX() * 0.075;
         double y = (double)pos.getY() + ((double)(cell / 16 % 16) + 0.5) / 16.0 + (double)face.getStepY() * 0.075;
         double z = (double)pos.getZ() + ((double)(cell / 256) + 0.5) / 16.0 + (double)face.getStepZ() * 0.075;
         level.sendParticles((SimpleParticleType)Pixelhewn.EMBER.get(), x, y, z, 2, 0.043, 0.05, 0.043, 0.037);
         if (n % 2 == 0) {
            level.sendParticles(ParticleTypes.SMOKE, x, y + 0.11, z, 1, 0.035, 0.032, 0.035, 0.023);
         }
      }

      if (contact && level.random.nextInt(3) == 0) {
         level.playSound(null, pos, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.39F, 0.86F + level.random.nextFloat() * 0.3F);
      }
   }

   private VoxelFire() {
   }
}
