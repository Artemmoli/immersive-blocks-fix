package dev.pixelhewn.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin({ItemEntity.class})
abstract class BulkDropMixin {
   @ModifyConstant(
      method = {"merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)V"},
      constant = {@Constant(
         intValue = 64
      )}
   )
   private static int pixelhewn$mergeUpTo500(int original, ItemEntity entity, ItemStack stack, ItemStack incoming) {
      return stack.getMaxStackSize() == 500 ? 500 : original;
   }
}
