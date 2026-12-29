package dev.pixelhewn;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.joml.Quaternionf;

@EventBusSubscriber(
   modid = "pixelhewn",
   value = {Dist.CLIENT},
   bus = Bus.MOD
)
final class ClientRenderers {
   @SubscribeEvent
   public static void register(RegisterRenderers event) {
      event.registerBlockEntityRenderer((BlockEntityType)Pixelhewn.CARVING.get(), context -> new ClientRenderers.CarvedRenderer());
      event.registerEntityRenderer((EntityType)Pixelhewn.TREE.get(), ClientRenderers.FallingTreeRenderer::new);
      event.registerEntityRenderer((EntityType)Pixelhewn.PIECE.get(), ClientRenderers.MaterialPieceRenderer::new);
   }

   private static void draw(
      ClientRenderers.Mesh mesh,
      BlockState state,
      BlockAndTintGetter level,
      BlockPos pos,
      PoseStack pose,
      MultiBufferSource buffers,
      int[] illumination,
      int hiddenFaces
   ) {
      Minecraft minecraft = Minecraft.getInstance();
      VertexConsumer out = buffers.getBuffer(mesh.layer);

      for (ClientRenderers.Quad quad : mesh.quads) {
         Direction face = quad.face;
         boolean outer = face.getAxisDirection() == AxisDirection.POSITIVE ? quad.plane == 16 : quad.plane == 0;
         if (!outer || (hiddenFaces & 1 << face.get3DDataValue()) == 0) {
            ClientRenderers.Material material = mesh.materials[face.get3DDataValue()];
            int tint = mesh.tint >= 0 ? mesh.tint : (material.tint >= 0 ? minecraft.getBlockColors().getColor(state, level, pos, material.tint) : -1);

            float shade = switch (face) {
               case UP -> 1.0F;
               case DOWN -> 0.53F;
               case NORTH, SOUTH -> 0.83F;
               case EAST, WEST -> 0.7F;
               default -> throw new IncompatibleClassChangeError();
            };
            shade *= quad.shade;
            int red = Math.round((float)(tint >> 16 & 0xFF) * shade);
            int green = Math.round((float)(tint >> 8 & 0xFF) * shade);
            int blue = Math.round((float)(tint & 0xFF) * shade);
            int packed = illumination[face.get3DDataValue()];
            boolean reverse = face == Direction.NORTH || face == Direction.EAST || face == Direction.UP;
            vertex(out, pose.last(), quad, quad.u, quad.v, material.sprite, red, green, blue, packed);
            vertex(out, pose.last(), quad, reverse ? quad.u : quad.endU, reverse ? quad.endV : quad.v, material.sprite, red, green, blue, packed);
            vertex(out, pose.last(), quad, quad.endU, quad.endV, material.sprite, red, green, blue, packed);
            vertex(out, pose.last(), quad, reverse ? quad.endU : quad.u, reverse ? quad.v : quad.endV, material.sprite, red, green, blue, packed);
         }
      }
   }

   private static List<ClientRenderers.Surface> surfaces(BlockState state, VoxelGrid grid, VoxelGrid combined, BlockPos pos, BitSet soot) {
      BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
      if (soot.isEmpty()) {
         return surfaces(state, grid, combined, pos, model);
      } else {
         BitSet clean = grid.cells();
         BitSet charred = (BitSet)clean.clone();
         charred.and(soot);
         if (charred.isEmpty()) {
            return surfaces(state, grid, combined, pos, model);
         } else {
            clean.andNot(charred);
            List<ClientRenderers.Surface> surfaces = new ArrayList<>();
            if (!clean.isEmpty()) {
               surfaces.addAll(surfaces(state, VoxelGrid.fromCells(clean), combined, pos, model));
            }

            surfaces.add(new ClientRenderers.Surface(state, build(state, VoxelGrid.fromCells(charred), combined, pos, model, 5456188)));
            return surfaces;
         }
      }
   }

