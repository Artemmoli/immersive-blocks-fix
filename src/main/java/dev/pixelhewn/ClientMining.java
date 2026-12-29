package dev.pixelhewn;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.minecraftforge.client.event.RenderGuiOverlayEvent.Post;
import net.minecraftforge.client.event.RenderHighlightEvent.Block;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
   modid = "pixelhewn",
   value = {Dist.CLIENT}
)
final class ClientMining {
   private static final ArrayDeque<ClientMining.Impact> IMPACTS = new ArrayDeque<>();
   private static ClientLevel impactLevel;

   @SubscribeEvent
   public static void attack(InteractionKeyMappingTriggered event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (event.isUseItem()) {
         MaterialPiece.Target target = woodTarget(minecraft);
         if (target == null || !target.piece().ready()) {
            return;
         }

         if (event.getHand() == InteractionHand.MAIN_HAND) {
            Pixelhewn.NETWORK.sendToServer(new MaterialPiece.Click(target.piece().getId(), true));
         }
      } else if (!event.isAttack() || !tryCut(minecraft)) {
         return;
      }

      event.setSwingHand(false);
      event.setCanceled(true);
   }

   @SubscribeEvent
   public static void held(ClientTickEvent event) {
      if (event.phase == Phase.END) {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft.level != impactLevel) {
            IMPACTS.clear();
            impactLevel = minecraft.level;
         }

         if (minecraft.options.keyAttack.isDown() && minecraft.screen == null && minecraft.isWindowActive()) {
            tryCut(minecraft);
         }
      }
   }

   private static MaterialPiece.Target woodTarget(Minecraft minecraft) {
      return minecraft.level != null && minecraft.player != null && !minecraft.player.isSpectator() && minecraft.screen == null
         ? MaterialPiece.target(minecraft.player, minecraft.player.getBlockReach(), minecraft.hitResult)
         : null;
   }

   private static boolean tryCut(Minecraft minecraft) {
      if (minecraft.level != null && minecraft.player != null && !minecraft.player.isUsingItem()) {
         MaterialPiece.Target wood = woodTarget(minecraft);
         if (wood != null) {
            MaterialPiece piece = wood.piece();
            if (!piece.cutToSize() && piece.resting() && Mining.axe(minecraft.player.getMainHandItem())) {
               Pixelhewn.NETWORK.sendToServer(new MaterialPiece.Click(piece.getId(), false));
            }

            return true;
         } else {
            if (minecraft.hitResult instanceof BlockHitResult hit
               && hit.getType() == Type.BLOCK
               && Mining.active(minecraft.player, minecraft.level, hit.getBlockPos())) {
               Pixelhewn.NETWORK.sendToServer(new Mining.Strike(hit.getBlockPos()));
               return true;
            }

            return false;
         }
      } else {
         return false;
      }
   }

   @SubscribeEvent
   public static void prompt(Post event) {
      if (VanillaGuiOverlay.CROSSHAIR.id().equals(event.getOverlay().id())) {
         Minecraft minecraft = Minecraft.getInstance();
         MaterialPiece.Target target = woodTarget(minecraft);
         if (target != null && target.piece().resting()) {
            boolean collect = target.piece().ready();
            boolean sweeping = collect && minecraft.player != null && minecraft.player.isShiftKeyDown();
            Component label = Component.translatable(sweeping ? "status.pixelhewn.sweep" : (collect ? "status.pixelhewn.pickup" : "status.pixelhewn.chop"));
            GuiGraphics gui = event.getGuiGraphics();
            int x = gui.guiWidth() / 2;
            int y = gui.guiHeight() / 2 + 15;
            Component material = target.piece().original.getBlock().getName();
            int halfWidth = (Math.max(minecraft.font.width(label), minecraft.font.width(material)) + 1) / 2 + 7;
            int accent = sweeping ? -8074305 : (collect ? -867468 : -8342068);
            gui.fillGradient(x - halfWidth, y - 6, x + halfWidth, y + 20, -400546518, -803989476);
            gui.hLine(x - halfWidth, x + halfWidth - 1, y - 6, accent);
            gui.drawCenteredString(minecraft.font, material, x, y - 2, -987420);
            gui.drawCenteredString(minecraft.font, label, x, y + 9, accent);
         }
      }
   }

   @SubscribeEvent
   public static void target(Block event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level != null && minecraft.player != null) {
         if (woodTarget(minecraft) != null) {
            event.setCanceled(true);
         } else {
            BlockHitResult hit = event.getTarget();
            BlockPos pos = hit.getBlockPos();
            if (Mining.active(minecraft.player, minecraft.level, pos)) {
               BlockState displayed = minecraft.level.getBlockState(pos);
               BlockState original = Mining.source(minecraft.level, pos);
               BlockHitResult precise = Mining.refineFenceHit(minecraft.player, hit, displayed);
               event.setCanceled(true);
               if (precise != null) {
                  AABB source = Mining.targetBounds(minecraft.level, pos, displayed, original);
                  Mining.Profile profile = Mining.profile(minecraft.player, original, minecraft.level, pos);
                  VoxelGrid.Stroke stroke = CutPattern.fromBlade(profile.blade()) == null
                     ? profile.aim(precise, source)
                     : VoxelGrid.aim(precise, source, 2, 2, VoxelGrid.Blade.FLAT);
                  Vec3 eye = event.getCamera().getPosition();
                  PoseStack pose = event.getPoseStack();
                  pose.pushPose();
                  pose.translate((double)pos.getX() - eye.x, (double)pos.getY() - eye.y, (double)pos.getZ() - eye.z);
                  footprint(pose, event.getMultiBufferSource().getBuffer(RenderType.lines()), stroke, precise.getDirection(), source);
                  pose.popPose();
               }
            }
         }
      }
   }

   private static void footprint(PoseStack pose, VertexConsumer lines, VoxelGrid.Stroke stroke, Direction face, AABB source) {
      if (stroke.blade() == VoxelGrid.Blade.FLAT) {
         AABB patch = plane(VoxelGrid.bounds(stroke, face, source), face, 0.008).inflate(6.0E-4);
         LevelRenderer.renderLineBox(pose, lines, patch, 0.32F, 0.87F, 1.0F, 0.92F);
      } else {
         Axis uAxis = face.getAxis() == Axis.X ? Axis.Z : Axis.X;
         Axis vAxis = face.getAxis() == Axis.Y ? Axis.Z : Axis.Y;

         for (int v = 0; v < stroke.height(); v++) {
            for (int u = 0; u < stroke.width(); u++) {
               if (stroke.includes(u, v)) {
                  AABB patch = plane(VoxelGrid.bounds(stroke, face, source, u, v, 1, 1), face, 0.008);
                  Vec3 low = new Vec3(patch.minX, patch.minY, patch.minZ);
                  Vec3 high = new Vec3(patch.maxX, patch.maxY, patch.maxZ);
                  Vec3 endU = withAxis(low, high, uAxis);
                  Vec3 endV = withAxis(low, high, vAxis);
                  if (!stroke.includes(u, v - 1)) {
                     line(pose.last(), lines, low, endU);
                  }

                  if (!stroke.includes(u, v + 1)) {
                     line(pose.last(), lines, endV, high);
                  }

                  if (!stroke.includes(u - 1, v)) {
                     line(pose.last(), lines, low, endV);
                  }

                  if (!stroke.includes(u + 1, v)) {
                     line(pose.last(), lines, endU, high);
                  }
               }
            }
         }
      }
   }

   private static Vec3 withAxis(Vec3 base, Vec3 full, Axis coordinate) {
      return switch (coordinate) {
         case X -> new Vec3(full.x, base.y, base.z);
         case Y -> new Vec3(base.x, full.y, base.z);
         case Z -> new Vec3(base.x, base.y, full.z);
         default -> throw new IncompatibleClassChangeError();
      };
   }

   private static void line(Pose pose, VertexConsumer lines, Vec3 from, Vec3 to) {
      line(pose, lines, from, to, 0.32F, 0.87F, 1.0F, 0.92F);
   }

   private static void line(Pose pose, VertexConsumer lines, Vec3 from, Vec3 to, float red, float green, float blue, float opacity) {
      Vec3 normal = to.subtract(from).normalize();

      for (Vec3 point : new Vec3[]{from, to}) {
         lines.vertex(pose.pose(), (float)point.x, (float)point.y, (float)point.z)
            .color(red, green, blue, opacity)
            .normal(pose.normal(), (float)normal.x, (float)normal.y, (float)normal.z)
            .endVertex();
      }
   }

   static void animate(StrikeFX fx) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level != null) {
         if (minecraft.level != impactLevel) {
            IMPACTS.clear();
            impactLevel = minecraft.level;
         }

         MiningMotion.impact(minecraft, fx);
         if (fx.strength() >= 0) {
            if (IMPACTS.size() >= 72) {
               IMPACTS.removeFirst();
            }

            IMPACTS.add(new ClientMining.Impact(fx, minecraft.level.getGameTime()));
         }
      }
   }

   @SubscribeEvent
   public static void flashes(RenderLevelStageEvent event) {
      if (event.getStage() == Stage.AFTER_PARTICLES) {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft.level != null && minecraft.level == impactLevel) {
            long now = minecraft.level.getGameTime();

            while (!IMPACTS.isEmpty() && now - IMPACTS.peekFirst().started > 11L) {
               IMPACTS.removeFirst();
            }

            MaterialPiece.Target wood = woodTarget(minecraft);
            List<MaterialPiece> nearby = minecraft.player != null && minecraft.player.isShiftKeyDown() && wood != null && wood.piece().ready()
               ? minecraft.level.getEntitiesOfClass(MaterialPiece.class, wood.piece().getBoundingBox().inflate(2.75), MaterialPiece::ready)
               : List.of();
            if (!IMPACTS.isEmpty() || wood != null || !nearby.isEmpty()) {
               BufferSource buffers = minecraft.renderBuffers().bufferSource();
               Vec3 eye = event.getCamera().getPosition();
               PoseStack pose = event.getPoseStack();
               int displayed = 0;

               for (MaterialPiece chip : nearby) {
                  if (wood == null || wood.piece() != chip) {
                     if (++displayed > 12) {
                        break;
                     }

                     Vec3 point = chip.getPosition(event.getPartialTick()).subtract(eye);
                     LevelRenderer.renderLineBox(
                        pose, buffers.getBuffer(RenderType.lines()), chip.grid.shape().bounds().move(point).inflate(0.012), 0.52F, 0.82F, 0.78F, 0.47F
                     );
                  }
               }

               if (wood != null && wood.piece().resting()) {
                  MaterialPiece piece = wood.piece();
                  Vec3 origin = piece.getPosition(event.getPartialTick()).subtract(eye);
                  VertexConsumer lines = buffers.getBuffer(RenderType.lines());
                  pose.pushPose();
                  pose.translate(origin.x, origin.y, origin.z);
                  if (piece.ready()) {
                     LevelRenderer.renderLineBox(pose, lines, piece.grid.shape().bounds().inflate(0.017), 1.0F, 0.78F, 0.38F, 0.86F);
                     LevelRenderer.renderVoxelShape(pose, lines, piece.grid.shape(), 0.0, 0.002, 0.0, 1.0F, 0.89F, 0.52F, 0.78F, false);
                  } else if (minecraft.player != null && Mining.axe(minecraft.player.getMainHandItem())) {
                     footprint(pose, lines, piece.chopStroke(wood.hit(), minecraft.player), wood.hit().getDirection(), VoxelGrid.UNIT);
                  }

                  pose.popPose();
               }

               for (ClientMining.Impact impact : IMPACTS) {
                  StrikeFX fx = impact.fx;
                  float t = Math.min(1.0F, ((float)(now - impact.started) + event.getPartialTick()) / 11.0F);
                  if (!(t >= 1.0F)) {
                     pose.pushPose();
                     pose.translate(
                        (double)fx.pos().getX() - eye.x, (double)fx.pos().getY() - eye.y, (double)fx.pos().getZ() - eye.z
                     );
                     if (fx.blast()) {
                        blastRing(pose.last(), buffers.getBuffer(RenderType.lines()), fx, t);
                     } else if (fx.miner() == 0) {
                        debrisRing(pose.last(), buffers.getBuffer(RenderType.lines()), fx, t);
                     } else {
                        fracture(pose.last(), buffers.getBuffer(RenderType.lines()), impact, t);
                     }

                     pose.popPose();
                  }
               }

               buffers.endBatch(RenderType.lines());
            }
         }
      }
   }

   @SubscribeEvent
   public static void shake(ComputeCameraAngles event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level != null && minecraft.level == impactLevel && !IMPACTS.isEmpty()) {
         double accessibility = (Double)minecraft.options.damageTiltStrength().get();
         if (!(accessibility <= 0.0)) {
            double pulse = 0.0;

            for (ClientMining.Impact impact : IMPACTS) {
               if (impact.fx.miner() == 0 || impact.fx.blast()) {
                  double age = (double)(minecraft.level.getGameTime() - impact.started) + event.getPartialTick();
                  if (!(age < 0.0) && !(age >= 8.0)) {
                     Vec3 hit = Vec3.atLowerCornerOf(impact.fx.pos()).add(impact.fx.bounds().getCenter());
                     double distance = event.getCamera().getPosition().distanceTo(hit);
                     double reach = impact.fx.blast() ? 12.0 + impact.fx.bounds().getXsize() * 1.6 : 11.0;
                     double weight = Math.min(1.35, (double)impact.fx.strength() / 1900.0) * Math.max(0.0, 1.0 - distance / reach);
                     pulse += Math.sin(age * 1.6) * (1.0 - age / 8.0) * weight * accessibility;
                  }
               }
            }

            float magnitude = Mth.clamp((float)pulse, -0.65F, 0.65F);
            event.setPitch(event.getPitch() + magnitude);
            event.setRoll(event.getRoll() - magnitude * 0.36F);
         }
      }
   }

   private static void blastRing(Pose pose, VertexConsumer lines, StrikeFX fx, float t) {
      Vec3 center = fx.bounds().getCenter();
      double drive = fx.bounds().getXsize() * 0.6;
      double radius = drive * (1.0 - Math.pow((double)(1.0F - t), 2.7));

      for (int spiral = 0; spiral < 2; spiral++) {
         double r = 0.13 + radius * (spiral == 0 ? 1.0 : 0.76);
         double lift = (double)t * (spiral == 0 ? 1.0 : 2.6);

         for (int n = 0; n < 28; n++) {
            double angle = (double)n * Math.PI / 14.0 + (double)spiral * 0.12;
            double end = angle + (n % 3 == 1 ? 0.205 : 0.14);
            double y = center.y + lift + 0.1 * Math.sin((double)n * 1.25 + (double)(t * 7.0F));
            double step = r + 0.07 * Math.cos((double)n * 2.4);
            Vec3 from = new Vec3(center.x + step * Math.cos(angle), y, center.z + step * Math.sin(angle));
            Vec3 to = new Vec3(center.x + r * Math.cos(end), y + 0.028, center.z + r * Math.sin(end));
            line(pose, lines, from, to, 1.0F, spiral == 0 ? 0.72F : 0.49F, spiral == 0 ? 0.38F : 0.24F, (1.0F - t) * (spiral == 0 ? 0.72F : 0.49F));
         }
      }
   }

   private static void debrisRing(Pose pose, VertexConsumer lines, StrikeFX fx, float t) {
      Vec3 center = fx.bounds().getCenter();
      double radius = 0.18 + (double)t * (0.66 + Math.min(0.55, (double)fx.strength() / 2800.0));
      double y = fx.bounds().minY + 0.035 + Math.sin((double)t * Math.PI) * 0.06;
      int tint = fx.material().flash;

      for (int sector = 0; sector < 9; sector++) {
         double start = (double)sector * Math.PI * 2.0 / 9.0;
         double end = start + 0.28 + (double)(sector % 3) * 0.072;
         Vec3 a = new Vec3(center.x + radius * Math.cos(start), y, center.z + radius * Math.sin(start));
         Vec3 b = new Vec3(center.x + radius * Math.cos(end), y + 0.014, center.z + radius * Math.sin(end));
         line(pose, lines, a, b, (float)(tint >> 16 & 0xFF) / 255.0F, (float)(tint >> 8 & 0xFF) / 255.0F, (float)(tint & 0xFF) / 255.0F, (1.0F - t) * 0.34F);
      }
   }

   private static void fracture(Pose pose, VertexConsumer lines, ClientMining.Impact impact, float t) {
      StrikeFX fx = impact.fx;
      AABB bound = plane(fx.bounds(), fx.normal(), 0.016 + (double)t * 0.1);
      Vec3 center = bound.getCenter();
      Axis axis = fx.normal().getAxis();
      Vec3 u = axis == Axis.X ? new Vec3(0.0, 0.0, 1.0) : new Vec3(1.0, 0.0, 0.0);
      Vec3 v = axis == Axis.Y ? new Vec3(0.0, 0.0, 1.0) : new Vec3(0.0, 1.0, 0.0);
      double uSpan = 0.036 + (axis == Axis.X ? bound.getZsize() : bound.getXsize()) * 0.47;
      double vSpan = 0.036 + (axis == Axis.Y ? bound.getZsize() : bound.getYsize()) * 0.47;
      int color = fx.stuck() ? 15641707 : fx.material().flash;
      float red = (float)(color >> 16 & 0xFF) / 255.0F;
      float green = (float)(color >> 8 & 0xFF) / 255.0F;
      float blue = (float)(color & 0xFF) / 255.0F;
      float fade = (1.0F - t) * (1.0F - t);
      int size = Math.min(10, 4 + fx.strength() / 48);
      RandomSource random = RandomSource.create(impact.started * 31L + fx.pos().asLong());
      double spread = 0.51 + (double)t * 1.18;

      for (int i = 0; i < size; i++) {
         double angle = ((double)i + random.nextDouble() * 0.56) / (double)size * Math.PI * 2.0;
         Vec3 ray = u.scale(Math.cos(angle) * uSpan * spread).add(v.scale(Math.sin(angle) * vSpan * spread));
         Vec3 begin = center.add(ray.scale(0.34 + (double)t * 0.53));
         Vec3 mid = center.add(ray.scale(0.74)).add(v.scale((random.nextDouble() - 0.5) * 0.055));
         line(pose, lines, begin, mid, red, green, blue, fade * 0.85F);
         line(pose, lines, mid, center.add(ray), red, green, blue, fade * 0.59F);
      }
   }

   private static AABB plane(AABB box, Direction face, double offset) {
      return switch (face) {
         case DOWN -> new AABB(box.minX, box.minY - offset, box.minZ, box.maxX, box.minY - offset, box.maxZ);
         case UP -> new AABB(box.minX, box.maxY + offset, box.minZ, box.maxX, box.maxY + offset, box.maxZ);
         case NORTH -> new AABB(box.minX, box.minY, box.minZ - offset, box.maxX, box.maxY, box.minZ - offset);
         case SOUTH -> new AABB(box.minX, box.minY, box.maxZ + offset, box.maxX, box.maxY, box.maxZ + offset);
         case WEST -> new AABB(box.minX - offset, box.minY, box.minZ, box.minX - offset, box.maxY, box.maxZ);
         case EAST -> new AABB(box.maxX + offset, box.minY, box.minZ, box.maxX + offset, box.maxY, box.maxZ);
         default -> throw new IncompatibleClassChangeError();
      };
   }

   private static record Impact(StrikeFX fx, long started) {
   }
}
