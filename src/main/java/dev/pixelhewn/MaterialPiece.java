package dev.pixelhewn;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.NetworkEvent.Context;

final class MaterialPiece extends Entity {
   private static final int PICKUP_TICKS = 11;
   private static final int FORMAT_VERSION = 2;
   private static final EntityDataAccessor<CompoundTag> GEOMETRY = SynchedEntityData.defineId(MaterialPiece.class, EntityDataSerializers.COMPOUND_TAG);
   private static final EntityDataAccessor<Boolean> RESTING = SynchedEntityData.defineId(MaterialPiece.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Integer> COLLECTOR = SynchedEntityData.defineId(MaterialPiece.class, EntityDataSerializers.INT);
   BlockState original = Blocks.OAK_LOG.defaultBlockState();
   VoxelGrid grid = new VoxelGrid(new long[0]);
   BitSet soot = new BitSet();
   int revision;
   private ItemStack reward = ItemStack.EMPTY;
   private boolean cutToSize;
   private boolean fallingBlock;
   private CompoundTag blockData;
   private ServerPlayer fallActor;
   private boolean placed;
   private int bounces;
   private MiningMaterial material;
   private boolean sliding;
   private Vec3 launchPoint = Vec3.ZERO;
   private int pickupAge;
   private ServerPlayer pickupPlayer;
   private int settleFailures;
   private boolean legacy;
   private int interpolationSteps;
   private Vec3 interpolationTarget = Vec3.ZERO;

   MaterialPiece(EntityType<? extends MaterialPiece> type, Level level) {
      super(type, level);
      this.setNoGravity(true);
   }

   static boolean spawn(ServerLevel level, BlockState state, VoxelGrid grid, Vec3 origin, Vec3 motion, ItemStack reward, boolean ready) {
      return spawnTracked(level, state, grid, origin, motion, reward, ready) != null;
   }

   static MaterialPiece spawnTracked(ServerLevel level, BlockState state, VoxelGrid grid, Vec3 origin, Vec3 motion, ItemStack reward, boolean ready) {
      MaterialPiece piece = new MaterialPiece((EntityType<? extends MaterialPiece>)Pixelhewn.PIECE.get(), level);
      piece.show(state, grid, ready);
      piece.setPos(origin);
      piece.setDeltaMovement(motion);
      piece.reward = reward.copy();
      return level.addFreshEntity(piece) ? piece : null;
   }

   static void beginBlockFall(ServerLevel level, BlockPos pos, CarvedBlock.Data data) {
      ArrayList<MaterialPiece> bodies = new ArrayList<>();

      for (CarvedBlock.Layer layer : data.layers()) {
         MaterialPiece piece = spawnFalling(level, null, pos, layer.state(), layer.grid(), layer.sourceSize(), layer.share());
         if (piece == null) {
            bodies.forEach(Entity::discard);
            return;
         }

         piece.charPixels(data.soot);
         bodies.add(piece);
      }

      if (!level.removeBlock(pos, false)) {
         bodies.forEach(Entity::discard);
      }
   }

   static MaterialPiece spawnFalling(
      ServerLevel level, ServerPlayer actor, BlockPos pos, BlockState state, VoxelGrid grid, int originalSize, int share
   ) {
      MaterialPiece piece = new MaterialPiece((EntityType<? extends MaterialPiece>)Pixelhewn.PIECE.get(), level);
      piece.fallingBlock = true;
      piece.fallActor = actor;
      piece.blockData = new CompoundTag();
      piece.blockData.putInt("OriginalCells", originalSize);
      piece.blockData.putInt("Share", Math.max(0, share));
      piece.blockData.putInt("PieceCells", Math.max(1, grid.count()));
      piece.show(state, grid, false);
      piece.setPos(Vec3.atLowerCornerOf(pos));
      return level.addFreshEntity(piece) ? piece : null;
   }

   void placed() {
      this.placed = true;
      this.show(this.original, this.grid, this.cutToSize);
   }

   void charPixels(BitSet marks) {
      if (!marks.isEmpty()) {
         this.soot = this.grid.cells();
         this.soot.and(marks);
         if (!this.soot.isEmpty()) {
            this.show(this.original, this.grid, this.cutToSize);
         }
      }
   }

   private void show(BlockState state, VoxelGrid shape, boolean ready) {
      CompoundTag tag = new CompoundTag();
      tag.put("Block", NbtUtils.writeBlockState(state));
      tag.putLongArray("Removed", shape.save());
      tag.putBoolean("Ready", ready);
      tag.putBoolean("FallingBlock", this.fallingBlock);
      tag.putBoolean("Placed", this.placed);
      if (!this.soot.isEmpty()) {
         tag.putLongArray("Soot", this.soot.toLongArray());
      }

      this.entityData.set(GEOMETRY, tag);
   }

   boolean cutToSize() {
      return this.cutToSize;
   }

   boolean ready() {
      return this.cutToSize && this.resting() && (Integer)this.entityData.get(COLLECTOR) == 0;
   }

   boolean resting() {
      return (Boolean)this.entityData.get(RESTING);
   }

   boolean collecting() {
      return (Integer)this.entityData.get(COLLECTOR) != 0;
   }

   protected void defineSynchedData() {
      this.entityData.define(GEOMETRY, new CompoundTag());
      this.entityData.define(RESTING, false);
      this.entityData.define(COLLECTOR, 0);
   }

   public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
      super.onSyncedDataUpdated(key);
      if (GEOMETRY.equals(key)) {
         CompoundTag tag = (CompoundTag)this.entityData.get(GEOMETRY);
         BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Block"));
         if (!state.isAir()) {
            this.original = state;
         }

         this.material = null;
         this.grid = new VoxelGrid(tag.getLongArray("Removed"));
         this.soot = BitSet.valueOf(tag.getLongArray("Soot"));
         this.cutToSize = tag.getBoolean("Ready");
         this.fallingBlock = tag.getBoolean("FallingBlock");
         this.placed = tag.getBoolean("Placed");
         this.revision++;
         this.reapplyPosition();
      }
   }

