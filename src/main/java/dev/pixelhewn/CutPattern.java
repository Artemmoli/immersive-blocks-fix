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
