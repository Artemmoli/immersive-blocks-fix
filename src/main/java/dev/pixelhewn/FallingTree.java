package dev.pixelhewn;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

final class FallingTree extends Entity {
   static final int FALL_TICKS = 39;
   private static final EntityDataAccessor<CompoundTag> PAYLOAD = SynchedEntityData.defineId(FallingTree.class, EntityDataSerializers.COMPOUND_TAG);
   private static final EntityDataAccessor<Integer> START = SynchedEntityData.defineId(FallingTree.class, EntityDataSerializers.INT);
   private List<FallingTree.Piece> pieces = List.of();
   private float heading;

   FallingTree(EntityType<? extends FallingTree> type, Level level) {
      super(type, level);
      this.noPhysics = true;
      this.setNoGravity(true);
   }

   void configure(BlockPos origin, List<FallingTree.Piece> parts, double direction) {
      this.setPos((double)origin.getX() + 0.5, (double)origin.getY(), (double)origin.getZ() + 0.5);
      CompoundTag payload = new CompoundTag();
      payload.putFloat("Heading", (float)Math.round(direction / (float) (Math.PI / 2)) * (float) (Math.PI / 2));
      ListTag shape = new ListTag();

      for (FallingTree.Piece piece : parts) {
         CompoundTag item = new CompoundTag();
         item.put("Block", NbtUtils.writeBlockState(piece.state));
         item.putLong("Offset", piece.offset.asLong());
         shape.add(item);
      }

      payload.put("Pieces", shape);
      this.entityData.set(PAYLOAD, payload);
      this.entityData.set(START, (int)this.level().getGameTime());
   }

   List<FallingTree.Piece> pieces() {
      return this.pieces;
   }

   float heading() {
      return this.heading;
   }

   float angle(float partialTick) {
      float time = (float)((int)this.level().getGameTime() - (Integer)this.entityData.get(START)) + partialTick;
      if (time < 8.0F) {
         return Mth.sin(time * 0.62F) * 0.038F * Mth.clamp(time / 8.0F, 0.0F, 1.0F);
      } else {
         float fall = Mth.clamp((time - 8.0F) / 31.0F, 0.0F, 1.0F);
         return fall * fall * (float) (Math.PI / 2);
      }
   }

   protected void defineSynchedData() {
      this.entityData.define(PAYLOAD, new CompoundTag());
      this.entityData.define(START, 0);
   }

   public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
      super.onSyncedDataUpdated(key);
      if (PAYLOAD.equals(key)) {
         CompoundTag payload = (CompoundTag)this.entityData.get(PAYLOAD);
         this.heading = payload.getFloat("Heading");
         List<FallingTree.Piece> model = new ArrayList<>();

         for (Tag value : payload.getList("Pieces", 10)) {
            CompoundTag entry = (CompoundTag)value;
            BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry.getCompound("Block"));
            if (!state.isAir()) {
               model.add(new FallingTree.Piece(BlockPos.of(entry.getLong("Offset")), state));
            }
         }