   private static List<ClientRenderers.Surface> surfaces(BlockState state, VoxelGrid grid, VoxelGrid combined, BlockPos pos, BakedModel model) {
      if (!Botany.sculpted(state)) {
         return List.of(new ClientRenderers.Surface(state, build(state, grid, combined, pos, model, -1)));
      } else {
         ArrayList<ClientRenderers.Surface> parts = new ArrayList<>();
         BitSet leftover = grid.cells();

         for (Botany.Part part : Botany.parts(state)) {
            BitSet occupied = (BitSet)part.cells().clone();
            occupied.and(leftover);
            if (!occupied.isEmpty()) {
               leftover.andNot(occupied);
               parts.add(new ClientRenderers.Surface(state, build(state, VoxelGrid.fromCells(occupied), combined, pos, model, part.color())));
            }
         }

         if (!leftover.isEmpty()) {
            int tint = state.getBlock() instanceof FlowerPotBlock ? 11559498 : 7378763;
            parts.add(new ClientRenderers.Surface(state, build(state, VoxelGrid.fromCells(leftover), combined, pos, model, tint)));
         }

         return parts;
      }
   }

   private static ClientRenderers.Mesh build(BlockState state, VoxelGrid grid, VoxelGrid combined, BlockPos pos, BakedModel model, int tint) {
      List<ClientRenderers.Quad> quads = new ArrayList<>();
      ClientRenderers.Material[] materials = new ClientRenderers.Material[6];
      RandomSource random = RandomSource.create();
      TextureAtlasSprite fiber = tint < 0
         ? null
         : (TextureAtlasSprite)Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(new ResourceLocation("minecraft", "block/white_wool"));

      for (Direction face : Direction.values()) {
         random.setSeed(state.getSeed(pos));
         List<BakedQuad> source = model.getQuads(state, face, random, ModelData.EMPTY, null);
         BakedQuad match = source.isEmpty() ? null : source.get(0);
         if (match == null) {
            random.setSeed(state.getSeed(pos));

            for (BakedQuad quad : model.getQuads(state, null, random, ModelData.EMPTY, null)) {
               if (quad.getDirection() == face) {
                  match = quad;
                  break;
               }
            }
         }

         materials[face.get3DDataValue()] = match != null
            ? new ClientRenderers.Material(match.getSprite(), match.getTintIndex())
            : new ClientRenderers.Material(model.getParticleIcon(ModelData.EMPTY), -1);
         if (fiber != null) {
            materials[face.get3DDataValue()] = new ClientRenderers.Material(fiber, -1);
         }

         int step = face.getAxisDirection().getStep();

         for (int cell = 0; cell < 16; cell++) {
            int[] rows = new int[16];

            for (int v = 0; v < 16; v++) {
               for (int u = 0; u < 16; u++) {
                  if (grid.solid(face, cell, u, v) && !combined.solid(face, cell + step, u, v)) {
                     rows[v] |= 1 << u;
                  }
               }
            }

            int plane = step > 0 ? cell + 1 : cell;
            emitSurface(quads, face, plane, rows, combined);
         }
      }

      random.setSeed(state.getSeed(pos));
      ChunkRenderTypeSet layers = model.getRenderTypes(state, random, ModelData.EMPTY);
      RenderType layer;
      if (fiber != null) {
         layer = Sheets.solidBlockSheet();
      } else if (layers.contains(RenderType.translucent())) {
         layer = Sheets.translucentCullBlockSheet();
      } else if (!layers.contains(RenderType.cutout()) && !layers.contains(RenderType.cutoutMipped())) {
         layer = Sheets.solidBlockSheet();
      } else {
         layer = Sheets.cutoutBlockSheet();
      }

      return new ClientRenderers.Mesh(materials, quads, layer, tint);
   }

   private static void emitSurface(List<ClientRenderers.Quad> quads, Direction face, int plane, int[] rows, VoxelGrid grid) {
      for (int v = 0; v < rows.length; v++) {
         while (rows[v] != 0) {
            int start = Integer.numberOfTrailingZeros(rows[v]);
            int endU = start;

            while (endU < 16 && (rows[v] & 1 << endU) != 0) {
               endU++;
            }

            int mask = (1 << endU - start) - 1 << start;

            int endV;
            for (endV = v; endV < rows.length && (rows[endV] & mask) == mask; endV++) {
               rows[endV] &= ~mask;
            }

            float shade = shadeAt(grid, face, plane, start, v, endU, endV);
            quads.add(new ClientRenderers.Quad(face, plane, start, v, endU, endV, shade));
         }
      }
   }

