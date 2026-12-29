package dev.pixelhewn.mixin;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({AbstractContainerMenu.class})
abstract class BulkMenuMixin {
   @Redirect(
      method = {"moveItemStackTo"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/inventory/Slot;getMaxStackSize()I"
      )
   )
   private int pixelhewn$shiftClickLimit(Slot slot, ItemStack stack, int start, int end, boolean reverse) {
      return stack.getMaxStackSize() == 500 ? slot.getMaxStackSize(stack) : slot.getMaxStackSize();
   }

   @Redirect(
      method = {"getRedstoneSignalFromContainer"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/item/ItemStack;getCount()I"
      )
   )
   private static int pixelhewn$comparatorFill(ItemStack stack, Container container) {
      int original = container.getMaxStackSize();
      return stack.getMaxStackSize() == 500 && original < 500 ? Math.min(original, (stack.getCount() * original + 250) / 500) : stack.getCount();
   }
}
