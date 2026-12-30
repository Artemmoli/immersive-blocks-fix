package dev.pixelhewn;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
   modid = "pixelhewn"
)
final class LegacyStacks {
   private LegacyStacks() {
   }

   @SubscribeEvent
   public static void tick(LevelTickEvent event) {
      if (event.phase == Phase.END && event.level instanceof ServerLevel level && level.getGameTime() % 20L == 0L) {
         for (ServerPlayer player : level.players()) {
            normalize(player);
         }
      }
   }

   private static void normalize(ServerPlayer player) {
      Inventory inventory = player.getInventory();

      for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
         ItemStack stack = inventory.getItem(slot);
         if (!stack.isEmpty() && isModChip(stack) && stack.getCount() > stack.getMaxStackSize()) {
            int limit = stack.getMaxStackSize();
            int excess = stack.getCount() - limit;
            stack.setCount(limit);

            while (excess > 0) {
               int amount = Math.min(excess, limit);
               ItemStack remainder = stack.copyWithCount(amount);
               inventory.add(remainder);
               if (!remainder.isEmpty()) {
                  player.drop(remainder, false);
               }

               excess -= amount;
            }
         }
      }
   }

   private static boolean isModChip(ItemStack stack) {
      return stack.is(Pixelhewn.SPLINTER.get()) || stack.is(Pixelhewn.STONE_SHARD.get()) || stack.is(Pixelhewn.CHIP.get());
   }
}
