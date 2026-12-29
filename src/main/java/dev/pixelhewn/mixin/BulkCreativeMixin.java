package dev.pixelhewn.mixin;

import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin({ServerGamePacketListenerImpl.class})
abstract class BulkCreativeMixin {
   @ModifyConstant(
      method = {"handleSetCreativeModeSlot"},
      constant = {@Constant(
         intValue = 64
      )}
   )
   private int pixelhewn$creativeLimit(int original, ServerboundSetCreativeModeSlotPacket packet) {
      return packet.getItem().getMaxStackSize() == 500 ? 500 : original;
   }
}
