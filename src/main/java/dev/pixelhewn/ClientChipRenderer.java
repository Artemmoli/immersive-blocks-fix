package dev.pixelhewn;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

final class ClientChipRenderer extends BlockEntityWithoutLevelRenderer {
   private static final int[] LEFT = new int[]{5, 4, 3, 2, 2, 3, 4, 5, 7};
   private static final int[] RIGHT = new int[]{11, 13, 13, 14, 14, 12, 12, 11, 9};

   static IClientItemExtensions extensions() {
      return new IClientItemExtensions() {
         private ClientChipRenderer renderer;

         public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (this.renderer == null) {
               this.renderer = new ClientChipRenderer(Minecraft.getInstance());
            }

            return this.renderer;
         }
      };
   }

   private ClientChipRenderer(Minecraft minecraft) {
      super(minecraft.getBlockEntityRenderDispatcher(), minecraft.getEntityModels());
   }

   public void renderByItem(ItemStack item, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
      Minecraft minecraft = Minecraft.getInstance();
      MaterialChipItem.Contents contents = MaterialChipItem.contents(item);
      Block block = contents == null ? Blocks.STONE : contents.source();
      TextureAtlasSprite sprite = minecraft.getBlockRenderer().getBlockModel(block.defaultBlockState()).getParticleIcon();
      if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
         sprite = (TextureAtlasSprite)minecraft.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(new ResourceLocation("minecraft", "block/stone"));
      }

      VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
      Pose transform = pose.last();

      for (int row = 0; row < LEFT.length; row++) {
         float left = (float)LEFT[row];
         float right = (float)RIGHT[row];
         float bottom = (float)(row + 3);
         float top = bottom + 1.0F;
         quad(out, transform, sprite, left - 0.45F, right + 0.45F, bottom - 0.44F, top + 0.21F, 0.48F, 91, light, overlay);
         quad(out, transform, sprite, left, right, bottom, top, 0.52F, row >= 6 ? 255 : 223, light, overlay);
      }
   }

   private static void quad(
      VertexConsumer out, Pose pose, TextureAtlasSprite sprite, float left, float right, float bottom, float top, float z, int color, int light, int overlay
   ) {
      vertex(out, pose, sprite, left, bottom, z, color, light, overlay);
      vertex(out, pose, sprite, right, bottom, z, color, light, overlay);
      vertex(out, pose, sprite, right, top, z, color, light, overlay);
      vertex(out, pose, sprite, left, top, z, color, light, overlay);
   }

   private static void vertex(VertexConsumer out, Pose pose, TextureAtlasSprite sprite, float x, float y, float z, int color, int light, int overlay) {
      out.vertex(pose.pose(), x / 16.0F, y / 16.0F, z)
         .color(color, color, color, 255)
         .uv(sprite.getU((double)x), sprite.getV((double)(16.0F - y)))
         .overlayCoords(overlay)
         .uv2(light)
         .normal(pose.normal(), 0.0F, 0.0F, 1.0F)
         .endVertex();
   }
}
