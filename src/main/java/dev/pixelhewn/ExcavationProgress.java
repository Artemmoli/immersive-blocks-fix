package dev.pixelhewn;

/** Volume accounting shared by mining, physics and saved blocks. */
final class ExcavationProgress {
   private ExcavationProgress() {
   }

   static boolean spent(int remaining, int baseline) {
      return remaining <= 0 || (long)remaining * 10L <= (long)Math.max(1, baseline) * 3L;
   }

   static int afterDetach(int baseline, int detachedCells) {
      return Math.max(1, baseline - Math.max(0, detachedCells));
   }

   static int migrate(int savedBaseline, int originalCells, int share) {
      // Earlier builds reset the baseline on detachment. The material share
      // supplies a lower bound when recovering that baseline from old saves.
      long boundedShare = Math.max(0, Math.min(CarvedBlock.Layer.FULL_SHARE, share));
      int estimated = (int)(((long)Math.max(1, originalCells) * boundedShare
         + CarvedBlock.Layer.FULL_SHARE - 1) / CarvedBlock.Layer.FULL_SHARE);
      return Math.max(Math.max(1, savedBaseline), estimated);
   }
}
