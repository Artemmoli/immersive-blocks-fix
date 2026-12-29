package dev.pixelhewn;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.ExplosionEvent.Detonate;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
   modid = "pixelhewn"
)
public final class VoxelBlast {
   private static final int SIDE = 16;
   private static final int MAX_CARVED_BLOCKS = 384;
   private static final int MAX_DEBRIS = 16;
   private static final Map<Explosion, WeakReference<ServerLevel>> DETONATIONS = Collections.synchronizedMap(new WeakHashMap<>());

   @SubscribeEvent
   public static void detonate(Detonate event) {
      if (event.getLevel() instanceof ServerLevel level && (Boolean)Pixelhewn.BLASTS.get() && event.getExplosion().interactsWithBlocks()) {
         DETONATIONS.put(event.getExplosion(), new WeakReference<>(level));
      }
   }

   public static void finish(Explosion explosion) {
      WeakReference<ServerLevel> reference = DETONATIONS.remove(explosion);
      ServerLevel level = reference == null ? null : reference.get();
      if (level != null) {
         if ((Boolean)Pixelhewn.BLASTS.get() && explosion.interactsWithBlocks() && !explosion.getToBlow().isEmpty()) {
            Vec3 center = explosion.getPosition();
            List<BlockPos> terrain = new ArrayList<>();
            double farthest = 0.0;

            for (BlockPos pos : explosion.getToBlow()) {
               if (!level.isOutsideBuildHeight(pos) && level.isLoaded(pos) && level.getWorldBorder().isWithinBounds(pos)) {
                  BlockState state = level.getBlockState(pos);
                  if (HazardCuts.eligible(level, pos, state)) {
                     double distance = Vec3.atCenterOf(pos).distanceToSqr(center);
                     farthest = Math.max(farthest, distance);
                     terrain.add(pos.immutable());
                  }
               }
            }

            if (!terrain.isEmpty()) {
               terrain.sort(Comparator.comparingDouble(posx -> Vec3.atCenterOf(posx).distanceToSqr(center)));
               double radius = Math.max(1.15, Math.sqrt(farthest) + 0.43);
               int changed = 0;
               int debris = 0;
               int seed = level.random.nextInt(10000);
               HashSet<BlockPos> preserved = new HashSet<>();
               List<BlockPos> changedPositions = new ArrayList<>();
               ServerPlayer actor = explosion.getIndirectSourceEntity() instanceof ServerPlayer player ? player : null;

               for (BlockPos posx : terrain) {
                  if (changed >= 384) {
                     break;
                  }

                  BlockState original = level.getBlockState(posx);
                  List<CarvedBlock.Layer> layers = HazardCuts.at(level, posx, original);
                  if (!layers.isEmpty()) {
                     BitSet wave = mask(posx, center, radius, seed);
                     List<CarvedBlock.Layer> remaining = new ArrayList<>();
                     List<VoxelBlast.RemovedLayer> removedLayers = new ArrayList<>();
                     BitSet largest = new BitSet();
                     CarvedBlock.Layer debrisLayer = null;

                     for (CarvedBlock.Layer layer : layers) {
                        BitSet pixels = layer.grid().cells();
                        BitSet lost = (BitSet)pixels.clone();
                        lost.and(wave);
                        if (lost.cardinality() > largest.cardinality()) {
                           largest = lost;
                           debrisLayer = layer;
                        }

                        pixels.andNot(wave);
                        VoxelGrid kept = VoxelGrid.fromCells(pixels);
                        if (pixels.isEmpty() || VoxelGrid.spent(kept, layer.progressSize())) {
                           if (!lost.isEmpty()) {
                              removedLayers.add(new VoxelBlast.RemovedLayer(layer, lost));
                           }
                        } else {
                           remaining.add(
                              new CarvedBlock.Layer(
                                 layer.state(), kept, layer.sourceSize(), layer.share(), layer.progressSize()
                              )
                           );
                        }
                     }

                     if (largest.isEmpty()) {
                        preserved.add(posx);
                     } else if (HazardCuts.apply(level, posx, original, remaining)) {
                        changed++;
                        changedPositions.add(posx);
                        if (!remaining.isEmpty()) {
                           preserved.add(posx);
                           if (level.getBlockEntity(posx) instanceof CarvedBlock.Data data) {
                              data.update();
                           }
                        }

                        for (VoxelBlast.RemovedLayer removed : removedLayers) {
                           if (debris >= 16) {
                              break;
                           }

                           BitSet fragment = fragment(removed.lost, level);
                           Vec3 outward = Vec3.atCenterOf(posx).subtract(center);
                           boolean harvest = !removed.layer.state().is(net.minecraftforge.common.Tags.Blocks.ORES);
                           if (MiningChips.blastDebris(
                              level,
                              actor,
                              removed.layer.state(),
                              fragment,
                              removed.layer.sourceSize(),
                              removed.layer.share(),
                              Vec3.atLowerCornerOf(posx),
                              outward,
                              radius,
                              harvest
                           )) {
                              debris++;
                           }
                        }

                        if (changed <= 22 && debrisLayer != null) {
                           BlockState material = debrisLayer.state();
                           Vec3 puff = Vec3.atCenterOf(posx).lerp(center, 0.18);
                           level.sendParticles(
                              new BlockParticleOption(ParticleTypes.BLOCK, material),
                              puff.x,
                              puff.y,
                              puff.z,
                              Mth.clamp(4 + largest.cardinality() / 116, 4, 17),
                              0.24,
                              0.23,
                              0.24,
                              0.21
                           );
                        }
                     }
                  }
               }

               explosion.getToBlow().removeIf(preserved::contains);

               for (BlockPos changedPos : changedPositions) {
                  PixelGravity.changed(level, actor, changedPos);
               }

               if (changed != 0) {
                  double visualRadius = Math.min(radius, 18.0);
                  StrikeFX.blast(level, center, visualRadius);
                  level.sendParticles(
                     ParticleTypes.POOF,
                     center.x,
                     center.y,
                     center.z,
                     (int)(15.0 + visualRadius * 5.0),
                     visualRadius * 0.18,
                     visualRadius * 0.105,
                     visualRadius * 0.18,
                     0.23
                  );
                  level.sendParticles(
                     ParticleTypes.LARGE_SMOKE,
                     center.x,
                     center.y + 0.38,
                     center.z,
                     (int)(6.0 + visualRadius * 2.8),
                     visualRadius * 0.14,
                     0.17,
                     visualRadius * 0.14,
                     0.1
                  );
                  level.sendParticles(
                     (SimpleParticleType)Pixelhewn.EMBER.get(),
                     center.x,
                     center.y + 0.28,
                     center.z,
                     (int)(12.0 + visualRadius * 5.0),
                     0.22,
                     0.22,
                     0.22,
                     0.23
                  );
                  level.playSound(
                     null,
                     center.x,
                     center.y,
                     center.z,
                     SoundEvents.DEEPSLATE_BREAK,
                     SoundSource.BLOCKS,
                     (float)Math.min(1.5, 0.4 + visualRadius * 0.17),
                     0.49F
                  );
               }
            }
         }
      }
   }

