package dev.pixelhewn;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class VoxelGrid {
   static final int SIDE = 16;
   static final int AREA = 256;
   static final int VOLUME = 4096;
   static final AABB UNIT = new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);
   private final BitSet removed;
   private int removedCount;
   private VoxelShape shape;
   private List<BitSet> connectedComponents;

   VoxelGrid(long[] bits) {
      this.removed = BitSet.valueOf(bits);
      if (this.removed.length() > 4096) {
         this.removed.clear(4096, this.removed.length());
      }

      this.removedCount = this.removed.cardinality();
   }

   static VoxelGrid fromShape(VoxelShape shape) {
      if (shape == Shapes.block()) {
         return new VoxelGrid(new long[0]);
      } else {
         BitSet cells = new BitSet(4096);
         shape.forAllBoxes((x, y, z, endX, endY, endZ) -> fill(cells, pixelEdge(x), pixelEdge(y), pixelEdge(z), pixelEdge(endX), pixelEdge(endY), pixelEdge(endZ)));
         return fromCells(cells);
      }
   }

   static VoxelGrid fromCells(BitSet cells) {
      BitSet holes = (BitSet)cells.clone();
      holes.flip(0, 4096);
      return new VoxelGrid(holes.toLongArray());
   }

   static void fill(BitSet cells, int x, int y, int z, int endX, int endY, int endZ) {
      if (endX > x) {
         for (int layer = y; layer < endY; layer++) {
            for (int row = z; row < endZ; row++) {
               cells.set(index(x, layer, row), index(endX - 1, layer, row) + 1);
            }
         }
      }
   }

   private static int pixelEdge(double edge) {
      return Mth.clamp(Mth.floor(edge * 16.0 + 0.5), 0, 16);
   }

   long[] save() {
      return this.removed.toLongArray();
   }

   BitSet cells() {
      BitSet cells = (BitSet)this.removed.clone();
      cells.flip(0, 4096);
      return cells;
   }

   int count() {
      return 4096 - this.removedCount();
   }

   int removedCount() {
      return this.removedCount;
   }

   static boolean spent(int remaining, int sourceSize) {
      return remaining <= 0 || (long)remaining * 4L <= (long)Math.max(1, sourceSize);
   }

   static boolean spent(VoxelGrid grid, int sourceSize) {
      int remaining = grid.count();
      if (spent(remaining, sourceSize)) {
         return true;
      }

      return sourceSize >= 3000 && (long)remaining * 100L <= (long)sourceSize * 30L && !grid.hasInteriorCells();
   }

   private boolean hasInteriorCells() {
      for (int cell = this.removed.nextClearBit(0); cell < 4096; cell = this.removed.nextClearBit(cell + 1)) {
         int x = cell % 16;
         int y = cell / 16 % 16;
         int z = cell / 256;
         if (x > 0 && x < 15 && y > 0 && y < 15 && z > 0 && z < 15) {
            return true;
         }
      }

      return false;
   }

   boolean solid(int x, int y, int z) {
      return inside(x) && inside(y) && inside(z) && !this.removed.get(index(x, y, z));
   }

   boolean solid(Direction face, int plane, int u, int v) {
      return switch (face.getAxis()) {
         case X -> this.solid(plane, v, u);
         case Y -> this.solid(u, plane, v);
         case Z -> this.solid(u, v, plane);
         default -> throw new IncompatibleClassChangeError();
      };
   }

   int faceCoverage(Direction face) {
      int count = 0;
      int plane = face.getAxisDirection() == AxisDirection.POSITIVE ? 15 : 0;

      for (int v = 0; v < 16; v++) {
         for (int u = 0; u < 16; u++) {
            if (this.solid(face, plane, u, v)) {
               count++;
            }
         }
      }

      return count;
   }

   BitSet cut(VoxelGrid.Stroke stroke, Direction face, int depth) {
      BitSet chips = new BitSet(4096);
      int inward = -face.getAxisDirection().getStep();

      for (int v = 0; v < stroke.height; v++) {
         for (int u = 0; u < stroke.width; u++) {
            int distance = stroke.cutDepth(u, v, depth);
            if (distance > 0) {

               for (int offset = 0; offset < distance; offset++) {
                  int plane = stroke.plane + offset * inward;
                  if (!inside(plane)) {
                     break;
                  }

                  int cell = index(face, plane, stroke.u + u, stroke.v + v);
                  if (!this.removed.get(cell)) {
                     this.removed.set(cell);
                     chips.set(cell);
                  }
               }
            }
         }
      }

      if (!chips.isEmpty()) {
         this.removedCount = this.removedCount + chips.cardinality();
         this.shape = null;
         this.connectedComponents = null;
      }

      return chips;
   }

   static int index(Direction face, int plane, int u, int v) {
      return switch (face.getAxis()) {
         case X -> index(plane, v, u);
         case Y -> index(u, plane, v);
         case Z -> index(u, v, plane);
         default -> throw new IncompatibleClassChangeError();
      };
   }

   VoxelGrid.Stroke firstSolidPlane(VoxelGrid.Stroke stroke, Direction face) {
      int inward = -face.getAxisDirection().getStep();

      for (int plane = stroke.plane; inside(plane); plane += inward) {
         for (int v = 0; v < stroke.height; v++) {
            for (int u = 0; u < stroke.width; u++) {
               if (stroke.includes(u, v) && this.solid(face, plane, stroke.u + u, stroke.v + v)) {
                  return new VoxelGrid.Stroke(stroke.u, stroke.v, plane, stroke.width, stroke.height, stroke.blade);
               }
            }
         }
      }

      return stroke;
   }

   List<BitSet> components() {
      if (this.connectedComponents != null) {
         return this.connectedComponents;
      }
      BitSet open = this.cells();
      List<BitSet> components = new ArrayList<>();
      int[] queue = new int[4096];

      for (int seed = open.nextSetBit(0); seed >= 0; seed = open.nextSetBit(0)) {
         BitSet group = new BitSet(4096);
         int tail = enqueue(open, queue, 0, seed);

         for (int head = 0; head < tail; head++) {
            int cell = queue[head];
            group.set(cell);
            int x = cell % 16;
            int y = cell / 16 % 16;
            int z = cell / 256;
            if (x > 0) {
               tail = enqueue(open, queue, tail, cell - 1);
            }

            if (x < 15) {
               tail = enqueue(open, queue, tail, cell + 1);
            }

            if (y > 0) {
               tail = enqueue(open, queue, tail, cell - 16);
            }

            if (y < 15) {
               tail = enqueue(open, queue, tail, cell + 16);
            }

            if (z > 0) {
               tail = enqueue(open, queue, tail, cell - 256);
            }

            if (z < 15) {
               tail = enqueue(open, queue, tail, cell + 256);
            }
         }

         components.add(group);
      }

      components.sort(Comparator.comparingInt(BitSet::cardinality).reversed());
      this.connectedComponents = List.copyOf(components);
      return this.connectedComponents;
   }

   void detach(BitSet cells) {
      this.removed.or(cells);
      this.removedCount = this.removed.cardinality();
      this.shape = null;
      this.connectedComponents = null;
   }

   static boolean touchesBottom(BitSet cells) {
      for (int z = 0; z < 16; z++) {
         int first = cells.nextSetBit(z * 256);
         if (first >= 0 && first < z * 256 + 16) {
            return true;
         }
      }

      return false;
   }

   private static int enqueue(BitSet open, int[] queue, int tail, int cell) {
      if (!open.get(cell)) {
         return tail;
      } else {
         open.clear(cell);
         queue[tail] = cell;
         return tail + 1;
      }
   }

   VoxelShape shape() {
      if (this.shape == null) {
         this.shape = this.buildShape();
      }

      return this.shape;
   }

   private VoxelShape buildShape() {
      if (this.removed.isEmpty()) {
         return Shapes.block();
      } else if (this.removedCount() == 4096) {
         return Shapes.empty();
      } else {
         BitSetDiscreteVoxelShape solid = new BitSetDiscreteVoxelShape(16, 16, 16);

         for (int cell = this.removed.nextClearBit(0); cell < 4096; cell = this.removed.nextClearBit(cell + 1)) {
            solid.fill(cell % 16, cell / 16 % 16, cell / 256);
         }

         return new VoxelGrid.PixelShape(solid);
      }
   }

   static VoxelGrid.Stroke aim(BlockHitResult hit, AABB bounds, int width, int height, VoxelGrid.Blade blade) {
      Direction face = hit.getDirection();
      Vec3 local = hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos()));
      Vec3 inside = local.subtract(Vec3.atLowerCornerOf(face.getNormal()).scale(1.0E-5));
      int x = pixel(inside.x, bounds.minX, bounds.maxX);
      int y = pixel(inside.y, bounds.minY, bounds.maxY);
      int z = pixel(inside.z, bounds.minZ, bounds.maxZ);
      int u = face.getAxis() == Axis.X ? z : x;
      int v = face.getAxis() == Axis.Y ? z : y;

      int plane = switch (face.getAxis()) {
         case X -> x;
         case Y -> y;
         case Z -> z;
         default -> throw new IncompatibleClassChangeError();
      };
      int startU = u - (width - 1) / 2;
      int startV = v - (height - 1) / 2;
      if (blade == VoxelGrid.Blade.FLAT) {
         startU = Mth.clamp(startU, 0, 16 - width);
         startV = Mth.clamp(startV, 0, 16 - height);
      }

      return new VoxelGrid.Stroke(startU, startV, plane, width, height, blade);
   }

   static AABB bounds(VoxelGrid.Stroke stroke, Direction face, AABB source) {
      return bounds(stroke, face, source, 0, 0, stroke.width, stroke.height);
   }

   static AABB bounds(VoxelGrid.Stroke stroke, Direction face, AABB source, int u, int v, int width, int height) {
      double u0 = (double)Mth.clamp(stroke.u + u, 0, 16) / 16.0;
      double v0 = (double)Mth.clamp(stroke.v + v, 0, 16) / 16.0;
      double u1 = (double)Mth.clamp(stroke.u + u + width, 0, 16) / 16.0;
      double v1 = (double)Mth.clamp(stroke.v + v + height, 0, 16) / 16.0;
      double plane0 = (double)stroke.plane / 16.0;
      double plane1 = (double)(stroke.plane + 1) / 16.0;

      return switch (face.getAxis()) {
         case X -> scale(source, plane0, v0, u0, plane1, v1, u1);
         case Y -> scale(source, u0, plane0, v0, u1, plane1, v1);
         case Z -> scale(source, u0, v0, plane0, u1, v1, plane1);
         default -> throw new IncompatibleClassChangeError();
      };
   }

   private static AABB scale(AABB a, double x, double y, double z, double ex, double ey, double ez) {
      return new AABB(
         Mth.lerp(x, a.minX, a.maxX),
         Mth.lerp(y, a.minY, a.maxY),
         Mth.lerp(z, a.minZ, a.maxZ),
         Mth.lerp(ex, a.minX, a.maxX),
         Mth.lerp(ey, a.minY, a.maxY),
         Mth.lerp(ez, a.minZ, a.maxZ)
      );
   }

   private static int pixel(double point, double min, double max) {
      return max - min < 1.0E-5 ? 0 : Mth.clamp(Mth.floor(16.0 * (point - min) / (max - min)), 0, 15);
   }

   private static boolean inside(int i) {
      return i >= 0 && i < 16;
   }

   private static int index(int x, int y, int z) {
      return (z * 16 + y) * 16 + x;
   }

   static enum Blade {
      FLAT,
      AXE_HORIZONTAL,
      AXE_VERTICAL,
      CRATER,
      LINE,
      FRACTURED,
      GOUGE,
      STAR,
      SCOOP;

      static VoxelGrid.Blade from(CutPattern pattern) {
         return valueOf(pattern.name());
      }
   }

   private static final class PixelShape extends ArrayVoxelShape {
      private static final double[] GRID = IntStream.rangeClosed(0, 16).mapToDouble(i -> (double)i / 16.0).toArray();

      PixelShape(BitSetDiscreteVoxelShape solid) {
         super(solid, GRID, GRID, GRID);
      }
   }

   static record Stroke(int u, int v, int plane, int width, int height, VoxelGrid.Blade blade) {
      int cutDepth(int x, int y, int depth) {
         if (x < 0 || x >= this.width || y < 0 || y >= this.height || !VoxelGrid.inside(this.u + x) || !VoxelGrid.inside(this.v + y)) {
            return 0;
         }
         double d = this.slope(x, y);
         if (this.blade != Blade.FLAT && d >= 1.025) {
            return 0;
         }

         double taper = switch (this.blade) {
            case FLAT, LINE -> 0.0;
            case AXE_HORIZONTAL, AXE_VERTICAL -> 0.43;
            case CRATER -> 0.86;
            case FRACTURED, STAR -> 0.72;
            case GOUGE, SCOOP -> 0.76;
         };
         return Math.max(1, Mth.ceil((double)depth * (1.0 - taper * Math.max(0.0, d))));
      }

      boolean includes(int x, int y) {
         return x >= 0 && x < this.width && y >= 0 && y < this.height && VoxelGrid.inside(this.u + x) && VoxelGrid.inside(this.v + y)
            ? this.blade == VoxelGrid.Blade.FLAT || this.slope(x, y) < 1.025
            : false;
      }

      private double slope(int x, int y) {
         double dx = (2.0 * (double)x + 1.0 - (double)this.width) / (double)this.width;
         double dy = (2.0 * (double)y + 1.0 - (double)this.height) / (double)this.height;
         double radius = dx * dx + dy * dy;

         return switch (this.blade) {
            case FLAT -> 0.0;
            case LINE -> Math.max(Math.abs(dx) * 0.94, Math.abs(dy) * (1.02 + 0.25 * Math.abs(dx)));
            case AXE_HORIZONTAL -> 0.92 * dx * dx + dy * dy;
            case AXE_VERTICAL -> dx * dx + 0.92 * dy * dy;
            case CRATER -> radius;
            case FRACTURED -> radius
               * (0.96 + 0.31 * Math.cos(Math.atan2(dy, dx) * 7.0 + ((double)this.plane + (double)this.u * 0.37 - (double)this.v * 0.29) * 0.71))
            + 0.11 * Math.sin((double)(x + this.u) * 2.3 + (double)(y + this.v) * 1.7);
            case STAR -> Math.sqrt(radius) * (1.3 - 0.41 * Math.cos(Math.atan2(dy, dx) * 5.0 + 0.3));
            case GOUGE -> 0.76 * dx * dx + 1.55 * (dy - dx * 0.44) * (dy - dx * 0.44);
            case SCOOP -> 0.86 * Math.abs(dx) + 1.05 * (dy + 0.4 * dx * dx - 0.16) * (dy + 0.4 * dx * dx - 0.16);
         };
      }
   }
}
