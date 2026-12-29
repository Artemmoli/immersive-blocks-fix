package dev.pixelhewn.mixin;

import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({Slot.class})
abstract class BulkSlotMixin {
   @Inject(
      method = {"getMaxStackSize(Lnet/minecraft/world/item/ItemStack;)I"},
      at = {@At("RETURN")},
      cancellable = true
   )
   private void pixelhewn$allowLargeStacks(ItemStack stack, CallbackInfoReturnable<Integer> callback) {
      if (stack.getMaxStackSize() == 500 && callback.getReturnValueI() == 64) {
         Container storage = (((Slot)(Object)this)).container;
         if (storage instanceof Inventory
            || storage instanceof TransientCraftingContainer
            || storage instanceof SimpleContainer
            || storage instanceof CompoundContainer
            || storage instanceof RandomizableContainerBlockEntity
            || storage instanceof AbstractFurnaceBlockEntity) {
            callback.setReturnValue(500);
         }
      }
   }
}
