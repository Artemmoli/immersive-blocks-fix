package dev.pixelhewn;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup.RegistryLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class CarvedBlock extends Block implements EntityBlock {
   CarvedBlock(Properties properties) {
      super(properties);
   }

   public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
      return new CarvedBlock.Data(pos, state);
   }

   public RenderShape getRenderShape(BlockState state) {
      return RenderShape.INVISIBLE;
   }

   public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
      return level.getBlockEntity(pos) instanceof CarvedBlock.Data data ? data.grid.shape() : Shapes.block();
   }

   public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moving) {
      if (!level.isClientSide
         && from.equals(pos.below())
         && level.getBlockEntity(pos) instanceof CarvedBlock.Data data
         && data.original.getBlock() instanceof FallingBlock) {
         level.scheduleTick(pos, this, 2);
      }
   }

   public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
      if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data) {
         if (data.original.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()))) {
            MaterialPiece.beginBlockFall(level, pos, data);
         } else if (data.burningUntil != 0L) {
            VoxelFire.tick(level, pos, data);
         }
      }
   }

   public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
      return level.getBlockEntity(pos) instanceof CarvedBlock.Data data ? VoxelFire.flammability(data, level, pos, side, false) : 0;
   }

   public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
      return level.getBlockEntity(pos) instanceof CarvedBlock.Data data ? VoxelFire.flammability(data, level, pos, side, true) : 0;
   }

   public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion blast) {
      if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data) {
         float var10 = 0.0F;

         for (CarvedBlock.Layer layer : data.layers()) {
            if (!layer.state.is((Block)Pixelhewn.CARVED.get())) {
               float fullness = Math.min(1.0F, (float)layer.grid.count() / (float)layer.sourceSize);
               var10 = Math.max(var10, layer.state.getExplosionResistance(level, pos, blast) * (0.36F + 0.64F * fullness));
            }
         }

         return var10;
      } else {
         return super.getExplosionResistance(state, level, pos, blast);
      }
   }

   public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
      return level.getBlockEntity(pos) instanceof CarvedBlock.Data data ? data.original.getBlock().getCloneItemStack(level, pos, data.original) : ItemStack.EMPTY;
   }

   public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof CarvedBlock.Data data) {
         int var6 = data.original.getLightEmission(level, pos);
         return Math.max(data.burningUntil == 0L ? 0 : 8, Mth.ceil((float)(var6 * data.grid.count()) / (float)data.originalCells));
      } else {
         return 0;
      }
   }

   public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
      return 1.0F;
   }

   static final class Data extends BlockEntity {
      BlockState original = Blocks.STONE.defaultBlockState();
      VoxelGrid grid = new VoxelGrid(new long[0]);
      int originalCells = 4096;
      int rewardShare = CarvedBlock.Layer.FULL_SHARE;
      int progressSize = 4096;
      int toolWork;
      int revision;
      final BitSet soot = new BitSet(4096);
      Direction burnFace = Direction.UP;
      long burningUntil;
      private List<CarvedBlock.Layer> extra = List.of();

      Data(BlockPos pos, BlockState state) {
         super((BlockEntityType)Pixelhewn.CARVING.get(), pos, state);
      }

      List<CarvedBlock.Layer> layers() {
         if (this.extra.isEmpty()) {
            return List.of(
               new CarvedBlock.Layer(this.original, this.grid, this.originalCells, this.rewardShare, this.progressSize)
            );
         } else {
            ArrayList<CarvedBlock.Layer> layers = new ArrayList<>(this.extra.size() + 1);
            BitSet base = this.grid.cells();

            for (CarvedBlock.Layer layer : this.extra) {
               base.andNot(layer.grid.cells());
            }

            layers.add(
               new CarvedBlock.Layer(
                  this.original, VoxelGrid.fromCells(base), this.originalCells, this.rewardShare, this.progressSize
               )
            );
            layers.addAll(this.extra);
            return layers;
         }
      }

      void setLayers(List<CarvedBlock.Layer> layers) {
         CarvedBlock.Layer base = layers.get(0);
         this.original = base.state;
         this.originalCells = base.sourceSize;
         this.rewardShare = base.share;
         this.progressSize = base.progressSize;
         this.extra = layers.size() == 1 ? List.of() : List.copyOf(layers.subList(1, layers.size()));
         if (this.extra.isEmpty()) {
            this.grid = base.grid;
         } else {
            BitSet total = base.grid.cells();

            for (CarvedBlock.Layer layer : this.extra) {
               total.or(layer.grid.cells());
            }

            this.grid = VoxelGrid.fromCells(total);
         }
      }

      void update() {
         if (!this.soot.isEmpty()) {
            this.soot.and(this.grid.cells());
         }

         this.revision++;
         this.setChanged();
         if (this.level != null) {
            BlockState state = this.getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, 2);
            this.level.getLightEngine().checkBlock(this.worldPosition);
            if (!this.level.isClientSide && this.original.getBlock() instanceof FallingBlock) {
               this.level.scheduleTick(this.worldPosition, state.getBlock(), 2);
            }
         }
      }

      public void onLoad() {
         if (this.level instanceof ServerLevel server && this.burningUntil != 0L) {
            server.scheduleTick(this.worldPosition, this.getBlockState().getBlock(), 3);
         }
      }

      protected void saveAdditional(CompoundTag tag) {
         super.saveAdditional(tag);
         tag.put("Original", NbtUtils.writeBlockState(this.original));
         tag.putLongArray("Removed", this.grid.save());
         tag.putInt("ToolWork", this.toolWork);
         tag.putInt("OriginalCells", this.originalCells);
         tag.putInt("RewardShare", this.rewardShare);
         tag.putInt("ProgressSize", this.progressSize);
         tag.putInt("MiningProgressVersion", 1);
         if (!this.soot.isEmpty()) {
            tag.putLongArray("Soot", this.soot.toLongArray());
         }

         if (this.burningUntil != 0L) {
            tag.putLong("BurningUntil", this.burningUntil);
            tag.putByte("BurnFace", (byte)this.burnFace.get3DDataValue());
         }

         if (!this.extra.isEmpty()) {
            ListTag extras = new ListTag();

            for (CarvedBlock.Layer layer : this.extra) {
               CompoundTag part = new CompoundTag();
               part.put("State", NbtUtils.writeBlockState(layer.state));
               part.putLongArray("Removed", layer.grid.save());
               part.putInt("SourceSize", layer.sourceSize);
               part.putInt("Share", layer.share);
               part.putInt("ProgressSize", layer.progressSize);
               extras.add(part);
            }

            tag.put("Layers", extras);
         }
      }

      public void load(CompoundTag tag) {
         super.load(tag);
         if (tag.contains("Original") && this.level != null) {
            this.original = NbtUtils.readBlockState(this.level.registryAccess().lookupOrThrow(Registries.BLOCK), tag.getCompound("Original"));
         } else if (tag.contains("Original")) {
            this.original = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Original"));
         }

         this.grid = new VoxelGrid(tag.getLongArray("Removed"));
         this.toolWork = tag.getInt("ToolWork");
         this.originalCells = tag.contains("OriginalCells") ? Math.max(1, tag.getInt("OriginalCells")) : 4096;
         this.rewardShare = tag.contains("RewardShare") ? Math.max(0, tag.getInt("RewardShare")) : CarvedBlock.Layer.FULL_SHARE;
         this.progressSize = tag.contains("ProgressSize") ? Math.max(1, tag.getInt("ProgressSize")) : this.originalCells;
         if (!tag.contains("MiningProgressVersion")) {
            this.progressSize = ExcavationProgress.migrate(this.progressSize, this.originalCells, this.rewardShare);
         }
         this.soot.clear();
         this.soot.or(BitSet.valueOf(tag.getLongArray("Soot")));
         this.soot.and(this.grid.cells());
         this.burningUntil = tag.getLong("BurningUntil");
         this.burnFace = Direction.from3DDataValue(tag.getByte("BurnFace"));
         ArrayList<CarvedBlock.Layer> additions = new ArrayList<>();
         RegistryLookup<Block> blocks = this.level == null
            ? BuiltInRegistries.BLOCK.asLookup()
            : this.level.registryAccess().lookupOrThrow(Registries.BLOCK);

         for (Tag entry : tag.getList("Layers", 10)) {
            CompoundTag part = (CompoundTag)entry;
            BlockState state = NbtUtils.readBlockState(blocks, part.getCompound("State"));
            if (!state.isAir()) {
               int share = part.contains("Share") ? Math.max(0, part.getInt("Share")) : CarvedBlock.Layer.FULL_SHARE;
               int sourceSize = Math.max(1, part.getInt("SourceSize"));
               int progress = part.contains("ProgressSize") ? Math.max(1, part.getInt("ProgressSize")) : sourceSize;
               if (!tag.contains("MiningProgressVersion")) {
                  progress = ExcavationProgress.migrate(progress, sourceSize, share);
               }
               additions.add(
                  new CarvedBlock.Layer(state, new VoxelGrid(part.getLongArray("Removed")), sourceSize, share, progress)
               );
            }
         }

         this.extra = List.copyOf(additions);
         this.revision++;
      }

      public CompoundTag getUpdateTag() {
         return this.saveWithoutMetadata();
      }

      @Nullable
      public ClientboundBlockEntityDataPacket getUpdatePacket() {
         return ClientboundBlockEntityDataPacket.create(this);
      }
   }

   static record Layer(BlockState state, VoxelGrid grid, int sourceSize, int share, int progressSize) {
      static final int FULL_SHARE = 4096;

      Layer(BlockState state, VoxelGrid grid, int sourceSize) {
         this(state, grid, sourceSize, FULL_SHARE, Math.max(1, sourceSize));
      }

      Layer(BlockState state, VoxelGrid grid, int sourceSize, int share) {
         this(state, grid, sourceSize, share, Math.max(1, sourceSize));
      }

      Layer withGrid(VoxelGrid grid) {
         return new Layer(this.state, grid, this.sourceSize, this.share, this.progressSize);
      }
   }
}
