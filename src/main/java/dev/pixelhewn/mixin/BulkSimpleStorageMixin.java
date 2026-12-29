package dev.pixelhewn.mixin;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({SimpleContainer.class})
abstract class BulkSimpleStorageMixin {
   @Redirect(
      method = {"setItem"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/SimpleContainer;getMaxStackSize()I"
      )
   )
   private int pixelhewn$assignLargeStack(SimpleContainer container, int slot, ItemStack stack) {
      int max = container.getMaxStackSize();
      return max == 64 && stack.getMaxStackSize() == 500 ? 500 : max;
   }

   @Redirect(
      method = {"moveItemsBetweenStacks"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/SimpleContainer;getMaxStackSize()I"
      )
   )
   private int pixelhewn$mergeLargeStack(SimpleContainer container, ItemStack from, ItemStack to) {
      int max = container.getMaxStackSize();
      return max == 64 && to.getMaxStackSize() == 500 ? 500 : max;
   }
}
