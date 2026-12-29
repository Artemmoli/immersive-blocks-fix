package dev.pixelhewn.mixin;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({Inventory.class})
abstract class BulkInventoryMixin {
   @Redirect(
      method = {"hasRemainingSpaceForItem"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/player/Inventory;getMaxStackSize()I"
      )
   )
   private int pixelhewn$extraMergeRoom(Inventory inventory, ItemStack existing, ItemStack incoming) {
      return incoming.getMaxStackSize() == 500 ? 500 : inventory.getMaxStackSize();
   }

   @Redirect(
      method = {"addResource(ILnet/minecraft/world/item/ItemStack;)I"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/player/Inventory;getMaxStackSize()I"
      )
   )
   private int pixelhewn$fillLargeStack(Inventory inventory, int slot, ItemStack incoming) {
      return incoming.getMaxStackSize() == 500 ? 500 : inventory.getMaxStackSize();
   }
}
