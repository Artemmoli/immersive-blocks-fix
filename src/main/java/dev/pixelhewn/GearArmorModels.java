package dev.pixelhewn;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ArmorItem.Type;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

final class GearArmorModels {
   private static final String[] PARTS = new String[]{"head", "hat", "body", "right_arm", "left_arm", "right_leg", "left_leg"};
   private static final Map<GearArmorModels.Key, HumanoidModel<LivingEntity>> BAKED = new HashMap<>();
   static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
      public HumanoidModel<?> getHumanoidArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
         if (ArmorTrim.getTrim(entity.level().registryAccess(), stack).isPresent()) {
            return original;
         } else {
            ArmorItem armor = (ArmorItem)stack.getItem();
            return GearArmorModels.BAKED.computeIfAbsent(new GearArmorModels.Key(armor.getMaterial().getName(), armor.getType()), GearArmorModels::bake);
         }
      }
   };

   private static HumanoidModel<LivingEntity> bake(GearArmorModels.Key key) {
      JsonObject material = GearArmorModels.Geometry.DATA.getAsJsonObject(key.material.substring("pixelhewn".length() + 1));
      JsonObject equipment = material.getAsJsonObject(key.type.getName());
      MeshDefinition mesh = new MeshDefinition();

      for (String part : PARTS) {
         CubeListBuilder cubes = CubeListBuilder.create();
         JsonArray definitions = equipment.getAsJsonArray(part);
         if (definitions != null) {
            for (JsonElement definition : definitions) {
               JsonObject cuboid = definition.getAsJsonObject();
               JsonArray uv = cuboid.getAsJsonArray("uv");
               JsonArray origin = cuboid.getAsJsonArray("origin");
               JsonArray size = cuboid.getAsJsonArray("size");
               cubes.texOffs(uv.get(0).getAsInt(), uv.get(1).getAsInt())
                  .addBox(coordinate(origin, 0), coordinate(origin, 1), coordinate(origin, 2), coordinate(size, 0), coordinate(size, 1), coordinate(size, 2));
            }
         }

         mesh.getRoot().addOrReplaceChild(part, cubes, PartPose.ZERO);
      }

      int textureSize = GsonHelper.getAsInt(GearArmorModels.Geometry.DATA, "textureSize");
      return new HumanoidModel(LayerDefinition.create(mesh, textureSize, textureSize).bakeRoot());
   }

   private static float coordinate(JsonArray values, int axis) {
      return values.get(axis).getAsFloat();
   }

   private static final class Geometry {
      static final JsonObject DATA = read();

      private static JsonObject read() {
         InputStream stream = Objects.requireNonNull(
            GearArmorModels.class.getResourceAsStream("/assets/pixelhewn/models/workshop_armor.json"), "Missing workshop armor model"
         );

         try {
            JsonObject var2;
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
               var2 = JsonParser.parseReader(reader).getAsJsonObject();
            }

            return var2;
         } catch (IOException var6) {
            throw new UncheckedIOException(var6);
         }
      }
   }

   private static record Key(String material, Type type) {
   }
}
