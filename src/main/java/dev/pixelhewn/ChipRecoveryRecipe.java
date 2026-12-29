package dev.pixelhewn;

import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

final class ChipRecoveryRecipe extends CustomRecipe {
   ChipRecoveryRecipe(ResourceLocation id, CraftingBookCategory category) {
      super(id, category);
   }

   public boolean matches(CraftingContainer grid, Level level) {
      ChipRecoveryRecipe.Charge charge = charge(grid);
      return charge != null && (charge.slots > 1 || charge.pixels >= charge.batch);
   }

   public ItemStack assemble(CraftingContainer grid, RegistryAccess registry) {
      ChipRecoveryRecipe.Charge charge = charge(grid);
      if (charge == null) {
         return ItemStack.EMPTY;
      } else if (charge.pixels >= charge.batch) {
         int count = charge.resultCount();
         return count <= 0 ? ItemStack.EMPTY : charge.material.copyWithCount(count);
      } else {
         return charge.slots > 1 ? MaterialChipItem.stack(charge.source, charge.material, charge.pixels, charge.batch) : ItemStack.EMPTY;
      }
   }

   public NonNullList<ItemStack> getRemainingItems(CraftingContainer grid) {
      NonNullList<ItemStack> remainder = NonNullList.withSize(grid.getContainerSize(), ItemStack.EMPTY);
      ChipRecoveryRecipe.Charge charge = charge(grid);
      if (charge != null && charge.pixels >= charge.batch) {
         int pixels = charge.pixels - charge.batch * charge.resultCount();

         for (int slot = charge.firstSlot; pixels > 0 && slot < grid.getContainerSize(); slot++) {
            if (!grid.getItem(slot).isEmpty()) {
               int portion = Math.min(pixels, 36864);
               remainder.set(slot, MaterialChipItem.stack(charge.source, charge.material, portion, charge.batch));
               pixels -= portion;
            }
         }

         return remainder;
      } else {
         return remainder;
      }
   }

   public boolean canCraftInDimensions(int width, int height) {
      return width * height > 0;
   }

   public RecipeSerializer<?> getSerializer() {
      return (RecipeSerializer<?>)Pixelhewn.RECOVER_CHIPS.get();
   }

   private static ChipRecoveryRecipe.Charge charge(CraftingContainer grid) {
      MaterialChipItem.Contents kind = null;
      int pixels = 0;
      int firstSlot = -1;
      int slots = 0;

      for (int slot = 0; slot < grid.getContainerSize(); slot++) {
         ItemStack stack = grid.getItem(slot);
         if (!stack.isEmpty()) {
            MaterialChipItem.Contents chip = MaterialChipItem.contents(stack);
            if (chip == null) {
               return null;
            }

            if (kind == null) {
               kind = chip;
               firstSlot = slot;
            } else if (chip.source() != kind.source() || chip.batch() != kind.batch() || !ItemStack.isSameItemSameTags(chip.material(), kind.material())) {
               return null;
            }

            pixels += chip.pixels();
            slots++;
         }
      }

      return kind == null ? null : new ChipRecoveryRecipe.Charge(kind.source(), kind.material(), pixels, kind.batch(), slots, firstSlot);
   }

   private static record Charge(Block source, ItemStack material, int pixels, int batch, int slots, int firstSlot) {
      int resultCount() {
         return Math.min(this.material.getMaxStackSize(), this.pixels / this.batch);
      }
   }
}