   protected AABB makeBoundingBox() {
      return this.grid != null && !this.grid.shape().isEmpty()
         ? this.grid.shape().bounds().move(this.getX(), this.getY(), this.getZ())
         : super.makeBoundingBox();
   }

   boolean solidPiece() {
      return !this.collecting() && !this.isRemoved() && this.grid.count() > 0;
   }

   public boolean canBeCollidedWith() {
      return this.placed && this.resting() && this.solidPiece();
   }

   private List<VoxelShape> nearbyShapes(ServerLevel level, Vec3 motion) {
      AABB swept = this.getBoundingBox().expandTowards(motion).inflate(0.002);
      return level.getEntitiesOfClass(MaterialPiece.class, swept, piece -> piece != this && piece.solidPiece())
         .stream()
         .filter(piece -> !this.getBoundingBox().deflate(0.001).intersects(piece.getBoundingBox().deflate(0.001)))
         .map(piece -> Shapes.create(piece.getBoundingBox()))
         .toList();
   }

   private void clearOverlap(ServerLevel level) {
      AABB own = this.getBoundingBox();

      for (MaterialPiece piece : level.getEntitiesOfClass(
         MaterialPiece.class, own.deflate(0.001), piecex -> piecex != this && piecex.solidPiece() && piecex.getId() < this.getId()
      )) {
         AABB other = piece.getBoundingBox();
         if (own.deflate(0.001).intersects(other)) {
            double dx = own.getCenter().x >= other.getCenter().x ? other.maxX - own.minX : other.minX - own.maxX;
            double dz = own.getCenter().z >= other.getCenter().z ? other.maxZ - own.minZ : other.minZ - own.maxZ;
            double dy = other.maxY - own.minY;
            Vec3 slide = Math.abs(dx) < Math.abs(dz) ? new Vec3(dx + Math.copySign(0.003, dx), 0.0, 0.0) : new Vec3(0.0, 0.0, dz + Math.copySign(0.003, dz));
            Vec3 lift = new Vec3(0.0, dy + 0.003, 0.0);
            if (dy < slide.length()) {
               Vec3 swap = slide;
               slide = lift;
               lift = swap;
            }

            for (Vec3 shift : new Vec3[]{slide, lift}) {
               AABB room = own.move(shift).deflate(0.001);
               if (!level.getBlockCollisions(this, room).iterator().hasNext() && level.getEntitiesOfClass(MaterialPiece.class, room, p -> p != this && p.solidPiece()).isEmpty()) {
                  this.setPos(this.position().add(shift));
                  return;
               }
            }
         }
      }
   }