   private static float shadeAt(VoxelGrid grid, Direction face, int plane, int u, int v, int endU, int endV) {
      if (plane != 0 && plane != 16) {
         int air = face.getAxisDirection() == AxisDirection.POSITIVE ? plane : plane - 1;
         int side = 0;
         if (grid.solid(face, air, u - 1, (v + endV - 1) / 2)) {
            side++;
         }

         if (grid.solid(face, air, endU, (v + endV - 1) / 2)) {
            side++;
         }

         if (grid.solid(face, air, (u + endU - 1) / 2, v - 1)) {
            side++;
         }

         if (grid.solid(face, air, (u + endU - 1) / 2, endV)) {
            side++;
         }

         return 0.91F - (float)side * 0.069F;
      } else {
         return 1.0F;
      }
   }

   private static void vertex(
      VertexConsumer out, Pose pose, ClientRenderers.Quad quad, int u, int v, TextureAtlasSprite sprite, int red, int green, int blue, int light
   ) {
      Direction face = quad.face;
      float p = (float)quad.plane / 16.0F;
      float s = (float)u / 16.0F;
      float t = (float)v / 16.0F;
      float x = face.getAxis() == Axis.X ? p : s;
      float y = face.getAxis() == Axis.Y ? p : t;

      float z = switch (face.getAxis()) {
         case X -> s;
         case Y -> t;
         case Z -> p;
         default -> throw new IncompatibleClassChangeError();
      };
      float texU = face != Direction.NORTH && face != Direction.EAST ? (float)u : (float)(16 - u);
      float texV = face == Direction.UP ? (float)v : (float)(16 - v);
      out.vertex(pose.pose(), x, y, z)
         .color(red, green, blue, 255)
         .uv(sprite.getU((double)texU), sprite.getV((double)texV))
         .overlayCoords(OverlayTexture.NO_OVERLAY)
         .uv2(light)
         .normal(pose.normal(), (float)face.getStepX(), (float)face.getStepY(), (float)face.getStepZ())
         .endVertex();
   }

   private static final class CarvedRenderer implements BlockEntityRenderer<CarvedBlock.Data> {
      private final WeakHashMap<CarvedBlock.Data, ClientRenderers.RenderedPiece> meshes = new WeakHashMap<>();

      public void render(CarvedBlock.Data data, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
         if (data.getLevel() != null) {
            Minecraft minecraft = Minecraft.getInstance();
            BlockState state = data.original;
            ClientRenderers.RenderedPiece mesh = this.meshes.get(data);
            BakedModel model = minecraft.getBlockRenderer().getBlockModel(state);
            if (mesh == null || mesh.revision != data.revision || mesh.model != model) {
               ArrayList<ClientRenderers.Surface> sections = new ArrayList<>();

               for (CarvedBlock.Layer layer : data.layers()) {
                  sections.addAll(ClientRenderers.surfaces(layer.state(), layer.grid(), data.grid, data.getBlockPos(), data.soot));
               }

               mesh = new ClientRenderers.RenderedPiece(data.revision, model, sections);
               this.meshes.put(data, mesh);
            }

            int[] illumination = new int[6];
            int hiddenFaces = 0;

            for (Direction face : Direction.values()) {
               BlockPos adjacent = data.getBlockPos().relative(face);
               int blockLight = Math.max(LightTexture.block(light), data.getLevel().getBrightness(LightLayer.BLOCK, adjacent));
               int skyLight = Math.max(LightTexture.sky(light), data.getLevel().getBrightness(LightLayer.SKY, adjacent));
               illumination[face.get3DDataValue()] = LightTexture.pack(blockLight, skyLight);
               BlockState covering = data.getLevel().getBlockState(adjacent);
               if (covering.canOcclude() && covering.isCollisionShapeFullBlock(data.getLevel(), adjacent)) {
                  hiddenFaces |= 1 << face.get3DDataValue();
               }
            }

            for (ClientRenderers.Surface surface : mesh.surfaces) {
               ClientRenderers.draw(surface.mesh, surface.state, data.getLevel(), data.getBlockPos(), pose, buffers, illumination, hiddenFaces);
            }
         }
      }
   }