   private static BitSet mask(BlockPos pos, Vec3 center, double radius, int seed) {
      BitSet pixels = new BitSet(4096);
      if (Vec3.atCenterOf(pos).distanceTo(center) < radius * 0.78 - 1.0) {
         pixels.set(0, 4096);
         return pixels;
      } else {
         double base = radius * 0.95;
         double phase = (double)seed * 0.137;
         double lip = Math.min(0.58, radius * 0.19);

         for (int z = 0; z < 16; z++) {
            double dz = (double)pos.getZ() + ((double)z + 0.5) / 16.0 - center.z;

            for (int y = 0; y < 16; y++) {
               double dy = (double)pos.getY() + ((double)y + 0.5) / 16.0 - center.y;

               for (int x = 0; x < 16; x++) {
                  double dx = (double)pos.getX() + ((double)x + 0.5) / 16.0 - center.x;
                  double ripple = 0.54 * Math.sin(dx * 3.6 + dy * 2.8 + dz * 1.7 + phase)
                     + 0.31 * Math.sin(dz * 4.6 - dy * 2.2 + dx * 1.3 - phase)
                     + 0.15 * Math.cos(dx * 9.7 + dy * 8.2 - dz * 7.3 + phase);
                  double boundary = base + lip * ripple;
                  if (dx * dx + dy * dy + dz * dz <= boundary * boundary) {
                     pixels.set(z * 256 + y * 16 + x);
                  }
               }
            }
         }

         return pixels;
      }
   }

   private static BitSet fragment(BitSet removed, ServerLevel level) {
      if (removed.cardinality() <= 230) {
         return removed;
      } else {
         int skip = level.random.nextInt(removed.cardinality());
         int sample = removed.nextSetBit(0);

         for (int count = 0; count < skip; count++) {
            sample = removed.nextSetBit(sample + 1);
         }

         int px = sample % 16;
         int py = sample / 16 % 16;
         int pz = sample / 256;
         BitSet section = new BitSet(4096);

         for (int cell = removed.nextSetBit(0); cell >= 0; cell = removed.nextSetBit(cell + 1)) {
            int x = cell % 16 - px;
            int y = cell / 16 % 16 - py;
            int z = cell / 256 - pz;
            if (x * x + y * y + z * z <= 13 + (x + y * 3 - z * 2 & 3)) {
               section.set(cell);
            }
         }

         List<BitSet> groups = VoxelGrid.fromCells(section).components();
         return groups.get(0);
      }
   }

   private static record RemovedLayer(CarvedBlock.Layer layer, BitSet lost) {
   }

   private VoxelBlast() {
   }
}
