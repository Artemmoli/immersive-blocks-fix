package dev.pixelhewn;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.ArmorItem.Type;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

final class ChipGear {
   private static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

   static List<RegistryObject<Item>> items() {
      return ITEMS;
   }

   static void register(DeferredRegister<Item> registry) {
      ITEMS.add(registry.register("rock_chisel", () -> new ChipGear.ExcavationTool(false)));
      ITEMS.add(registry.register("mason_hammer", () -> new ChipGear.ExcavationTool(true)));
      toolSet(registry, "carved_wood", Tiers.WOOD, 86, 0.0F);
      toolSet(registry, "cobblestone", Tiers.STONE, 156, 0.5F);
      toolSet(registry, "stonewood", Tiers.STONE, 210, 0.0F);
      armorSet(registry, "carved_wood", new ChipGear.PlatedMaterial("carved_wood", 5, 1, 2, 2, 1, 0.0F, false));
      armorSet(registry, "cobblestone", new ChipGear.PlatedMaterial("cobblestone", 10, 2, 5, 4, 1, 0.5F, true));
      armorSet(registry, "stonewood", new ChipGear.PlatedMaterial("stonewood", 12, 2, 4, 3, 2, 0.25F, true));
   }

   private static void toolSet(DeferredRegister<Item> registry, String name, Tier tier, int uses, float extraDamage) {
      ITEMS.add(registry.register(name + "_pickaxe", () -> new PickaxeItem(tier, 1, -2.8F, props(uses))));
      ITEMS.add(registry.register(name + "_axe", () -> new AxeItem(tier, 6.0F + extraDamage, -3.15F, props(uses))));
      ITEMS.add(registry.register(name + "_shovel", () -> new ShovelItem(tier, 1.5F, -3.0F, props(uses))));
      ITEMS.add(registry.register(name + "_hoe", () -> new HoeItem(tier, tier == Tiers.WOOD ? 0 : -1, -1.75F, props(uses))));
      ITEMS.add(registry.register(name + "_sword", () -> new SwordItem(tier, 3, -2.4F, props(uses))));
   }

   private static Properties props(int uses) {
      return new Properties().durability(uses);
   }

   private static void armorSet(DeferredRegister<Item> registry, String name, ArmorMaterial material) {
      for (Type part : Type.values()) {
         ITEMS.add(registry.register(name + "_" + part.getName(), () -> new ChipGear.WorkshopArmor(material, part)));
      }
   }

   static final class ExcavationTool extends PickaxeItem {
      final boolean heavy;

      ExcavationTool(boolean heavy) {
         super(heavy ? Tiers.IRON : Tiers.STONE, heavy ? 3 : 0, heavy ? -3.25F : -2.3F, ChipGear.props(heavy ? 286 : 156));
         this.heavy = heavy;
      }

      public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
         tooltip.add(Component.translatable(this.heavy ? "tooltip.pixelhewn.mason_hammer" : "tooltip.pixelhewn.rock_chisel").withStyle(ChatFormatting.GRAY));
      }
   }

   private static record PlatedMaterial(String id, int life, int helmet, int chestplate, int leggings, int boots, float toughness, boolean stone)
      implements ArmorMaterial {
      public int getDurabilityForType(Type type) {
         int base = switch (type) {
            case HELMET -> 11;
            case CHESTPLATE -> 16;
            case LEGGINGS -> 15;
            case BOOTS -> 13;
            default -> throw new IncompatibleClassChangeError();
         };
         return base * this.life;
      }

      public int getDefenseForType(Type type) {
         return switch (type) {
            case HELMET -> this.helmet;
            case CHESTPLATE -> this.chestplate;
            case LEGGINGS -> this.leggings;
            case BOOTS -> this.boots;
            default -> throw new IncompatibleClassChangeError();
         };
      }

      public int getEnchantmentValue() {
         return this.stone ? 8 : 12;
      }

      public SoundEvent getEquipSound() {
         return this.stone ? SoundEvents.ARMOR_EQUIP_CHAIN : SoundEvents.ARMOR_EQUIP_LEATHER;
      }

      public Ingredient getRepairIngredient() {
         return Ingredient.of(new ItemLike[]{this.stone ? (ItemLike)Pixelhewn.STONE_SHARD.get() : (ItemLike)Pixelhewn.SPLINTER.get()});
      }

      public String getName() {
         return "pixelhewn:" + this.id;
      }

      public float getToughness() {
         return this.toughness;
      }

      public float getKnockbackResistance() {
         return 0.0F;
      }
   }

   private static final class WorkshopArmor extends ArmorItem {
      WorkshopArmor(ArmorMaterial material, Type part) {
         super(material, part, new Properties());
      }

      public void initializeClient(Consumer<IClientItemExtensions> consumer) {
         consumer.accept(GearArmorModels.EXTENSIONS);
      }

      public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String overlay) {
         String materialName = ((ChipGear.PlatedMaterial)this.material).id();
         String layer = ArmorTrim.getTrim(entity.level().registryAccess(), stack).isPresent() ? "_layer_" + (slot == EquipmentSlot.LEGS ? "2" : "1") : "_forged";
         return "pixelhewn:textures/models/armor/" + materialName + layer + ".png";
      }
   }
}