   private static final class FallingTreeRenderer extends EntityRenderer<FallingTree> {
      FallingTreeRenderer(Context context) {
         super(context);
         this.shadowRadius = 0.8F;
      }

      public void render(FallingTree tree, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
         float angle = tree.angle(partial);
         float axisX = (float)Math.sin((double)tree.heading());
         float axisZ = -((float)Math.cos((double)tree.heading()));
         pose.pushPose();
         pose.mulPose(new Quaternionf().rotationAxis(angle, axisX, 0.0F, axisZ));

         for (FallingTree.Piece piece : tree.pieces()) {
            BlockPos offset = piece.offset();
            pose.pushPose();
            pose.translate((double)offset.getX() - 0.5, (double)offset.getY(), (double)offset.getZ() - 0.5);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(piece.state(), pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
         }

         pose.popPose();
         super.render(tree, yaw, partial, pose, buffers, light);
      }

      public ResourceLocation getTextureLocation(FallingTree tree) {
         return TextureAtlas.LOCATION_BLOCKS;
      }
   }

   private static record Material(TextureAtlasSprite sprite, int tint) {
   }

   private static final class MaterialPieceRenderer extends EntityRenderer<MaterialPiece> {
      private final WeakHashMap<MaterialPiece, ClientRenderers.RenderedPiece> meshes = new WeakHashMap<>();

      MaterialPieceRenderer(Context context) {
         super(context);
         this.shadowRadius = 0.24F;
      }

      public void render(MaterialPiece piece, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
         if (!piece.grid.shape().isEmpty()) {
            BlockState state = piece.original;
            BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            ClientRenderers.RenderedPiece mesh = this.meshes.get(piece);
            if (mesh == null || mesh.revision != piece.revision || mesh.model != model) {
               mesh = new ClientRenderers.RenderedPiece(
                  piece.revision, model, ClientRenderers.surfaces(state, piece.grid, piece.grid, piece.blockPosition(), piece.soot)
               );
               this.meshes.put(piece, mesh);
            }

            pose.pushPose();
            if (piece.collecting() || !piece.resting() && piece.cutToSize()) {
               Vec3 center = piece.grid.shape().bounds().getCenter();
               float time = (float)piece.tickCount + partial;
               float tilt = Mth.sin(time * 0.64F + (float)piece.getId() * 0.13F) * (piece.collecting() ? 0.28F : 0.36F);
               pose.translate(center.x, center.y, center.z);
               pose.mulPose(new Quaternionf().rotationXYZ(tilt, piece.collecting() ? time * 0.18F : 0.0F, tilt * 0.8F));
               pose.translate(-center.x, -center.y, -center.z);
            }

            int[] illumination = new int[]{light, light, light, light, light, light};

            for (ClientRenderers.Surface surface : mesh.surfaces) {
               ClientRenderers.draw(surface.mesh, surface.state, piece.level(), piece.blockPosition(), pose, buffers, illumination, 0);
            }

            pose.popPose();
            super.render(piece, yaw, partial, pose, buffers, light);
         }
      }

      public ResourceLocation getTextureLocation(MaterialPiece piece) {
         return TextureAtlas.LOCATION_BLOCKS;
      }
   }

   private static record Mesh(ClientRenderers.Material[] materials, List<ClientRenderers.Quad> quads, RenderType layer, int tint) {
   }

   private static record Quad(Direction face, int plane, int u, int v, int endU, int endV, float shade) {
   }

   private static record RenderedPiece(int revision, BakedModel model, List<ClientRenderers.Surface> surfaces) {
   }

   private static record Surface(BlockState state, ClientRenderers.Mesh mesh) {
   }
}