         this.pieces = List.copyOf(model);
      }
   }

   public void tick() {
      super.tick();
      if (this.level() instanceof ServerLevel server) {
         int age = (int)server.getGameTime() - (Integer)this.entityData.get(START);
         if (age >= 39) {
            this.land(server);
         } else if ((age == 10 || age == 24) && !this.pieces.isEmpty()) {
            BlockState trunk = this.pieces.get(0).state;
            server.playSound(
               null,
               this.blockPosition(),
               trunk.getSoundType(server, this.blockPosition(), this).getHitSound(),
               SoundSource.BLOCKS,
               age == 10 ? 0.54F : 0.87F,
               age == 10 ? 0.68F : 0.49F
            );
         }
      }
   }

   private void land(ServerLevel level) {
      AABB landingZone = this.getBoundingBox().inflate(25.0, 8.0, 25.0);
      List<LivingEntity> victims = level.getEntitiesOfClass(LivingEntity.class, landingZone);

      for (FallingTree.Piece piece : this.pieces) {
         Vec3 impact = this.landingPoint(piece.offset);
         BlockPos output = this.loadedLanding(level, impact);
         if (piece.state.is(BlockTags.LOGS)) {
            BlockState fallen = this.fallenState(piece.state);
            Vec3 position = this.landingOrigin(level, impact);
            if (!MaterialPiece.spawn(
               level, fallen, new VoxelGrid(new long[0]), position, new Vec3(0.0, -0.05, 0.0), new ItemStack(piece.state.getBlock().asItem()), false
            )) {
               Block.dropResources(piece.state, level, output);
            }

            victims.removeIf(victim -> {
               if (victim.distanceToSqr(impact.x, impact.y, impact.z) > 2.3) {
                  return false;
               } else {
                  victim.hurt(level.damageSources().fallingBlock(this), 6.0F);
                  return true;
               }
            });
         }

         if (level.random.nextInt(3) == 0) {
            level.sendParticles(
               new BlockParticleOption(ParticleTypes.BLOCK, piece.state),
               (double)output.getX() + 0.5,
               (double)output.getY() + 0.25,
               (double)output.getZ() + 0.5,
               7,
               0.28,
               0.15,
               0.28,
               0.13
            );
         }
      }

      if (!this.pieces.isEmpty()) {
         FallingTree.Piece trunk = this.pieces.get(0);
         BlockPos pos = this.blockPosition();
         level.playSound(null, pos, trunk.state.getSoundType(level, pos, this).getBreakSound(), SoundSource.BLOCKS, 1.65F, 0.63F);
      }

      this.discard();
   }

   private Vec3 landingPoint(BlockPos offset) {
      double x = Math.cos((double)this.heading);
      double z = Math.sin((double)this.heading);
      double sideways = -z * (double)offset.getX() + x * (double)offset.getZ();
      double height = -x * (double)offset.getX() - z * (double)offset.getZ();
      double extent = (double)offset.getY() + 0.5;
      return new Vec3(this.getX() + extent * x - sideways * z, this.getY() + height, this.getZ() + extent * z + sideways * x);
   }

   private BlockState fallenState(BlockState state) {
      if (!state.hasProperty(RotatedPillarBlock.AXIS)) {
         return state;
      } else {
         Axis grain = (Axis)state.getValue(RotatedPillarBlock.AXIS);
         Axis horizontal = Math.abs(Math.cos((double)this.heading)) > 0.5 ? Axis.X : Axis.Z;
         return (BlockState)state.setValue(RotatedPillarBlock.AXIS, grain == Axis.Y ? horizontal : (grain == horizontal ? Axis.Y : grain));
      }
   }

   private Vec3 landingOrigin(ServerLevel level, Vec3 impact) {
      Vec3 origin = impact.subtract(0.5, 0.5, 0.5);
      BlockPos corner = BlockPos.containing(impact);
      if (!level.isLoaded(corner) || level.isOutsideBuildHeight(corner) || !level.getWorldBorder().isWithinBounds(corner)) {
         origin = Vec3.atLowerCornerOf(this.blockPosition()).add(0.0, 1.0, 0.0);
      }

      for (int i = 0; i < 10 && level.getBlockCollisions(null, VoxelGrid.UNIT.move(origin).deflate(0.001)).iterator().hasNext(); i++) {
         origin = origin.add(0.0, 1.0, 0.0);
      }

      return origin;
   }

   private BlockPos loadedLanding(ServerLevel level, Vec3 impact) {
      BlockPos pos = BlockPos.containing(impact);
      if (level.isLoaded(pos) && !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos)) {
         for (int i = 0; i < 8 && level.getBlockState(pos).isCollisionShapeFullBlock(level, pos); i++) {
            pos = pos.above();
         }

         return pos;
      } else {
         return this.blockPosition();
      }
   }

   protected void readAdditionalSaveData(CompoundTag tag) {
      this.entityData.set(PAYLOAD, tag.getCompound("Tree"));
      int age = Mth.clamp(tag.getInt("Age"), 0, 39);
      this.entityData.set(START, (int)this.level().getGameTime() - age);
   }

   protected void addAdditionalSaveData(CompoundTag tag) {
      tag.put("Tree", (Tag)this.entityData.get(PAYLOAD));
      tag.putInt("Age", (int)this.level().getGameTime() - (Integer)this.entityData.get(START));
   }

   public Packet<ClientGamePacketListener> getAddEntityPacket() {
      return NetworkHooks.getEntitySpawningPacket(this);
   }

   public AABB getBoundingBoxForCulling() {
      return this.getBoundingBox().inflate(22.0);
   }

   static record Piece(BlockPos offset, BlockState state) {
   }
}
