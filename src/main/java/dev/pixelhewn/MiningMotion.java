package dev.pixelhewn;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
   modid = "pixelhewn",
   value = {Dist.CLIENT}
)
public final class MiningMotion {
   private static MiningMotion.Swing swing;

   @SubscribeEvent
   public static void tick(ClientTickEvent event) {
      if (event.phase == Phase.END && Minecraft.getInstance().level == null) {
         swing = null;
      }
   }

   static void impact(Minecraft minecraft, StrikeFX fx) {
      if (minecraft.player != null && minecraft.level != null && minecraft.player.getId() == fx.miner()) {
         ItemStack item = minecraft.player.getMainHandItem();
         long now = minecraft.level.getGameTime();
         if (fx.strength() < 0) {
            swing = new MiningMotion.Swing(now, fx.stuck(), fx.blade(), 0.75F, item.getItem(), true);
         } else {
            swing = new MiningMotion.Swing(now - 2L, fx.stuck(), fx.blade(), Math.min(1.0F, 0.38F + (float)fx.strength() / 220.0F), item.getItem(), false);
         }
      }
   }

   @SubscribeEvent(
      priority = EventPriority.LOWEST
   )
   public static void renderHand(RenderHandEvent event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (swing != null
         && minecraft.level != null
         && minecraft.player != null
         && event.getHand() == InteractionHand.MAIN_HAND
         && event.getItemStack().getItem() == swing.item
         && !minecraft.player.isUsingItem()) {
         float age = (float)(minecraft.level.getGameTime() - swing.start) + event.getPartialTick();
         float duration = swing.windup ? 6.0F : (swing.stuck ? 13.0F : 7.0F);
         if (!(age < 0.0F) && !(age >= duration)) {
            float side = minecraft.player.getMainArm() == HumanoidArm.RIGHT ? 1.0F : -1.0F;
            float strength = swing.force;
            float contact = swing.windup
               ? -(age < 3.0F ? Mth.sin(age / 3.0F * (float) (Math.PI / 2)) : 1.0F - (age - 3.0F) / 3.0F)
               : 1.0F - Mth.clamp((age - 2.0F) / (duration - 2.0F), 0.0F, 1.0F);
            float tug = !swing.windup && swing.stuck && age >= 3.0F && age < 11.0F ? Mth.sin((age - 3.0F) * 1.35F) * (1.0F - (age - 3.0F) / 9.0F) : 0.0F;
            float pull = swing.stuck ? Mth.sin(Mth.clamp((age - 8.0F) / 5.0F, 0.0F, 1.0F) * (float) Math.PI) : 0.0F;
            boolean horizontal = swing.blade == VoxelGrid.Blade.AXE_HORIZONTAL;
            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(
               side * (horizontal ? -0.32F : -0.14F) * contact * strength + side * tug * 0.065F,
               (horizontal ? 0.065F : 0.22F) * contact * strength - 0.12F * pull,
               -0.24F * contact + 0.15F * pull
            );
            pose.mulPose(Axis.XP.rotationDegrees((float)(horizontal ? -11 : -32) * contact * strength + tug * 13.0F));
            pose.mulPose(Axis.YP.rotationDegrees(side * ((float)(horizontal ? 39 : 16) * contact * strength + tug * 9.0F)));
            pose.mulPose(Axis.ZP.rotationDegrees(side * ((float)(horizontal ? 30 : -11) * contact * strength + tug * 9.0F)));

            try {
               minecraft.gameRenderer
                  .itemInHandRenderer
                  .renderArmWithItem(
                     minecraft.player,
                     event.getPartialTick(),
                     event.getInterpolatedPitch(),
                     event.getHand(),
                     swing.stuck ? Math.min(0.37F, event.getSwingProgress()) : event.getSwingProgress(),
                     event.getItemStack(),
                     event.getEquipProgress(),
                     pose,
                     event.getMultiBufferSource(),
                     event.getPackedLight()
                  );
               event.setCanceled(true);
            } finally {
               pose.popPose();
            }
         }
      }
   }

   private static record Swing(long start, boolean stuck, VoxelGrid.Blade blade, float force, Item item, boolean windup) {
   }
}
