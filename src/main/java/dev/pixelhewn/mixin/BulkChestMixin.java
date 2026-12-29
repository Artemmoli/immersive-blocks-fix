package dev.pixelhewn.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({RandomizableContainerBlockEntity.class})
abstract class BulkChestMixin {
   @Redirect(
      method = {"setItem"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/block/entity/RandomizableContainerBlockEntity;getMaxStackSize()I"
      )
   )
   private int pixelhewn$assignLargeStack(RandomizableContainerBlockEntity container, int slot, ItemStack stack) {
      int original = container.getMaxStackSize();
      return original == 64 && stack.getMaxStackSize() == 500 ? 500 : original;
   }
}
