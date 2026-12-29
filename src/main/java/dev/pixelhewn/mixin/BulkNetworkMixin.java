package dev.pixelhewn.mixin;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({FriendlyByteBuf.class})
abstract class BulkNetworkMixin {
   @Inject(
      method = {"writeItemStack"},
      at = {@At("HEAD")},
      remap = false,
      cancellable = true
   )
   private void pixelhewn$writeLargeCount(ItemStack stack, boolean shareTag, CallbackInfoReturnable<FriendlyByteBuf> callback) {
      if (stack.getMaxStackSize() == 500 && stack.getCount() > 127) {
         FriendlyByteBuf output = (FriendlyByteBuf)(Object)this;
         CompoundTag original = shareTag ? stack.getShareTag() : stack.getTag();
         CompoundTag packet = original == null ? new CompoundTag() : original.copy();
         packet.putShort("pixelhewn:network_count", (short)stack.getCount());
         output.writeBoolean(true);
         output.writeId(BuiltInRegistries.ITEM, stack.getItem());
         output.writeByte(127);
         output.writeNbt(packet);
         callback.setReturnValue(output);
      }
   }

   @Inject(
      method = {"readItem"},
      at = {@At("RETURN")}
   )
   private void pixelhewn$readLargeCount(CallbackInfoReturnable<ItemStack> callback) {
      ItemStack stack = (ItemStack)callback.getReturnValue();
      CompoundTag tag = stack.getTag();
      if (stack.getCount() == 127 && stack.getMaxStackSize() == 500 && tag != null && tag.contains("pixelhewn:network_count", 2)) {
         int count = tag.getShort("pixelhewn:network_count");
         tag.remove("pixelhewn:network_count");
         if (tag.isEmpty()) {
            stack.setTag(null);
         }

         if (count > 127 && count <= 500) {
            stack.setCount(count);
         }
      }
   }
}
