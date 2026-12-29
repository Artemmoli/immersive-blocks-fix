package dev.pixelhewn;

import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

final class MaterialChipItem extends PlaceableChip {
   MaterialChipItem(Properties properties) {
      super(properties);
   }

   static ItemStack stack(ItemStack material, int pixels, int batch) {
      return stack(legacySource(material), material, pixels, batch);
   }

   static ItemStack stack(Block source, ItemStack material, int pixels, int batch) {
      ItemStack chip = new ItemStack((ItemLike)Pixelhewn.CHIP.get());
      CompoundTag data = chip.getOrCreateTag();
      data.put("Material", material.copyWithCount(1).save(new CompoundTag()));
      data.putString("Source", BuiltInRegistries.BLOCK.getKey(source).toString());
      data.putInt("Pixels", pixels);
      data.putInt("Batch", batch);
      return chip;
   }

   static MaterialChipItem.Contents contents(ItemStack chip) {
      if (!chip.is((Item)Pixelhewn.CHIP.get())) {
         return null;
      } else {
         CompoundTag data = chip.getTag();
         if (data != null && data.contains("Material", 10)) {
            ItemStack material = ItemStack.of(data.getCompound("Material"));
            int pixels = data.getInt("Pixels");
            int batch = data.getInt("Batch");
            if (!material.isEmpty() && !material.is((Item)Pixelhewn.CHIP.get()) && pixels >= 1 && batch >= 1 && batch <= 4096 && pixels <= 36864) {
               ResourceLocation sourceId = ResourceLocation.tryParse(data.getString("Source"));
               Block source = sourceId == null ? null : (Block)BuiltInRegistries.BLOCK.getOptional(sourceId).orElse(null);
               return new MaterialChipItem.Contents(
                  source != null && source != Blocks.AIR ? source : legacySource(material), material.copyWithCount(1), pixels, batch
               );
            } else {
               return null;
            }
         } else {
            return null;
         }
      }
   }

   public Component getName(ItemStack stack) {
      MaterialChipItem.Contents contents = contents(stack);
      return (Component)(contents == null ? super.getName(stack) : Component.translatable("item.pixelhewn.named_chip", new Object[]{contents.source().getName()}));
   }

   static ItemStack yield(Block source, ItemStack material, int removed, int batch) {
      int unit = denomination(material, batch);
      int amount = Math.max(1, Math.min(64, (removed + unit - 1) / unit));
      return stack(source, material, unit, batch).copyWithCount(amount);
   }

   static ItemStack chip(Block source, ItemStack material, int pixels, int batch) {
      int safeBatch = Mth.clamp(batch, 1, 4096);
      int safePixels = Mth.clamp(pixels, 1, 36864);
      ItemStack chip = stack(source, material.copyWithCount(1), safePixels, safeBatch);
      chip.setCount(1);
      return chip;
   }

   static ItemStack fullBlock(Block source, ItemStack material, int batch, int resultCount) {
      int count = Math.max(1, resultCount);
      int safeBatch = Mth.clamp(batch, 1, 4096);
      int pixels = (int)Math.min(36864L, (long)safeBatch * (long)count);
      return chip(source, material, pixels, safeBatch);
   }

   static int denomination(ItemStack material, int batch) {
      return !material.is((Item)Pixelhewn.SPLINTER.get()) && !material.is((Item)Pixelhewn.STONE_SHARD.get())
         ? Math.max(1, (batch + 3) / 4)
         : batch;
   }

   private static Block legacySource(ItemStack material) {
      if (material.getItem() instanceof BlockItem block) {
         return block.getBlock();
      } else {
         return material.is((Item)Pixelhewn.SPLINTER.get()) ? Blocks.OAK_LOG : Blocks.STONE;
      }
   }

   public void initializeClient(Consumer<IClientItemExtensions> consumer) {
      consumer.accept(ClientChipRenderer.extensions());
   }

   static record Contents(Block source, ItemStack material, int pixels, int batch) {
   }
}