   public void tick() {
      super.tick();
      if (!(this.level() instanceof ServerLevel server)) {
         if (this.interpolationSteps > 0) {
            this.setPos(this.position().lerp(this.interpolationTarget, 1.0 / (double)this.interpolationSteps));
            this.interpolationSteps--;
         }
      } else if (this.grid.count() == 0 || this.getY() < (double)(server.getMinBuildHeight() - 12)) {
         this.discard();
      } else if (this.legacy) {
         this.legacy = false;
         if (!this.placed) {
            this.discard();
         }
      } else if (!this.placed && !this.fallingBlock && this.reward.isEmpty()) {
         this.discard();
      } else if (this.collecting()) {
         this.flyToPlayer(server);
      } else if (!this.resting() || (this.tickCount + this.getId()) % 5 == 0) {
         if (this.fallingBlock) {
            this.fallVoxelBody(server);
         } else {
            if (this.material == null) {
               this.material = MiningMaterial.of(this.original, this.level(), this.blockPosition());
            }

            this.clearOverlap(server);
            Vec3 motion = this.getDeltaMovement().add(0.0, -0.055, 0.0);
            Vec3 movement = Entity.collideBoundingBox(this, motion, this.getBoundingBox(), server, this.nearbyShapes(server, motion));
            this.setPos(this.position().add(movement));
            boolean grounded = motion.y < 0.0 && movement.y > motion.y + 1.0E-5;
            if (grounded && !this.resting() && !this.sliding && (motion.y < -0.15 || this.bounces == 0)) {
               server.playSound(
                  null,
                  this.blockPosition(),
                  this.original.getSoundType(server, this.blockPosition(), this).getStepSound(),
                  SoundSource.BLOCKS,
                  (float)Mth.clamp(0.13 + (double)this.grid.count() / 1400.0 + -motion.y * 0.25, 0.15, 0.75),
                  this.material.pitch * (this.grid.count() > 280 ? 0.81F : 1.05F)
               );
               Vec3 impact = this.getBoundingBox().getCenter();
               server.sendParticles(
                  new BlockParticleOption(ParticleTypes.BLOCK, this.original),
                  impact.x,
                  this.getBoundingBox().minY,
                  impact.z,
                  8,
                  0.2,
                  0.05,
                  0.2,
                  0.1
               );
            }

            double dx = Math.abs(movement.x - motion.x) < 1.0E-5 ? motion.x : -motion.x * this.material.bounce;
            double dz = Math.abs(movement.z - motion.z) < 1.0E-5 ? motion.z : -motion.z * this.material.bounce;
            if (grounded && this.cutToSize && motion.y < -0.16 && this.bounces < 2 && this.material.bounce > 0.2) {
               this.bounces++;
               this.sliding = false;
               this.setDeltaMovement(new Vec3(dx * 0.62, Math.min(0.24, -motion.y * this.material.bounce), dz * 0.62));
            } else {
               this.sliding = grounded && dx * dx + dz * dz > 0.0011;
               this.entityData.set(RESTING, grounded && !this.sliding);
               if (this.sliding) {
                  this.setDeltaMovement(new Vec3(dx * this.material.friction, 0.0, dz * this.material.friction));
               } else if (grounded) {
                  this.setDeltaMovement(Vec3.ZERO);
               } else {
                  double y = Math.abs(movement.y - motion.y) < 1.0E-5 ? motion.y : 0.0;
                  this.setDeltaMovement(new Vec3(dx * 0.94, Math.max(-0.85, y), dz * 0.94));
               }
            }
         }
      }
   }

