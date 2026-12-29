package dev.pixelhewn.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({AbstractFurnaceBlockEntity.class})
abstract class BulkFurnaceMixin {
   @Redirect(
      method = {"setItem"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity;getMaxStackSize()I"
      )
   )
   private int pixelhewn$assignLargeStack(AbstractFurnaceBlockEntity container, int slot, ItemStack stack) {
      int original = container.getMaxStackSize();
      return original == 64 && stack.getMaxStackSize() == 500 ? 500 : original;
   }
}
