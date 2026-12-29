package dev.pixelhewn;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityType.Builder;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.ForgeConfigSpec.BooleanValue;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig.Type;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

@Mod("pixelhewn")
public final class Pixelhewn {
   public static final String ID = "pixelhewn";
   private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, "pixelhewn");
   private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "pixelhewn");
   private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, "pixelhewn");
   private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, "pixelhewn");
   private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, "pixelhewn");
   private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "pixelhewn");
   private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, "pixelhewn");
   static final RegistryObject<Block> BRACE = BLOCKS.register(
      "mine_brace", () -> new MineBrace(Properties.of().strength(1.25F, 3.0F).sound(SoundType.WOOD).noOcclusion())
   );
   static final RegistryObject<Item> BRACE_ITEM = ITEMS.register(
      "mine_brace", () -> new BlockItem((Block)BRACE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> CARVED = BLOCKS.register(
      "carved", () -> new CarvedBlock(Properties.of().strength(1.5F).noOcclusion().dynamicShape().forceSolidOn().pushReaction(PushReaction.BLOCK).noLootTable())
   );
   public static final RegistryObject<BlockEntityType<CarvedBlock.Data>> CARVING = BLOCK_ENTITIES.register(
      "carved", () -> Builder.of(CarvedBlock.Data::new, new Block[]{(Block)CARVED.get()}).build(null)
   );
   public static final RegistryObject<EntityType<FallingTree>> TREE = ENTITIES.register(
      "falling_tree",
      () -> net.minecraft.world.entity.EntityType.Builder.of(FallingTree::new, MobCategory.MISC)
            .sized(0.48F, 0.48F)
            .clientTrackingRange(12)
            .updateInterval(1)
            .build("pixelhewn:falling_tree")
   );
   public static final RegistryObject<EntityType<MaterialPiece>> PIECE = ENTITIES.register(
      "wood_piece",
      () -> net.minecraft.world.entity.EntityType.Builder.of(MaterialPiece::new, MobCategory.MISC)
            .sized(1.0F, 1.0F)
            .clientTrackingRange(10)
            .updateInterval(1)
            .build("pixelhewn:wood_piece")
   );
   public static final RegistryObject<Item> SPLINTER = ITEMS.register(
      "wood_splinter", () -> new PlaceableChip(new net.minecraft.world.item.Item.Properties().stacksTo(64))
   );
   public static final RegistryObject<Item> STONE_SHARD = ITEMS.register(
      "stone_shard", () -> new PlaceableChip(new net.minecraft.world.item.Item.Properties().stacksTo(64))
   );
   public static final RegistryObject<Item> CHIP = ITEMS.register(
      "material_chip", () -> new MaterialChipItem(new net.minecraft.world.item.Item.Properties().stacksTo(64))
   );
   static final RegistryObject<SimpleParticleType> EMBER = PARTICLES.register("pixel_ember", () -> new SimpleParticleType(false));
   public static final RegistryObject<RecipeSerializer<ChipRecoveryRecipe>> RECOVER_CHIPS = RECIPES.register(
      "recover_chips", () -> new SimpleCraftingRecipeSerializer(ChipRecoveryRecipe::new)
   );
   static final RegistryObject<CreativeModeTab> WORKSHOP = TABS.register(
      "workshop",
      () -> CreativeModeTab.builder()
            .title(Component.translatable("tab.pixelhewn.workshop"))
            .icon(() -> MaterialChipItem.yield(Blocks.STONE, new ItemStack((ItemLike)STONE_SHARD.get()), 18, 18))
            .displayItems((params, display) -> {
               ChipGear.items().forEach(item -> display.accept((ItemLike)item.get()));
               display.accept((ItemLike)BRACE_ITEM.get());
               display.accept((ItemLike)SPLINTER.get());
               display.accept((ItemLike)STONE_SHARD.get());

               for (Block block : BuiltInRegistries.BLOCK) {
                  if (block.asItem() != Items.AIR && block != CARVED.get()) {
                     BlockState state = block.defaultBlockState();
                     if (!state.is(Mining.NO_EXCAVATION)) {
                        if (state.is(BlockTags.LOGS)) {
                           display.accept(MaterialChipItem.yield(block, new ItemStack((ItemLike)SPLINTER.get()), 4, 4));
                        } else if (block != Blocks.STONE && block != Blocks.COBBLESTONE) {
                           display.accept(MaterialChipItem.yield(block, new ItemStack(block.asItem()), 32, 128));
                        } else {
                           display.accept(MaterialChipItem.yield(block, new ItemStack((ItemLike)STONE_SHARD.get()), 18, 18));
                        }
                     }
                  }
               }
            })
            .build()
   );
   private static final net.minecraftforge.common.ForgeConfigSpec.Builder CONFIG = new net.minecraftforge.common.ForgeConfigSpec.Builder();
   public static final BooleanValue TREES = CONFIG.comment("Natural trees tip over when the lowest log is severed.").define("fallingTrees", true);
   public static final BooleanValue CAVES = CONFIG.comment("Undercut, weakly anchored natural rock can fall and damage nearby entities.")
      .define("caveIns", true);
   public static final BooleanValue SETTLING = CONFIG.comment("Disconnected blocks and pixel sections fall after nearby excavation.")
      .define("pixelGravity", true);
   static final BooleanValue BLASTS = CONFIG.comment("Terrain-damaging explosions excavate voxel craters.").define("pixelExplosions", true);
   static final BooleanValue BURNS = CONFIG.comment("Spreading fire consumes exposed pixels on carvable, flammable blocks.").define("pixelFire", true);
   private static final ForgeConfigSpec SPEC = CONFIG.build();
   static final SimpleChannel NETWORK = NetworkRegistry.newSimpleChannel(id("mining"), () -> "9", "9"::equals, "9"::equals);

   public Pixelhewn() {
      IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
      BLOCKS.register(bus);
      BLOCK_ENTITIES.register(bus);
      ENTITIES.register(bus);
      PARTICLES.register(bus);
      ChipGear.register(ITEMS);
      ITEMS.register(bus);
      RECIPES.register(bus);
      TABS.register(bus);
      ModLoadingContext.get().registerConfig(Type.SERVER, SPEC);
      Mining.registerPackets();
      StrikeFX.register();
      MaterialPiece.registerPackets();
   }

   static ResourceLocation id(String path) {
      return new ResourceLocation("pixelhewn", path);
   }
}
