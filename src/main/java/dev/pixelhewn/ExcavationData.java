package dev.pixelhewn;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

final class ExcavationData extends SavedData {
   private final Map<Long, ExcavationData.Shell> shells = new HashMap<>();
   private final LongOpenHashSet placed = new LongOpenHashSet();

   static ExcavationData get(ServerLevel level) {
      return (ExcavationData)level.getDataStorage().computeIfAbsent(ExcavationData::load, ExcavationData::new, "pixelhewn_excavation");
   }

   ExcavationData.Shell shell(BlockPos pos, BlockState state) {
      ExcavationData.Shell shell = this.shells.get(pos.asLong());
      if (shell == null || shell.state.getBlock() != state.getBlock()) {
         shell = new ExcavationData.Shell(state, new BitSet());
         this.shells.put(pos.asLong(), shell);
      } else if (shell.state != state) {
         shell.state = state;
         this.setDirty();
      }

      return shell;
   }

   boolean placed(BlockPos pos) {
      return this.placed.contains(pos.asLong());
   }

   void markPlaced(BlockPos pos, boolean record) {
      boolean changed = record ? this.placed.add(pos.asLong()) : this.placed.remove(pos.asLong());
      if (this.shells.remove(pos.asLong()) != null || changed) {
         this.setDirty();
      }
   }

   public CompoundTag save(CompoundTag tag) {
      ListTag list = new ListTag();
      this.shells.forEach((pos, shell) -> {
         if (!shell.pixels.isEmpty()) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Pos", pos);
            entry.put("Block", NbtUtils.writeBlockState(shell.state));
            entry.putLongArray("Pixels", shell.pixels.toLongArray());
            list.add(entry);
         }
      });
      tag.put("Shells", list);
      tag.putLongArray("Placed", this.placed.toLongArray());
      return tag;
   }

   private static ExcavationData load(CompoundTag tag) {
      ExcavationData data = new ExcavationData();

      for (Tag item : tag.getList("Shells", 10)) {
         CompoundTag entry = (CompoundTag)item;
         BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry.getCompound("Block"));
         BitSet pixels = BitSet.valueOf(entry.getLongArray("Pixels"));
         if (!state.isAir() && pixels.length() <= Direction.values().length * 256) {
            data.shells.put(entry.getLong("Pos"), new ExcavationData.Shell(state, pixels));
         }
      }

      for (long pos : tag.getLongArray("Placed")) {
         data.placed.add(pos);
      }

      return data;
   }

   static final class Shell {
      BlockState state;
      final BitSet pixels;

      Shell(BlockState state, BitSet pixels) {
         this.state = state;
         this.pixels = pixels;
      }

      BitSet cut(VoxelGrid.Stroke stroke, Direction face) {
         int base = face.get3DDataValue() * 256;
         BitSet chips = new BitSet(4096);

         for (int v = stroke.v(); v < stroke.v() + stroke.height(); v++) {
            for (int u = stroke.u(); u < stroke.u() + stroke.width(); u++) {
               if (stroke.includes(u - stroke.u(), v - stroke.v())) {
                  int index = base + v * 16 + u;
                  if (!this.pixels.get(index)) {
                     this.pixels.set(index);
                     chips.set(VoxelGrid.index(face, stroke.plane(), u, v));
                  }
               }
            }
         }

         return chips;
      }
   }
}
