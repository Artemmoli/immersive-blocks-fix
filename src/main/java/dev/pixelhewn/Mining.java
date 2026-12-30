package dev.pixelhewn;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.minecraftforge.event.level.BlockEvent.BreakEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent.Context;

@EventBusSubscriber(
   modid = "pixelhewn"
)
final class Mining {
   static final TagKey<Block> NO_EXCAVATION = TagKey.create(Registries.BLOCK, Pixelhewn.id("skip_excavation"));
   static final TagKey<Block> KEEP_INTACT = TagKey.create(Registries.BLOCK, Pixelhewn.id("keep_block_intact"));
   private static final TagKey<Block> CROPS = TagKey.create(Registries.BLOCK, new ResourceLocation("minecraft", "crops"));
   private static final int REPLACE_FLAGS = 50;
   private static final Map<ServerPlayer, Long> NEXT_STRIKE = new WeakHashMap<>();
   private static final Map<ServerPlayer, Long> NEXT_REQUEST = new WeakHashMap<>();
   private static final Map<ServerPlayer, Mining.PendingStrike> SWINGS = new WeakHashMap<>();
   private static final Map<ServerPlayer, CutPattern> LAST_SHAPE = new WeakHashMap<>();
   private static final Map<ServerPlayer, Mining.Rhythm> RHYTHM = new WeakHashMap<>();

