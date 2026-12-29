package dev.pixelhewn;

import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;
import net.minecraftforge.network.PacketDistributor.TargetPoint;

record StrikeFX(BlockPos pos, AABB bounds, Direction normal, int strength, int miner, boolean stuck, VoxelGrid.Blade blade, MiningMaterial material) {
   private static final int BLAST = -2;

   boolean blast() {
      return this.miner == -2;
   }

   static void register() {
      Pixelhewn.NETWORK.registerMessage(1, StrikeFX.class, StrikeFX::encode, StrikeFX::decode, StrikeFX::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
   }

   static void send(
      ServerLevel level,
      ServerPlayer player,
      BlockPos pos,
      AABB bounds,
      Direction face,
      int strength,
      boolean stuck,
      VoxelGrid.Blade blade,
      MiningMaterial material
   ) {
      Pixelhewn.NETWORK
         .send(
            PacketDistributor.NEAR
               .with(() -> new TargetPoint((double)pos.getX() + 0.5, (double)pos.getY() + 0.5, (double)pos.getZ() + 0.5, 36.0, level.dimension())),
            new StrikeFX(pos, bounds, face, strength, player.getId(), stuck, blade, material)
         );
   }

   static void windup(ServerPlayer player, BlockPos pos, VoxelGrid.Blade blade, boolean stuck) {
      Pixelhewn.NETWORK
         .send(
            PacketDistributor.PLAYER.with(() -> player),
            new StrikeFX(pos, VoxelGrid.UNIT, Direction.UP, -1, player.getId(), stuck, blade, MiningMaterial.DENSE)
         );
   }

   static void collapse(ServerLevel level, BlockPos pos, AABB bounds, int weight, MiningMaterial material) {
      Pixelhewn.NETWORK
         .send(
            PacketDistributor.NEAR
               .with(() -> new TargetPoint((double)pos.getX() + 0.5, (double)pos.getY() + 0.5, (double)pos.getZ() + 0.5, 22.0, level.dimension())),
            new StrikeFX(pos, bounds, Direction.UP, weight, 0, false, VoxelGrid.Blade.FRACTURED, material)
         );
   }

   static void blast(ServerLevel level, Vec3 worldCenter, double radius) {
      BlockPos pos = BlockPos.containing(worldCenter);
      Vec3 center = worldCenter.subtract(Vec3.atLowerCornerOf(pos));
      AABB bounds = new AABB(center, center).inflate(radius, 0.06, radius);
      Pixelhewn.NETWORK
         .send(
            PacketDistributor.NEAR
               .with(() -> new TargetPoint(worldCenter.x, worldCenter.y, worldCenter.z, 42.0 + radius, level.dimension())),
            new StrikeFX(pos, bounds, Direction.UP, (int)(950.0 + radius * 560.0), -2, false, VoxelGrid.Blade.STAR, MiningMaterial.BRITTLE)
         );
   }

   private void encode(FriendlyByteBuf buf) {
      buf.writeBlockPos(this.pos);
      buf.writeFloat((float)this.bounds.minX);
      buf.writeFloat((float)this.bounds.minY);
      buf.writeFloat((float)this.bounds.minZ);
      buf.writeFloat((float)this.bounds.maxX);
      buf.writeFloat((float)this.bounds.maxY);
      buf.writeFloat((float)this.bounds.maxZ);
      buf.writeEnum(this.normal);
      buf.writeVarInt(this.strength);
      buf.writeVarInt(this.miner);
      buf.writeBoolean(this.stuck);
      buf.writeEnum(this.blade);
      buf.writeEnum(this.material);
   }

   private static StrikeFX decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.readBlockPos();
      AABB bounds = new AABB(
         (double)buf.readFloat(), (double)buf.readFloat(), (double)buf.readFloat(), (double)buf.readFloat(), (double)buf.readFloat(), (double)buf.readFloat()
      );
      return new StrikeFX(
         pos,
         bounds,
         (Direction)buf.readEnum(Direction.class),
         buf.readVarInt(),
         buf.readVarInt(),
         buf.readBoolean(),
         (VoxelGrid.Blade)buf.readEnum(VoxelGrid.Blade.class),
         (MiningMaterial)buf.readEnum(MiningMaterial.class)
      );
   }

   private void handle(Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientMining.animate(this)));
      context.setPacketHandled(true);
   }
}
