package dev.pixelhewn;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.FungusBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.state.BlockState;

final class Botany {
   static boolean sculpted(BlockState state) {
      Block block = state.getBlock();
      return block instanceof FlowerPotBlock || block instanceof BushBlock || block instanceof FungusBlock;
   }

   static VoxelGrid grid(BlockState state) {
      BitSet cells = new BitSet(4096);

      for (Botany.Part part : parts(state)) {
         cells.or(part.cells);
      }

      return VoxelGrid.fromCells(cells);
   }

   static List<Botany.Part> parts(BlockState state) {
      ArrayList<Botany.Part> result = new ArrayList<>();
      Block source = state.getBlock();
      int base = 0;
      if (source instanceof FlowerPotBlock pot) {
         BitSet baseCells = new BitSet(4096);
         VoxelGrid.fill(baseCells, 5, 0, 5, 11, 2, 11);
         VoxelGrid.fill(baseCells, 4, 2, 4, 12, 5, 12);
         baseCells.andNot(box(5, 3, 5, 11, 5, 11));
         BitSet rim = box(3, 5, 3, 13, 7, 13);
         rim.andNot(box(5, 5, 5, 11, 7, 11));
         result.add(new Botany.Part(baseCells, 11032123));
         result.add(new Botany.Part(rim, 12874836));
         result.add(new Botany.Part(box(5, 3, 5, 11, 6, 11), 6898731));
         base = 6;
         source = pot.getContent();
      }

      if (source == Blocks.AIR) {
         return result;
      } else {
         String name = BuiltInRegistries.BLOCK.getKey(source).getPath();
         if (source == Blocks.DEAD_BUSH || name.contains("sapling") || name.contains("azalea")) {
            int tint = source == Blocks.DEAD_BUSH ? 9729100 : 5601074;
            BitSet branches = box(7, base, 7, 9, base + 7, 9);
            VoxelGrid.fill(branches, 5, base + 2, 7, 8, base + 5, 9);
            VoxelGrid.fill(branches, 8, base + 3, 7, 12, base + 5, 9);
            VoxelGrid.fill(branches, 7, base + 5, 5, 9, base + 8, 11);
            if (source != Blocks.DEAD_BUSH) {
               VoxelGrid.fill(branches, 6, base + 6, 6, 10, base + 9, 10);
            }

            result.add(new Botany.Part(branches, tint));
            return result;
         } else if (source != Blocks.CACTUS && !name.contains("bamboo")) {
            boolean mushroom = source instanceof FungusBlock || source instanceof MushroomBlock;
            boolean foliage = name.contains("grass") || name.contains("fern") || name.contains("roots");
            int height = mushroom ? 4 : (foliage ? 6 : 7);
            int top = base + height;
            BitSet green = box(7, base, 7, 9, top, 9);
            if (!mushroom) {
               VoxelGrid.fill(green, 5, base + 2, 7, 7, base + 4, 9);
               VoxelGrid.fill(green, 9, base + 3, 7, 11, base + 4, 9);
               VoxelGrid.fill(green, 7, base + 4, 9, 9, base + 6, 11);
            }

            result.add(new Botany.Part(green, mushroom ? 13742987 : 6654784));
            if (foliage) {
               return result;
            } else {
               BitSet petals = box(5, top, 6, 11, top + 2, 10);
               VoxelGrid.fill(petals, 6, top, 5, 10, top + 2, 11);
               BitSet center = box(7, top + 1, 7, 9, top + 3, 9);
               petals.andNot(center);
               int color = flowerColor(name);
               result.add(new Botany.Part(petals, color));
               result.add(new Botany.Part(center, mushroom ? 15717025 : 16764777));
               return result;
            }
         } else {
            result.add(new Botany.Part(box(6, base, 6, 10, base + 9, 10), 6587974));
            result.add(new Botany.Part(box(7, base + 9, 7, 9, base + 10, 9), 9219167));
            return result;
         }
      }
   }

   private static int flowerColor(String name) {
      if (name.contains("yellow") || name.contains("dandelion") || name.contains("torchflower")) {
         return 16106318;
      } else if (name.contains("red") || name.contains("poppy") || name.contains("rose") || name.contains("crimson")) {
         return 14566736;
      } else if (name.contains("blue") || name.contains("cornflower") || name.contains("warped") || name.contains("orchid")) {
         return 7511257;
      } else if (name.contains("pink") || name.contains("allium") || name.contains("lilac")) {
         return 13272012;
      } else if (name.contains("orange")) {
         return 15830337;
      } else if (name.contains("brown") || name.contains("mushroom")) {
         return 11501918;
      } else {
         return name.contains("wither") ? 5259860 : 15919835;
      }
   }

   private static BitSet box(int x, int y, int z, int endX, int endY, int endZ) {
      BitSet cells = new BitSet(4096);
      VoxelGrid.fill(cells, x, y, z, endX, Math.min(16, endY), endZ);
      return cells;
   }

   static record Part(BitSet cells, int color) {
   }
}
