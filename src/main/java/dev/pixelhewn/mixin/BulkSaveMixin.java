package dev.pixelhewn.mixin;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ItemStack.class})
abstract class BulkSaveMixin {
   @Inject(
      method = {"save"},
      at = {@At("RETURN")}
   )
   private void pixelhewn$saveLargeCount(CompoundTag tag, CallbackInfoReturnable<CompoundTag> callback) {
      ItemStack stack = (ItemStack)(Object)this;
      if (stack.getMaxStackSize() == 500) {
         tag.remove("ImmersiveBlocksCount");
         if (stack.getCount() > 127) {
            tag.putByte("Count", (byte)127);
            tag.putShort("ImmersiveBlocksCount", (short)stack.getCount());
         }
      }
   }

   @Inject(
      method = {"of"},
      at = {@At("RETURN")}
   )
   private static void pixelhewn$loadLargeCount(CompoundTag tag, CallbackInfoReturnable<ItemStack> callback) {
      ItemStack stack = (ItemStack)callback.getReturnValue();
      if (stack.isEmpty()) {
         return;
      }

      if (stack.getMaxStackSize() == 500 && tag.contains("ImmersiveBlocksCount", 2)) {
         int count = tag.getShort("ImmersiveBlocksCount");
         if (count > 127 && count <= 500) {
            stack.setCount(count);
         }
         return;
      }

      boolean hasLegacyTag = tag.contains("ImmersiveBlocksCount", 2);
      if (hasLegacyTag) {
         tag.remove("ImmersiveBlocksCount");
      }

      boolean legacyOverflow = hasLegacyTag
         || stack.getMaxStackSize() == 64
            && "pixelhewn".equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
      if (legacyOverflow && stack.getCount() > stack.getMaxStackSize()) {
         stack.setCount(stack.getMaxStackSize());
      }
   }
}