   static void registerPackets() {
      Pixelhewn.NETWORK
         .registerMessage(
            0, Mining.Strike.class, Mining.Strike::encode, Mining.Strike::decode, Mining.Strike::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER)
         );
   }

   @SubscribeEvent(
      priority = EventPriority.LOWEST
   )
   public static void stopVanillaDig(LeftClickBlock event) {
      if (active(event.getEntity(), event.getLevel(), event.getPos())) {
         event.setCanceled(true);
      }
   }

   static boolean active(Player player, Level level, BlockPos pos) {
      if (!player.isCreative() && !player.isSpectator()) {
         BlockState state = level.getBlockState(pos);
         return !state.isAir() && !state.is(NO_EXCAVATION) && !normalBreak(state) && state.getDestroySpeed(level, pos) >= 0.0F;
      } else {
         return false;
      }
   }

   static BlockState source(Level level, BlockPos pos) {
      return level.getBlockEntity(pos) instanceof CarvedBlock.Data data ? data.original : level.getBlockState(pos);
   }

   static boolean carveModel(BlockState state, BlockGetter level, BlockPos pos) {
      return !state.hasBlockEntity()
            && state.getFluidState().isEmpty()
            && !state.isSignalSource()
            && !state.is(KEEP_INTACT)
            && !normalBreak(state)
            && state.getRenderShape() == RenderShape.MODEL
         ? Botany.sculpted(state) || FenceCuts.isFence(state) || !state.getShape(level, pos).isEmpty()
         : false;
   }

   private static boolean normalBreak(BlockState state) {
      Block block = state.getBlock();
      return state.is(CROPS)
         || block instanceof CropBlock
         || block instanceof StemBlock
         || block instanceof AttachedStemBlock
         || block instanceof SweetBerryBushBlock
         || block instanceof NetherWartBlock
         || block instanceof CocoaBlock
         || block instanceof PitcherCropBlock
         || block instanceof DoublePlantBlock
         || block instanceof DoorBlock
         || block instanceof BedBlock;
   }

   static Mining.Profile profile(Player player, BlockState state, Level level, BlockPos pos) {
      return profile(player, state, level, pos, CutPattern.preferred(MiningTool.of(player.getMainHandItem()), MiningMaterial.of(state, level, pos)));
   }

   static Mining.Profile profile(Player player, BlockState state, Level level, BlockPos pos, CutPattern pattern) {
      ItemStack tool = player.getMainHandItem();
      float speed = player.getDestroySpeed(state);
      float toolSpeed = tool.getDestroySpeed(state);
      float brushSpeed = Math.max(speed, toolSpeed);
      int width = brushSpeed > 1.25F ? Mth.clamp(Mth.floor(1.1F + brushSpeed * 0.56F), 2, 8) : 1;
      int depth = width > 1 ? Mth.clamp(width + 3, 4, 9) : 4;
      float hardness = Math.max(0.1F, state.getDestroySpeed(level, pos));
      int delay = Mth.clamp(Mth.ceil(3.0F + hardness * 2.6F / Math.max(0.2F, speed)), 3, 20);
      MiningTool toolKind = MiningTool.of(tool);
      if (toolKind == MiningTool.AXE && toolSpeed > 1.0F) {
         int span = Math.min(16, 10 + width);
         int bite = 4 + width / 2;
         return player.isShiftKeyDown()
            ? new Mining.Profile(bite, span, depth, delay, VoxelGrid.Blade.AXE_VERTICAL)
            : new Mining.Profile(span, bite, depth, delay, VoxelGrid.Blade.AXE_HORIZONTAL);
      } else {
         MiningMaterial material = MiningMaterial.of(state, level, pos);
         if (width != 1 || material != MiningMaterial.TIMBER && !state.is(BlockTags.MINEABLE_WITH_AXE)) {
            int spread = Math.min(13, width + 3 + material.width);
            int reach = !player.isShiftKeyDown() && width != 1 ? depth + 1 + material.depth : Math.max(2, depth - 2);
            if (player.isShiftKeyDown() && width > 1) {
               spread = Math.max(4, spread - 2);
            }

            if (tool.getItem() instanceof ChipGear.ExcavationTool cutter && toolSpeed > 1.0F) {
               if (cutter.heavy) {
                  spread = Math.min(15, spread + (player.isShiftKeyDown() ? 1 : 3));
                  reach = Math.min(16, reach + 2);
                  delay += 3;
               } else {
                  spread = player.isShiftKeyDown() ? 3 : 5;
                  reach = player.isShiftKeyDown() ? 2 : 4;
                  delay = Math.max(3, delay - 2);
               }
            }
            int height = switch (pattern) {
               case LINE -> Math.max(2, width / 3);
               case GOUGE, SCOOP -> Math.max(2, spread - 2);
               default -> spread;
            };
            if (toolKind == MiningTool.SHOVEL && toolSpeed > 1.0F && material == MiningMaterial.LOOSE) {
               height = Math.max(2, height - 1);
            }
            return new Mining.Profile(spread, height, reach, delay, VoxelGrid.Blade.from(pattern));
         } else {
            return new Mining.Profile(1, 1, player.isShiftKeyDown() ? 1 : depth, delay, VoxelGrid.Blade.FLAT);
         }
      }
   }

   static boolean isHeavy(ItemStack stack) {
      if (stack.getItem() instanceof ChipGear.ExcavationTool tool && tool.heavy) {
         return true;
      }

      return false;
   }

   static boolean axe(ItemStack tool) {
      return MiningTool.of(tool) == MiningTool.AXE;
   }

   static BlockHitResult refineFenceHit(Player player, BlockHitResult hit, BlockState displayed) {
      if (!FenceCuts.isFence(displayed) && !Botany.sculpted(displayed)) {
         return hit;
      } else {
         Vec3 eye = player.getEyePosition();
         VoxelGrid target = FenceCuts.isFence(displayed) ? FenceCuts.shape(displayed) : Botany.grid(displayed);
         return target.shape().clip(eye, eye.add(player.getLookAngle().scale(player.getBlockReach())), hit.getBlockPos());
      }
   }

   static AABB targetBounds(Level level, BlockPos pos, BlockState displayed, BlockState original) {
      if (!displayed.is((Block)Pixelhewn.CARVED.get()) && !carveModel(original, level, pos)) {
         VoxelShape shape = displayed.getShape(level, pos);
         return shape.isEmpty() ? VoxelGrid.UNIT : shape.bounds();
      } else {
         return VoxelGrid.UNIT;
      }
   }

   static boolean allowRequest(ServerPlayer player) {
      long time = player.serverLevel().getGameTime();
      if (time < NEXT_REQUEST.getOrDefault(player, Long.MIN_VALUE)) {
         return false;
      } else {
         NEXT_REQUEST.put(player, time + 1L);
         return true;
      }
   }

   static boolean cooldown(ServerPlayer player, int delay) {
      long time = player.serverLevel().getGameTime();
      if (time < NEXT_STRIKE.getOrDefault(player, Long.MIN_VALUE)) {
         return false;
      } else {
         NEXT_STRIKE.put(player, time + (long)delay);
         return true;
      }
   }

   private static void mine(ServerPlayer player, BlockPos requested) {
      ServerLevel level = player.serverLevel();
      long time = level.getGameTime();
      if (allowRequest(player)) {
         if (time >= NEXT_STRIKE.getOrDefault(player, Long.MIN_VALUE)
            && player.isAlive()
            && level.isLoaded(requested)
            && level.getWorldBorder().isWithinBounds(requested)
            && level.mayInteract(player, requested)
            && !player.blockActionRestricted(level, requested, player.gameMode.getGameModeForPlayer())
            && active(player, level, requested)) {
            double reach = player.getBlockReach();
            if (player.pick(reach, 1.0F, false) instanceof BlockHitResult hit
               && hit.getType() == Type.BLOCK
               && hit.getBlockPos().equals(requested)
               && MaterialPiece.target(player, reach, hit) == null) {
               BlockState original = source(level, requested);
               ItemStack tool = player.getMainHandItem();
               if (!tool.getItem().canAttackBlock(original, level, requested, player)) {
                  return;
               }

               BlockHitResult precise = refineFenceHit(player, hit, level.getBlockState(requested));
               if (precise == null) {
                  return;
               }

               MiningMaterial material = MiningMaterial.of(original, level, requested);
               CutPattern rolled = CutPattern.roll(level.random, LAST_SHAPE.get(player), MiningTool.of(tool), material);
               Mining.Profile profile = profile(player, original, level, requested, rolled);
               boolean hammer = isHeavy(tool);
               Mining.Rhythm previous = RHYTHM.get(player);
               int rhythm = previous != null && previous.item == tool.getItem() && time - previous.at <= 14L ? previous.streak : 0;
               int jamChance = hammer && material == MiningMaterial.DENSE ? 20 : material.jamChance;
               boolean stuck = tool.isDamageableItem()
                  && profile.depth() >= 6
                  && jamChance > 0
                  && original.getDestroySpeed(level, requested) >= 1.2F
                  && level.random.nextInt(jamChance + rhythm * 3) == 0;
               int recovery = hammer ? 10 : (tool.getItem() instanceof ChipGear.ExcavationTool ? 5 : 7);
               int cooldown = Math.max(stuck ? 13 : recovery, profile.delay()) - (!stuck && !hammer ? Math.min(2, rhythm) : 0);
               NEXT_STRIKE.put(player, time + (long)cooldown);
               SWINGS.put(player, new Mining.PendingStrike(level, time + 2L, requested, level.getBlockState(requested), tool, profile, stuck));
               StrikeFX.windup(player, requested, profile.blade(), stuck);
               return;
            }
         }
      }
   }

   @SubscribeEvent
   public static void completeSwings(ServerTickEvent event) {
      if (event.phase == Phase.END && !SWINGS.isEmpty()) {
         Iterator<Entry<ServerPlayer, Mining.PendingStrike>> iterator = SWINGS.entrySet().iterator();

         while (iterator.hasNext()) {
            Entry<ServerPlayer, Mining.PendingStrike> entry = iterator.next();
            ServerPlayer player = entry.getKey();
            Mining.PendingStrike swing = entry.getValue();
            if (swing.level.getGameTime() >= swing.at) {
               iterator.remove();
               BlockPos pos = swing.target;
               ServerLevel level = swing.level;
               if (!player.isRemoved()
                  && player.isAlive()
                  && player.level() == level
                  && player.getMainHandItem() == swing.tool
                  && level.isLoaded(pos)
                  && level.getWorldBorder().isWithinBounds(pos)
                  && level.mayInteract(player, pos)
                  && !player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer())
                  && active(player, level, pos)
                  && level.getBlockState(pos) == swing.source) {
                  double reach = player.getBlockReach();
                  HitResult precise = player.pick(reach, 1.0F, false);
                  if (precise instanceof BlockHitResult) {
                     BlockHitResult hit = (BlockHitResult)precise;
                     if (hit.getType() == Type.BLOCK && hit.getBlockPos().equals(pos)) {
                        BlockHitResult precisex = refineFenceHit(player, hit, swing.source);
                        if (precisex != null) {
                           strike(level, player, precisex, swing.profile, swing.stuck);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   static boolean permits(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState original) {
      return !MinecraftForge.EVENT_BUS.post(new BreakEvent(level, pos, original, player));
   }

   static void strike(ServerLevel level, ServerPlayer player, BlockHitResult hit) {
      strike(level, player, hit, profile(player, source(level, hit.getBlockPos()), level, hit.getBlockPos()), false);
   }

   private static void strike(ServerLevel level, ServerPlayer player, BlockHitResult hit, Mining.Profile profile, boolean stuck) {
      BlockPos pos = hit.getBlockPos();
      BlockState displayed = level.getBlockState(pos);
      BlockState original = source(level, pos);
      AABB bounds = targetBounds(level, pos, displayed, original);
      VoxelGrid.Stroke stroke = profile.aim(hit, bounds);
      Direction face = hit.getDirection();
      if (!permits(level, player, pos, original) || level.getBlockState(pos) != displayed) {
         return;
      }

      if (!displayed.is((Block)Pixelhewn.CARVED.get()) && !carveModel(original, level, pos)) {
         mineShell(level, player, hit, displayed, stroke, bounds, stuck);
         return;
      }

      CarvedBlock.Data data = level.getBlockEntity(pos) instanceof CarvedBlock.Data existing ? existing : null;
      ArrayList<CarvedBlock.Layer> layers = new ArrayList<>();
      if (data == null) {
         VoxelGrid intact = initialGrid(original, level, pos);
         layers.add(new CarvedBlock.Layer(original, intact, intact.count()));
      } else {
         layers.addAll(data.layers());
      }

      VoxelGrid.Stroke aimed = VoxelGrid.aim(hit, bounds, 1, 1, VoxelGrid.Blade.FLAT);
      int layerIndex = 0;

      for (int i = 0; i < layers.size(); i++) {
         if (layers.get(i).grid().solid(face, aimed.plane(), aimed.u(), aimed.v())) {
            layerIndex = i;
            break;
         }
      }

      CarvedBlock.Layer chosen = layers.get(layerIndex);
      original = chosen.state();
      VoxelGrid grid = new VoxelGrid(chosen.grid().save());
      int total = chosen.sourceSize();
      int share = chosen.share();
      int progress = chosen.progressSize();
      BitSet removed = grid.cut(stroke, face, profile.depth());
      if (removed.isEmpty()) {
         return;
      }

      if (FenceCuts.isFence(original)) {
         FenceCuts.detachUnsupported(grid);
      }

      boolean fresh = data == null;
      boolean spent = VoxelGrid.spent(grid, progress);
      int previousToolWork = data == null ? 0 : data.toolWork;
      ItemStack tool = player.getMainHandItem();
      boolean harvest = !original.requiresCorrectToolForDrops() || player.hasCorrectToolForDrops(original);

      if (spent) {
         layers.remove(layerIndex);
         if (layers.isEmpty()) {
            if (!level.removeBlock(pos, false)) {
               return;
            }

            ExcavationData.get(level).markPlaced(pos, false);
            StructurePhysics.supportChanged(level, player, pos, original, null);
         } else {
            if (data == null) {
               return;
            }

            data.setLayers(layers);
            data.toolWork = 0;
            data.update();
            StructurePhysics.supportChanged(level, player, pos, original, data.grid);
         }

         MiningChips.spawnReward(
            level,
            player,
            original,
            removed,
            Vec3.atLowerCornerOf(pos),
            face,
            MiningChips.shareReward(level, player, original, total, harvest, pos, share)
         );
      } else {
         layers.set(layerIndex, new CarvedBlock.Layer(original, grid, total, share, progress));
         if (fresh) {
            if (!level.setBlock(pos, ((Block)Pixelhewn.CARVED.get()).defaultBlockState(), 50)
               || !(level.getBlockEntity(pos) instanceof CarvedBlock.Data created)) {
               return;
            }

            created.original = original;
            created.originalCells = total;
            data = created;
         }

         data.setLayers(layers);
         data.toolWork = 0;
         data.update();
         StructurePhysics.supportChanged(level, player, pos, original, data.grid);
      }

      if (tool.isDamageableItem() && (tool.getDestroySpeed(original) > 1.0F || isHeavy(tool))) {
         int budget = isHeavy(tool) ? 168 : (tool.getItem() instanceof ChipGear.ExcavationTool ? 96 : 128);
         int work = Mth.clamp(tool.getOrCreateTag().getInt("ImmersiveWear"), 0, 167) + removed.cardinality() + Math.max(0, previousToolWork);
         tool.getOrCreateTag().putInt("ImmersiveWear", work % budget);
         if (work >= budget) {
            damageTool(player, tool, work / budget);
         }
      }

      feedback(level, player, hit, original, VoxelGrid.bounds(stroke, face, bounds), removed.cardinality(), stuck, profile.blade());
   }

   static VoxelGrid initialGrid(BlockState state, BlockGetter level, BlockPos pos) {
      if (Botany.sculpted(state)) {
         return Botany.grid(state);
      } else {
         return FenceCuts.isFence(state) ? FenceCuts.shape(state) : VoxelGrid.fromShape(state.getShape(level, pos));
      }
   }

   static void damageTool(ServerPlayer player, ItemStack stack, int amount) {
      stack.hurtAndBreak(amount, player, entity -> entity.broadcastBreakEvent(InteractionHand.MAIN_HAND));
   }

   private static void mineShell(
      ServerLevel level, ServerPlayer player, BlockHitResult hit, BlockState state, VoxelGrid.Stroke stroke, AABB bounds, boolean stuck
   ) {
      BlockPos pos = hit.getBlockPos();
      ExcavationData saved = ExcavationData.get(level);
      ExcavationData.Shell shell = saved.shell(pos, state);
      BitSet before = (BitSet)shell.pixels.clone();
      BitSet removed = shell.cut(stroke, hit.getDirection());
      if (removed.isEmpty()) {
         return;
      }

      int total = 256 * Direction.values().length;
      int remaining = total - shell.pixels.cardinality();
      if (VoxelGrid.spent(remaining, total)) {
         if (!level.removeBlock(pos, false)) {
            shell.pixels.clear();
            shell.pixels.or(before);
            return;
         }

         saved.markPlaced(pos, false);
         StructurePhysics.supportChanged(level, player, pos, state, null);
         boolean harvest = !state.requiresCorrectToolForDrops() || player.hasCorrectToolForDrops(state);
         MiningChips.spawnReward(
            level,
            player,
            state,
            removed,
            Vec3.atLowerCornerOf(pos),
            hit.getDirection(),
            MiningChips.shareReward(level, player, state, 4096, harvest, pos, CarvedBlock.Layer.FULL_SHARE)
         );
      } else {
         saved.setDirty();
      }

      feedback(level, player, hit, state, VoxelGrid.bounds(stroke, hit.getDirection(), bounds), removed.cardinality(), stuck, stroke.blade());
   }

   private static void feedback(
      ServerLevel level, ServerPlayer player, BlockHitResult hit, BlockState state, AABB touched, int amount, boolean stuck, VoxelGrid.Blade blade
   ) {
      BlockPos pos = hit.getBlockPos();
      SoundType sound = state.getSoundType(level, pos, player);
      player.swing(InteractionHand.MAIN_HAND, true);
      MiningMaterial material = MiningMaterial.of(state, level, pos);
      long now = level.getGameTime();
      Item item = player.getMainHandItem().getItem();
      Mining.Rhythm previous = RHYTHM.get(player);
      int streak = previous != null && previous.item == item && now - previous.at <= 14L ? Math.min(3, previous.streak + 1) : 1;
      RHYTHM.put(player, new Mining.Rhythm(now, item, stuck ? 0 : streak));
      level.playSound(
         null,
         pos,
         sound.getHitSound(),
         SoundSource.BLOCKS,
         Math.min(0.78F, 0.49F + (float)amount / 1800.0F),
         (material.pitch + level.random.nextFloat() * 0.17F) * (isHeavy(player.getMainHandItem()) ? 0.79F : 1.0F)
      );
      if (amount > 180 && !stuck) {
         level.playSound(null, pos, sound.getBreakSound(), SoundSource.BLOCKS, Math.min(0.44F, 0.16F + (float)amount / 3000.0F), material.pitch * 0.8F);
      }

      Vec3 contact = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.065));
      level.sendParticles(
         new BlockParticleOption(ParticleTypes.BLOCK, state),
         contact.x,
         contact.y,
         contact.z,
         Mth.clamp(5 + amount / 14, 5, 25),
         0.09,
         0.09,
         0.09,
         0.095
      );
      CutPattern finished = CutPattern.fromBlade(blade);
      if (finished != null) {
         LAST_SHAPE.put(player, finished);
      }

      if (amount > 45) {
         level.sendParticles(
            new BlockParticleOption(ParticleTypes.FALLING_DUST, state),
            contact.x,
            contact.y,
            contact.z,
            Mth.clamp(amount / 40, 2, 9),
            0.11,
            0.07,
            0.11,
            0.012
         );
      }

      StrikeFX.send(level, player, pos, touched, hit.getDirection(), amount, stuck, blade, material);
      if (stuck) {
         level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.48F, 0.58F);
      }
   }

   private static record PendingStrike(ServerLevel level, long at, BlockPos target, BlockState source, ItemStack tool, Mining.Profile profile, boolean stuck) {
   }

   static record Profile(int width, int height, int depth, int delay, VoxelGrid.Blade blade) {
      VoxelGrid.Stroke aim(BlockHitResult hit, AABB bounds) {
         int faceHeight = this.width == 1 && hit.getDirection().getAxis() == Axis.Y ? 1 : this.height;
         return VoxelGrid.aim(hit, bounds, this.width, faceHeight, this.blade);
      }
   }

   private static record Rhythm(long at, Item item, int streak) {
   }

   static record Strike(BlockPos target) {
      void encode(FriendlyByteBuf buf) {
         buf.writeBlockPos(this.target);
      }

      static Mining.Strike decode(FriendlyByteBuf buf) {
         return new Mining.Strike(buf.readBlockPos());
      }

      void handle(Supplier<Context> ctx) {
         Context context = ctx.get();
         context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
               Mining.mine(player, this.target);
            }
         });
         context.setPacketHandled(true);
      }
   }
}
