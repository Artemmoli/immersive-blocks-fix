package dev.pixelhewn;

import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ToolActions;

/** Tool capabilities also cover modded items that implement Forge tool actions. */
enum MiningTool {
   AXE, SHOVEL, PICKAXE, OTHER;

   static MiningTool of(ItemStack stack) {
      if (stack.getItem() instanceof AxeItem || stack.canPerformAction(ToolActions.AXE_DIG)
            || stack.canPerformAction(ToolActions.AXE_STRIP)) {
         return AXE;
      }
      if (stack.canPerformAction(ToolActions.SHOVEL_DIG)) {
         return SHOVEL;
      }
      if (stack.canPerformAction(ToolActions.PICKAXE_DIG)) {
         return PICKAXE;
      }
      return OTHER;
   }
}
