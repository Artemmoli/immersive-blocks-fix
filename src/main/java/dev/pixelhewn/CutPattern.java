package dev.pixelhewn;

import net.minecraft.util.RandomSource;

enum CutPattern {
   CRATER,
   LINE,
   FRACTURED,
   GOUGE,
   STAR,
   SCOOP;

   private static final CutPattern[] PATTERNS = values();
   private static final CutPattern[] SOIL = {SCOOP, GOUGE, CRATER};
   private static final CutPattern[] ROCK = {CRATER, FRACTURED, GOUGE};

   static CutPattern preferred(MiningTool tool, MiningMaterial material) {
      return switch (tool) {
         case SHOVEL -> SCOOP;
         case PICKAXE -> CRATER;
         default -> material == MiningMaterial.LOOSE ? SCOOP : CRATER;
      };
   }

   static CutPattern roll(RandomSource random, CutPattern previous, MiningTool tool, MiningMaterial material) {
      CutPattern[] choices = tool == MiningTool.SHOVEL || material == MiningMaterial.LOOSE ? SOIL
         : tool == MiningTool.PICKAXE || material == MiningMaterial.DENSE ? ROCK : PATTERNS;
      if (previous == null || choices.length == 1) {
         return choices[0];
      }
      int start = random.nextInt(choices.length);
      for (int i = 0; i < choices.length; i++) {
         CutPattern choice = choices[(start + i) % choices.length];
         if (choice != previous) {
            return choice;
         }
      }
      return choices[start];
   }

   static CutPattern roll(RandomSource random, CutPattern previous) {
      if (previous == null) {
         return PATTERNS[random.nextInt(PATTERNS.length)];
      } else {
         int choice = random.nextInt(PATTERNS.length - 1);
         return PATTERNS[choice >= previous.ordinal() ? choice + 1 : choice];
      }
   }

   static CutPattern fromBlade(VoxelGrid.Blade blade) {
      return switch (blade) {
         case CRATER -> CRATER;
         case LINE -> LINE;
         case FRACTURED -> FRACTURED;
         case GOUGE -> GOUGE;
         case STAR -> STAR;
         case SCOOP -> SCOOP;
         default -> null;
      };
   }
}