   private void fallVoxelBody(ServerLevel level) {
      int current = Mth.floor(this.getY() * 16.0 + 0.001);
      double speed = Math.min(0.88, -this.getDeltaMovement().y + 0.058);
      int wanted = Math.max(1, Mth.floor(speed * 16.0 + 0.5));
      int travel = PixelGravity.clearance(level, this.blockPosition(), current, this.grid, wanted);
      this.setPos(this.getX(), (double)(current - travel) / 16.0, this.getZ());
      if (travel == wanted) {
         this.entityData.set(RESTING, false);
         this.setDeltaMovement(0.0, -speed, 0.0);
      } else {
         boolean wasResting = this.resting();
         int sourceSize = this.sourceSize();
         if (!wasResting) {
            PixelGravity.impact(level, this, speed);
            if (speed > 0.27 && this.grid.count() >= 500) {
               int damage = Mth.clamp((int)((double)this.grid.count() / 600.0 + speed * 8.0), 2, 12);

               for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.02), target -> target.isAlive() && !target.isSpectator())) {
                  entity.hurt(level.damageSources().fallingBlock(this), (float)damage);
               }
            }
         }

         if (PixelGravity.settle(level, this, current - travel, sourceSize, this.fallActor)) {
            this.discard();
         } else if (++this.settleFailures >= 3) {
            this.makeCollectible(level);
         } else {
            this.entityData.set(RESTING, true);
            this.setDeltaMovement(Vec3.ZERO);
         }
      }
   }

   private int sourceSize() {
      return this.blockData == null ? 4096 : Math.max(1, this.blockData.getInt("OriginalCells"));
   }

   private int pieceCells() {
      if (this.blockData != null && this.blockData.contains("PieceCells")) {
         return Math.max(1, this.blockData.getInt("PieceCells"));
      } else {
         return this.sourceSize();
      }
   }

   int sourceShare() {
      if (this.blockData == null) {
         return CarvedBlock.Layer.FULL_SHARE;
      } else {
         return this.blockData.contains("Share")
            ? Math.max(0, this.blockData.getInt("Share"))
            : CarvedBlock.Layer.FULL_SHARE;
      }
   }

   private void makeCollectible(ServerLevel level) {
      int size = this.sourceSize();
      if (this.reward.isEmpty()) {
         this.reward = MiningChips.shareReward(level, null, this.original, size, true, this.blockPosition(), this.sourceShare());
      }

      if (this.reward.isEmpty()) {
         this.discard();
         return;
      }

      this.fallingBlock = false;
      this.settleFailures = 0;
      this.cutToSize = true;
      this.show(this.original, this.grid, true);
      this.entityData.set(RESTING, true);
      this.setDeltaMovement(Vec3.ZERO);
   }

   public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
      this.interpolationTarget = new Vec3(x, y, z);
      this.interpolationSteps = teleport ? 0 : 2;
      if (teleport) {
         this.setPos(this.interpolationTarget);
      }
   }

   VoxelGrid.Stroke chopStroke(BlockHitResult hit, Player player) {
      Mining.Profile profile = Mining.profile(player, this.original, this.level(), this.blockPosition());
      boolean vertical = player.isShiftKeyDown();
      int bite = Math.min(profile.width(), profile.height());
      VoxelGrid.Stroke aim = VoxelGrid.aim(hit, VoxelGrid.UNIT, vertical ? bite : 16, vertical ? 16 : bite, profile.blade());
      int u = vertical ? Mth.clamp(aim.u(), 2, 16 - bite - 2) : 0;
      int v = vertical ? 0 : Mth.clamp(aim.v(), 2, 16 - bite - 2);
      return this.grid.firstSolidPlane(new VoxelGrid.Stroke(u, v, aim.plane(), aim.width(), aim.height(), aim.blade()), hit.getDirection());
   }

   void chop(ServerLevel level, ServerPlayer player, BlockHitResult hit) {
      ItemStack axe = player.getMainHandItem();
      if (!this.cutToSize && !this.collecting() && this.resting() && Mining.axe(axe)) {
         int depth = Mth.clamp(Mining.profile(player, this.original, level, this.blockPosition()).depth(), 5, 9);
         VoxelGrid cut = new VoxelGrid(this.grid.save());
         BitSet removed = cut.cut(this.chopStroke(hit, player), hit.getDirection(), depth);
         if (!removed.isEmpty()) {
            int size = this.sourceSize();
            boolean finished = VoxelGrid.spent(cut, this.pieceCells());
            if (finished) {
               this.reward = MiningChips.shareReward(
                  level, player, this.original, size, true, this.blockPosition(), this.sourceShare()
               );
            }

            if (finished && this.reward.isEmpty()) {
               this.discard();
            } else if (finished && cut.count() < 24) {
               MiningChips.spawnReward(
                  level, player, this.original, removed, this.position(), hit.getDirection(), this.reward.copy()
               );
               this.discard();
            } else if (finished) {
               this.show(this.original, cut, true);
               this.cutToSize = true;
            } else {
               this.show(this.original, cut, false);
               this.cutToSize = false;
            }

            Vec3 impact = hit.getLocation().add(this.position());
            level.sendParticles(
               new BlockParticleOption(ParticleTypes.BLOCK, this.original), impact.x, impact.y, impact.z, 16, 0.09, 0.1, 0.09, 0.13
            );
            level.playSound(
               null,
               this.blockPosition(),
               this.original.getSoundType(level, this.blockPosition(), player).getHitSound(),
               SoundSource.BLOCKS,
               0.85F,
               finished ? 0.72F : 0.97F
            );
            player.swing(InteractionHand.MAIN_HAND, true);
            BlockPos origin = BlockPos.containing(this.position());
            Vec3 offset = this.position().subtract(Vec3.atLowerCornerOf(origin));
            StrikeFX.send(
               level,
               player,
               origin,
               VoxelGrid.bounds(this.chopStroke(hit, player), hit.getDirection(), VoxelGrid.UNIT).move(offset),
               hit.getDirection(),
               removed.cardinality(),
               false,
               Mining.profile(player, this.original, level, this.blockPosition()).blade(),
               MiningMaterial.TIMBER
            );
            if (axe.isDamageableItem() && !player.isCreative()) {
               Mining.damageTool(player, axe, 1);
            }
         }
      }
   }

   boolean beginPickup(ServerPlayer player) {
      if (this.ready() && !this.reward.isEmpty()) {
         Inventory inventory = player.getInventory();
         if (!player.isCreative() && inventory.getSlotWithRemainingSpace(this.reward) < 0 && inventory.getFreeSlot() < 0) {
            return false;
         } else {
            this.pickupAge = 0;
            this.pickupPlayer = player;
            this.launchPoint = this.position();
            this.entityData.set(COLLECTOR, player.getId());
            this.entityData.set(RESTING, false);
            this.setDeltaMovement(Vec3.ZERO);
            return true;
         }
      } else {
         return false;
      }
   }

   int gather(ServerPlayer player) {
      int started = this.beginPickup(player) ? 1 : 0;
      if (started != 0 && player.isShiftKeyDown()) {
         ServerLevel level = player.serverLevel();
         Vec3 middle = this.getBoundingBox().getCenter();
         Vec3 eyes = player.getEyePosition();
         double reach = player.getBlockReach();
         List<MaterialPiece> nearby = level.getEntitiesOfClass(
            MaterialPiece.class,
            this.getBoundingBox().inflate(2.75),
            piecex -> piecex != this && piecex.ready() && !piecex.reward.isEmpty() && piecex.getBoundingBox().getCenter().distanceToSqr(middle) <= 7.5625
         );
         nearby.sort(Comparator.comparingDouble(piecex -> piecex.getBoundingBox().getCenter().distanceToSqr(middle)));

         for (MaterialPiece piece : nearby) {
            if (started >= 7) {
               break;
            }

            Vec3 center = piece.getBoundingBox().getCenter();
            BlockPos contact = BlockPos.containing(center);
            if (!(eyes.distanceToSqr(center) > reach * reach)
               && level.getWorldBorder().isWithinBounds(contact)
               && level.mayInteract(player, contact)
               && !player.blockActionRestricted(level, contact, player.gameMode.getGameModeForPlayer())
               && level.clip(new ClipContext(eyes, center, Block.COLLIDER, Fluid.NONE, player)).getType() == Type.MISS
               && piece.beginPickup(player)) {
               started++;
            }
         }

         return started;
      } else {
         return started;
      }
   }

   private void flyToPlayer(ServerLevel level) {
      ServerPlayer player = this.pickupPlayer;
      if (player != null && player.level() == level && player.isAlive() && !player.isRemoved() && !(player.distanceToSqr(this) > 256.0)) {
         double fraction = (double)(++this.pickupAge) / 11.0;
         Vec3 center = this.grid.shape().bounds().getCenter();
         Vec3 destination = player.position().add(0.0, (double)player.getEyeHeight() * 0.72, 0.0).subtract(center);
         double eased = Mth.clamp(fraction * fraction * (3.0 - 2.0 * fraction), 0.0, 1.0);
         this.setPos(this.launchPoint.lerp(destination, eased).add(0.0, Math.sin(Mth.clamp(fraction, 0.0, 1.0) * Math.PI) * 0.35, 0.0));
         if (this.pickupAge >= 11) {
            int before = this.reward.getCount();
            player.getInventory().add(this.reward);
            if (this.reward.getCount() != before) {
               level.playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.26F, 1.18F + level.random.nextFloat() * 0.24F);
            }

            this.cancelPickup();
            if (this.reward.isEmpty()) {
               this.discard();
            } else {
               this.setPos(this.launchPoint);
               this.setDeltaMovement(Vec3.ZERO);
            }
         }
      } else {
         this.cancelPickup();
      }
   }

   private void cancelPickup() {
      this.pickupPlayer = null;
      this.entityData.set(COLLECTOR, 0);
   }

   protected void readAdditionalSaveData(CompoundTag tag) {
      this.entityData.set(GEOMETRY, tag.getCompound("Wood"));
      this.entityData.set(RESTING, tag.getBoolean("OnFloor"));
      this.reward = ItemStack.of(tag.getCompound("Reward"));
      this.blockData = tag.contains("BlockData", 10) ? tag.getCompound("BlockData") : null;
      this.legacy = tag.getInt("Format") < FORMAT_VERSION;
   }

   protected void addAdditionalSaveData(CompoundTag tag) {
      tag.put("Wood", (Tag)this.entityData.get(GEOMETRY));
      tag.putBoolean("OnFloor", this.resting());
      tag.put("Reward", this.reward.save(new CompoundTag()));
      tag.putInt("Format", FORMAT_VERSION);
      if (this.blockData != null) {
         tag.put("BlockData", this.blockData);
      }
   }

   public Packet<ClientGamePacketListener> getAddEntityPacket() {
      return NetworkHooks.getEntitySpawningPacket(this);
   }

   static MaterialPiece.Target target(Player player, double reach, HitResult obstruction) {
      Vec3 origin = player.getEyePosition();
      Vec3 end = origin.add(player.getLookAngle().scale(reach));
      double nearest = obstruction != null && obstruction.getType() != Type.MISS
         ? Math.min(reach * reach, origin.distanceToSqr(obstruction.getLocation()))
         : reach * reach;
      MaterialPiece.Target target = null;

      for (MaterialPiece piece : player.level()
         .getEntitiesOfClass(
            MaterialPiece.class,
            new AABB(origin, end).inflate(0.18),
            candidate -> !candidate.fallingBlock && !candidate.collecting() && candidate.grid.count() > 0
         )) {
         Vec3 anchor = piece.position();
         BlockHitResult hit = piece.grid.shape().clip(origin.subtract(anchor), end.subtract(anchor), BlockPos.ZERO);
         if (hit == null && piece.ready()) {
            hit = Shapes.create(piece.grid.shape().bounds().inflate(0.07)).clip(origin.subtract(anchor), end.subtract(anchor), BlockPos.ZERO);
         }

         if (hit != null) {
            double distance = origin.distanceToSqr(hit.getLocation().add(anchor));
            if (distance <= nearest) {
               nearest = distance;
               target = new MaterialPiece.Target(piece, hit);
            }
         }
      }

      return target;
   }

   static void registerPackets() {
      Pixelhewn.NETWORK
         .registerMessage(
            2,
            MaterialPiece.Click.class,
            MaterialPiece.Click::encode,
            MaterialPiece.Click::decode,
            MaterialPiece.Click::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
         );
   }

   static record Click(int id, boolean pickup) {
      void encode(FriendlyByteBuf buffer) {
         buffer.writeVarInt(this.id);
         buffer.writeBoolean(this.pickup);
      }

      static MaterialPiece.Click decode(FriendlyByteBuf buffer) {
         return new MaterialPiece.Click(buffer.readVarInt(), buffer.readBoolean());
      }

      void handle(Supplier<Context> packet) {
         Context context = packet.get();
         context.enqueueWork(
            () -> {
               ServerPlayer player = context.getSender();
               if (player != null && player.isAlive() && !player.isSpectator() && Mining.allowRequest(player)) {
                  double reach = player.getBlockReach();
                  MaterialPiece.Target target = MaterialPiece.target(player, reach, player.pick(reach, 1.0F, false));
                  if (target != null && target.piece.getId() == this.id) {
                     MaterialPiece piece = target.piece;
                     ServerLevel level = player.serverLevel();
                     BlockPos contact = BlockPos.containing(target.hit.getLocation().add(piece.position()));
                     if (!player.blockActionRestricted(level, contact, player.gameMode.getGameModeForPlayer()) && level.mayInteract(player, contact)) {
                        if (this.pickup) {
                           if (piece.gather(player) == 0 && piece.ready()) {
                              player.displayClientMessage(Component.translatable("status.pixelhewn.inventory_full"), true);
                           }
                        } else if (!piece.cutToSize
                           && Mining.axe(player.getMainHandItem())
                           && Mining.cooldown(player, Mining.profile(player, piece.original, level, contact).delay())
                           && Mining.permits(level, player, contact, piece.original)) {
                           piece.chop(level, player, target.hit);
                        }
                     }
                  }
               }
            }
         );
         context.setPacketHandled(true);
      }
   }

   static record Target(MaterialPiece piece, BlockHitResult hit) {
   }
}
