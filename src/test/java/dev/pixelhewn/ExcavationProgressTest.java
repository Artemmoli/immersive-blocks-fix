package dev.pixelhewn;

import net.minecraft.core.Direction;

public final class ExcavationProgressTest {
   public static void main(String[] args) {
      check(!ExcavationProgress.spent(1229, 4096), "just above 70 percent");
      check(ExcavationProgress.spent(1228, 4096), "70 percent or more");
      check(!ExcavationProgress.spent(31, 100), "above 30 percent remaining");
      check(ExcavationProgress.spent(30, 100), "exactly 30 percent remaining");
      check(ExcavationProgress.spent(0, 100), "empty");
      check(ExcavationProgress.afterDetach(4096, 1000) == 3096, "preserve mined work");
      check(ExcavationProgress.afterDetach(4096, 0) == 4096, "unchanged layer");
      check(ExcavationProgress.migrate(1200, 4096, 4096) == 4096, "recover old full layer");
      check(ExcavationProgress.migrate(3000, 4096, 2048) == 3000, "keep newer baseline");
      for (Direction face : Direction.values()) {
         VoxelGrid grid = new VoxelGrid(new long[0]);
         int plane = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 15 : 0;
         VoxelGrid.Stroke stroke = new VoxelGrid.Stroke(5, 6, plane, 2, 1, VoxelGrid.Blade.FLAT);
         check(grid.cut(stroke, face, 2).cardinality() == 4, "first cut " + face);
         check(grid.cut(stroke, face, 2).cardinality() == 4, "follow surface " + face);
         check(grid.count() == 4088, "tracked volume " + face);
      }
   }

   private static void check(boolean condition, String name) {
      if (!condition) {
         throw new AssertionError(name);
      }
   }
}
