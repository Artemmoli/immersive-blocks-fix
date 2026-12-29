package dev.pixelhewn;

import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent.Init.Post;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.commons.lang3.math.NumberUtils;

@EventBusSubscriber(
   modid = "pixelhewn",
   value = {Dist.CLIENT}
)
public final class CreditsScreen extends Screen {
   private static final Component CREDIT = Component.literal("IMMERSIVE BLOCKS - XzcNox");
   private static final int PIXEL = 3;
   private static final int TILE = 48;
   private static final int TEXT = 16773597;
   private static final int MUTED = -5330532;
   private static final int GOLD = -14470;
   private static final int TEAL = -7479088;
   private static final int[] CHIP_COLORS = new int[]{8816774, 6382690, 10921892, 13684668, 9867908};
   private final Screen parent;
   private final RandomSource random = RandomSource.create();
   private final List<CreditsScreen.Chip> chips = new ArrayList<>();
   private final BitSet cuts = new BitSet();
   private final BitSet veins = new BitSet();
   private final int[] upgrades = new int[CreditsScreen.Upgrade.values().length];
   private CreditsScreen.Box quarry;
   private CreditsScreen.Box pickaxeRest;
   private CreditsScreen.Box balance;
   private CreditsScreen.Box nextFace;
   private CreditsScreen.Box back;
   private int columns;
   private int rows;
   private int removed;
   private int shards;
   private int faces;
   private boolean holding;
   private boolean striking;
   private int cursorX;
   private int cursorY;
   private boolean dirty;
   private int saveDelay;
   private long strikeAt = -1000L;
   private int strikeX;
   private int strikeY;
   private long collectAt = -1000L;
   private long purchaseAt = -1000L;
   private int lastReward;
   private CreditsScreen.Upgrade purchased;
   private int shopX;
   private int shopWidth;
   private int rowSpacing;

   private CreditsScreen(Screen parent) {
      super(CREDIT);
      this.parent = parent;
      this.load();
   }

   @SubscribeEvent
   public static void addCreditsButton(Post event) {
      if (event.getScreen() instanceof TitleScreen title) {
         Button var3 = Button.builder(Component.literal("C"), ignored -> Minecraft.getInstance().setScreen(new CreditsScreen(title)))
            .bounds(8, 8, 21, 17)
            .tooltip(Tooltip.create(Component.literal("Immersive Blocks Quarry")))
            .build();
         event.addListener(var3);
      }
   }

   protected void init() {
      int margin = this.width >= 405 ? 19 : 10;
      int gap = 12;
      this.shopWidth = Math.min(159, Math.max(114, this.width * 33 / 100));
      this.shopX = this.width - margin - this.shopWidth;
      int fieldWidth = this.shopX - margin - gap;
      int top = 35;
      int bottom = this.height - 51;
      this.quarry = new CreditsScreen.Box(margin, top + 15, fieldWidth, Math.max(6, bottom - top - 15));
      this.pickaxeRest = new CreditsScreen.Box(margin, this.height - 45, Math.min(147, fieldWidth), 23);
      this.balance = new CreditsScreen.Box(this.shopX, top, this.shopWidth, 30);
      this.rowSpacing = Math.max(24, Math.min(38, (bottom - top - 56) / 4));
      this.nextFace = new CreditsScreen.Box(this.shopX, bottom - 18, this.shopWidth, 18);
      this.back = new CreditsScreen.Box(this.width - margin - 38, 8, 38, 16);
      int previousColumns = this.columns;
      int previousRows = this.rows;
      BitSet previousCuts = (BitSet)this.cuts.clone();
      this.columns = this.quarry.w / 3;
      this.rows = this.quarry.h / 3;
      this.generateFace();
      if (!previousCuts.isEmpty() && previousColumns > 0 && previousRows > 0) {
         for (int y = 0; y < this.rows; y++) {
            int oldY = (int)(((double)y + 0.5) * (double)previousRows / (double)this.rows);

            for (int x = 0; x < this.columns; x++) {
               int oldX = (int)(((double)x + 0.5) * (double)previousColumns / (double)this.columns);
               if (previousCuts.get(oldY * previousColumns + oldX)) {
                  this.cuts.set(y * this.columns + x);
               }
            }
         }

         this.removed = this.cuts.cardinality();
      }
   }

   public void tick() {
      if (this.dirty && --this.saveDelay <= 0) {
         this.save();
      }

      if (this.striking && this.holding && this.quarry.contains((double)this.cursorX, (double)this.cursorY)) {
         this.cutAt(this.cursorX, this.cursorY);
      }
   }

   private void generateFace() {
      this.cuts.clear();
      this.chips.clear();
      this.veins.clear();
      this.removed = 0;
      this.striking = false;
      RandomSource veinRandom = RandomSource.create(54389L + 20271L * (long)this.faces);

      for (int n = 0; n < 7 + Math.min(8, this.faces) && this.columns > 0 && this.rows > 0; n++) {
         int x = veinRandom.nextInt(this.columns);
         int y = veinRandom.nextInt(this.rows);
         int orientation = veinRandom.nextBoolean() ? 1 : -1;

         for (int i = -4; i <= 4; i++) {
            int px = x + i;
            int py = y + i * orientation / 2 + veinRandom.nextInt(3) - 1;
            if (px >= 0 && px < this.columns && py >= 0 && py < this.rows) {
               this.veins.set(py * this.columns + px);
            }
         }
      }
   }

   private boolean deeperAvailable() {
      return this.removed > 0 && (long)this.removed * 100L >= (long)(this.columns * this.rows) * 60L;
   }

   private void cutAt(int x, int y) {
      long now = Util.getMillis();
      if (now - this.strikeAt >= (long)(410 - this.rank(CreditsScreen.Upgrade.HASTE) * 58)) {
         this.strike(x, y, now);
      }
   }

   public boolean mouseReleased(double x, double y, int button) {
      if (button == 0) {
         this.striking = false;
      }

      return super.mouseReleased(x, y, button);
   }

   public void removed() {
      if (this.dirty) {
         this.save();
      }
   }

   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }

   public boolean mouseClicked(double x, double y, int button) {
      if (button == 1 && this.holding) {
         this.holding = false;
         this.striking = false;
         return true;
      } else if (button != 0) {
         return super.mouseClicked(x, y, button);
      } else if (this.back.contains(x, y)) {
         this.onClose();
         return true;
      } else if (this.pickaxeRest.contains(x, y)) {
         this.holding = !this.holding;
         this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_PICKUP, 1.2F));
         return true;
      } else if (this.nextFace.contains(x, y)) {
         if (!this.deeperAvailable()) {
            return true;
         } else {
            int bonus = 24 + Math.min(100, this.faces * 5);
            this.faces++;
            this.shards = Math.min(9999999, this.shards + bonus);
            this.generateFace();
            this.sound((SoundEvent)SoundEvents.NOTE_BLOCK_CHIME.get(), 0.93F);
            this.save();
            return true;
         }
      } else {
         for (CreditsScreen.Upgrade upgrade : CreditsScreen.Upgrade.values()) {
            if (this.upgradeBox(upgrade).contains(x, y)) {
               int current = this.upgrades[upgrade.ordinal()];
               if (current < upgrade.max && this.shards >= upgrade.cost(current)) {
                  this.shards = this.shards - upgrade.cost(current);
                  this.upgrades[upgrade.ordinal()]++;
                  this.purchased = upgrade;
                  this.purchaseAt = Util.getMillis();
                  this.sound((SoundEvent)SoundEvents.NOTE_BLOCK_CHIME.get(), 1.13F + (float)current * 0.09F);
                  this.save();
               }

               return true;
            }
         }

         if (this.holding && this.quarry.contains(x, y)) {
            this.cursorX = (int)x;
            this.cursorY = (int)y;
            this.striking = true;
            this.cutAt(this.cursorX, this.cursorY);
            return true;
         } else {
            return false;
         }
      }
   }

   private void strike(int x, int y, long now) {
      this.strikeX = x;
      this.strikeY = y;
      this.strikeAt = now;
      int centerX = (x - this.quarry.x) / 3;
      int centerY = (y - this.quarry.y) / 3;
      int area = this.rank(CreditsScreen.Upgrade.AREA);
      int power = this.rank(CreditsScreen.Upgrade.POWER);
      int radiusX = 5 + area * 2;
      int radiusY = 4 + area;
      int hit = 0;
      int gems = 0;

      for (int row = -radiusY; row <= radiusY; row++) {
         for (int col = -radiusX; col <= radiusX; col++) {
            int px = centerX + col;
            int py = centerY + row;
            if (px >= 0 && px < this.columns && py >= 0 && py < this.rows) {
               double dx = (double)col / (double)radiusX;
               double dy = (double)row / (double)radiusY;
               if (!(dx * dx + dy * dy + 0.18 * Math.sin((double)px * 1.47 + (double)py * 2.1) > 1.0) && !this.cuts.get(py * this.columns + px)) {
                  this.cuts.set(py * this.columns + px);
                  hit++;
                  boolean ore = this.veins.get(py * this.columns + px);
                  if (ore) {
                     gems++;
                  }

                  if (this.chips.size() < 180 && (ore || this.random.nextFloat() <= 0.38F)) {
                     this.chips
                        .add(
                           new CreditsScreen.Chip(
                              this.quarry.x + px * 3 + 1,
                              this.quarry.y + py * 3 + 1,
                              (this.random.nextFloat() - 0.5F) * 170.0F,
                              -24.0F - this.random.nextFloat() * 115.0F,
                              ore ? this.layer().tint & 16777215 : CHIP_COLORS[this.random.nextInt(CHIP_COLORS.length)],
                              now
                           )
                        );
                  }
               }
            }
         }
      }

      if (hit != 0) {
         this.removed += hit;
         this.lastReward = Math.max(1, hit / (17 - 2 * power)) * (1 + this.rank(CreditsScreen.Upgrade.YIELD))
            + gems * (2 + Math.min(3, this.faces / 2))
            + Math.min(12, this.faces) * hit / 30;
         this.shards = Math.min(9999999, this.shards + this.lastReward);
         this.collectAt = now;
         if (!this.dirty) {
            this.saveDelay = 20;
         }

         this.dirty = true;
         this.sound(SoundEvents.STONE_BREAK, 0.85F + this.random.nextFloat() * 0.29F);
      } else {
         this.sound(SoundEvents.STONE_HIT, 0.66F);
      }
   }

   private CreditsScreen.Layer layer() {
      return CreditsScreen.Layer.VALUES[Math.floorMod(this.faces, CreditsScreen.Layer.VALUES.length)];
   }

   public void render(GuiGraphics gui, int mouseX, int mouseY, float partial) {
      this.cursorX = mouseX;
      this.cursorY = mouseY;
      gui.fillGradient(0, 0, this.width, this.height, -14472660, -15723239);
      int margin = this.quarry.x;
      gui.hLine(margin, this.width - margin, 28, -11446445);
      gui.drawString(this.font, CREDIT, margin, 12, 16773597);
      this.button(gui, this.back, "Back", this.back.contains((double)mouseX, (double)mouseY), true);
      long now = Util.getMillis();
      this.drawQuarry(gui, now);
      CreditsScreen.Layer stratum = this.layer();
      int percent = this.removed * 100 / Math.max(1, this.columns * this.rows);
      gui.drawString(this.font, stratum.title, margin, this.quarry.y - 12, stratum.tint);
      String progress = percent + "%";
      gui.drawString(this.font, progress, this.quarry.x + this.quarry.w - this.font.width(progress), this.quarry.y - 12, -5330532);
      int cleared = Math.min(this.quarry.w - 2, Math.round((float)((this.quarry.w - 2) * percent) / 60.0F));
      gui.fill(this.quarry.x + 1, this.quarry.y + this.quarry.h - 3, this.quarry.x + 1 + cleared, this.quarry.y + this.quarry.h - 1, stratum.tint);
      String thanks = "THANK YOU FOR DOWNLOADING IMMERSIVE BLOCKS";
      float fit = Math.min(1.0F, ((float)this.width - 2.0F * (float)margin) / (float)this.font.width(thanks));
      gui.pose().pushPose();
      gui.pose().translate((float)margin, (float)(this.height - 14), 0.0F);
      gui.pose().scale(fit, fit, 1.0F);
      gui.drawString(this.font, thanks, 0, 0, -3422795);
      gui.pose().popPose();
      panel(gui, this.balance, -14340560, -10518666);
      gui.drawString(this.font, "STONE SHARDS", this.balance.x + 8, this.balance.y + 5, -7479088);
      gui.drawString(this.font, NumberFormat.getIntegerInstance(Locale.ROOT).format((long)this.shards), this.balance.x + 8, this.balance.y + 17, 16773597);
      gui.renderItem(new ItemStack((ItemLike)Pixelhewn.STONE_SHARD.get()), this.balance.x + this.balance.w - 25, this.balance.y + 7);

      for (CreditsScreen.Upgrade upgrade : CreditsScreen.Upgrade.values()) {
         this.drawUpgrade(gui, upgrade, mouseX, mouseY, now);
      }

      this.button(
         gui,
         this.nextFace,
         this.deeperAvailable() ? "Descend • +" + (24 + Math.min(100, this.faces * 5)) : "Clear 60% to descend",
         this.nextFace.contains((double)mouseX, (double)mouseY),
         this.deeperAvailable()
      );
      this.drawTool(gui, mouseX, mouseY, now);
   }

   private void drawQuarry(GuiGraphics gui, long now) {
      CreditsScreen.Layer layer = this.layer();
      gui.enableScissor(this.quarry.x, this.quarry.y, this.quarry.x + this.quarry.w, this.quarry.y + this.quarry.h);

      for (int y = this.quarry.y; y < this.quarry.y + this.quarry.h; y += 48) {
         for (int x = this.quarry.x; x < this.quarry.x + this.quarry.w; x += 48) {
            gui.blit(layer.texture, x, y, 48, 48, 0.0F, 0.0F, 16, 16, 16, 16);
            gui.fill(x, y, x + 48, y + 1, 1595481634);
            gui.fill(x, y, x + 1, y + 48, 1428301354);
         }
      }

      for (int y = 0; y < this.rows; y++) {
         for (int x = 0; x < this.columns; x++) {
            int left = this.quarry.x + x * 3;
            int top = this.quarry.y + y * 3;
            if (this.cuts.get(y * this.columns + x)) {
               int color = (x * 9 + y * 7) % 11 > 2 ? -13617350 : -14407122;
               gui.fill(left, top, left + 3, top + 3, color);
               if (x == 0 || !this.cuts.get(y * this.columns + x - 1)) {
                  gui.fill(left, top, left + 1, top + 3, -9473690);
               }

               if (y == 0 || !this.cuts.get((y - 1) * this.columns + x)) {
                  gui.fill(left, top, left + 3, top + 1, -15262687);
               }
            } else if (this.veins.get(y * this.columns + x)) {
               gui.fill(left + 1, top + 1, left + 3, top + 3, layer.tint);
               if ((x + y) % 3 == 0) {
                  gui.fill(left, top, left + 1, top + 2, -973671721);
               }
            }
         }
      }

      gui.fillGradient(this.quarry.x, this.quarry.y, this.quarry.x + this.quarry.w, this.quarry.y + this.quarry.h, 571545629, 1930499866);
      if (!this.holding && this.removed == 0) {
         String message = "Pick up the pickaxe below";
         int mid = this.quarry.x + this.quarry.w / 2;
         gui.fill(
            mid - this.font.width(message) / 2 - 6,
            this.quarry.y + this.quarry.h / 2 - 5,
            mid + this.font.width(message) / 2 + 6,
            this.quarry.y + this.quarry.h / 2 + 13,
            -1088280277
         );
         gui.drawCenteredString(this.font, message, mid, this.quarry.y + this.quarry.h / 2, 16773597);
      }

      this.drawParticles(gui, now);
      gui.disableScissor();
      gui.renderOutline(this.quarry.x, this.quarry.y, this.quarry.w, this.quarry.h, -6187140);
   }

   private void drawParticles(GuiGraphics gui, long now) {
      this.chips.removeIf(chip -> now - chip.start > 790L);

      for (CreditsScreen.Chip chip : this.chips) {
         float t = (float)(now - chip.start) / 1000.0F;
         int x = Math.round((float)chip.x + chip.vx * t);
         int y = Math.round((float)chip.y + chip.vy * t + 226.0F * t * t);
         int alpha = Mth.clamp(255 - Math.round(t * 205.0F), 0, 255);
         gui.fill(x, y, x + (t < 0.19F ? 4 : 3), y + 3, chip.color | alpha << 24);
      }

      float impact = (float)(now - this.strikeAt) / 220.0F;
      if (impact >= 0.0F && impact < 1.0F) {
         int r = (int)(3.0F + 22.0F * impact);
         int color = (int)(170.0F * (1.0F - impact)) << 24 | 16766111;
         gui.hLine(this.strikeX - r, this.strikeX + r, this.strikeY, color);
         gui.vLine(this.strikeX, this.strikeY - r, this.strikeY + r, color);
      }

      float elapsed = (float)(now - this.collectAt) / 730.0F;
      if (elapsed >= 0.0F && elapsed < 1.0F) {
         int alpha = Mth.clamp(255 - Math.round(elapsed * 200.0F), 48, 255);
         gui.drawCenteredString(this.font, "+" + this.lastReward, this.strikeX, this.strikeY - 12 - Math.round(elapsed * 20.0F), alpha << 24 | 16762746);
      }
   }

   private void drawTool(GuiGraphics gui, int mouseX, int mouseY, long now) {
      panel(gui, this.pickaxeRest, -14340560, this.pickaxeRest.contains((double)mouseX, (double)mouseY) ? -14470 : -10524315);
      gui.renderItem(this.tool(), this.pickaxeRest.x + 4, this.pickaxeRest.y + 3);
      gui.drawString(this.font, this.holding ? "Put pickaxe down" : "Pick up pickaxe", this.pickaxeRest.x + 22, this.pickaxeRest.y + 8, 16773597);
      if (this.holding && this.quarry.contains((double)mouseX, (double)mouseY)) {
         float phase = Mth.clamp((float)(now - this.strikeAt) / 250.0F, 0.0F, 1.0F);
         gui.pose().pushPose();
         gui.pose().translate((float)(mouseX + 12), (float)(mouseY + 14), 211.0F);
         gui.pose().mulPose(Axis.ZP.rotationDegrees(-68.0F * Mth.sin(phase * (float) Math.PI)));
         gui.pose().scale(1.8F, 1.8F, 1.0F);
         gui.renderItem(this.tool(), -8, -8);
         gui.pose().popPose();
      }
   }

   private ItemStack tool() {
      return new ItemStack(switch (this.rank(CreditsScreen.Upgrade.POWER)) {
         case 0 -> Items.WOODEN_PICKAXE;
         case 1 -> Items.STONE_PICKAXE;
         case 2 -> Items.IRON_PICKAXE;
         case 3 -> Items.DIAMOND_PICKAXE;
         default -> Items.NETHERITE_PICKAXE;
      });
   }

   private void drawUpgrade(GuiGraphics gui, CreditsScreen.Upgrade upgrade, int x, int y, long now) {
      CreditsScreen.Box box = this.upgradeBox(upgrade);
      int level = this.rank(upgrade);
      int price = upgrade.cost(level);
      boolean max = level == upgrade.max;
      boolean buy = !max && price <= this.shards;
      boolean flash = this.purchased == upgrade && now - this.purchaseAt < 440L;
      int trim = flash ? -7479088 : (box.contains((double)x, (double)y) && buy ? -14470 : (buy ? -9469063 : -12235443));
      panel(gui, box, flash ? -13547193 : -14538197, trim);
      gui.drawString(this.font, upgrade.title, box.x + 6, box.y + 4, !buy && !max ? -5330532 : 16773597);
      gui.drawString(
         this.font, max ? "Maxed" : "Lv " + level + "  •  " + price + " shards", box.x + 6, box.y + box.h - 10, max ? -7479088 : (buy ? -14470 : -5330532)
      );
   }

   private CreditsScreen.Box upgradeBox(CreditsScreen.Upgrade upgrade) {
      int start = this.balance.y + this.balance.h + 5;
      return new CreditsScreen.Box(this.shopX, start + upgrade.ordinal() * this.rowSpacing, this.shopWidth, this.rowSpacing - 3);
   }

   private static void panel(GuiGraphics gui, CreditsScreen.Box box, int base, int line) {
      gui.fill(box.x, box.y, box.x + box.w, box.y + box.h, base);
      gui.renderOutline(box.x, box.y, box.w, box.h, line);
   }

   private void button(GuiGraphics gui, CreditsScreen.Box box, String text, boolean hover, boolean enabled) {
      panel(gui, box, hover && enabled ? -12827328 : -14012368, hover && enabled ? -14470 : -11445935);
      gui.drawCenteredString(this.font, text, box.x + box.w / 2, box.y + (box.h - 8) / 2, enabled ? 16773597 : -5330532);
   }

   private int rank(CreditsScreen.Upgrade upgrade) {
      return this.upgrades[upgrade.ordinal()];
   }

   private void sound(SoundEvent sound, float pitch) {
      this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
   }

   private void load() {
      Path path = FMLPaths.CONFIGDIR.get().resolve("immersive-blocks-quarry.properties");
      if (Files.isRegularFile(path)) {
         Properties state = new Properties();

         try (InputStream in = Files.newInputStream(path)) {
            state.load(in);
            this.shards = number(state, "shards", 9999999);
            this.faces = number(state, "faces", 1000000);

            for (CreditsScreen.Upgrade upgrade : CreditsScreen.Upgrade.values()) {
               this.upgrades[upgrade.ordinal()] = number(state, upgrade.name(), upgrade.max);
            }

            this.columns = number(state, "columns", 8192);
            this.rows = number(state, "rows", 8192);
            String savedCuts = state.getProperty("cut", "");
            if ((long)savedCuts.length() <= ((long)this.columns * (long)this.rows + 23L) / 24L * 4L) {
               this.cuts.or(BitSet.valueOf(Base64.getDecoder().decode(savedCuts)));
            }
         } catch (IOException var10) {
            LogUtils.getLogger().warn("Couldn't read quarry progress", var10);
         } catch (IllegalArgumentException var11) {
            LogUtils.getLogger().warn("Couldn't read the saved quarry face", var11);
         }
      }
   }

   private void save() {
      Path path = FMLPaths.CONFIGDIR.get().resolve("immersive-blocks-quarry.properties");
      Properties state = new Properties();
      state.setProperty("shards", Integer.toString(this.shards));
      state.setProperty("faces", Integer.toString(this.faces));
      state.setProperty("columns", Integer.toString(this.columns));
      state.setProperty("rows", Integer.toString(this.rows));
      state.setProperty("cut", Base64.getEncoder().encodeToString(this.cuts.toByteArray()));

      for (CreditsScreen.Upgrade upgrade : CreditsScreen.Upgrade.values()) {
         state.setProperty(upgrade.name(), Integer.toString(this.rank(upgrade)));
      }

      Path temporary = path.resolveSibling(path.getFileName() + ".tmp");

      try {
         try (OutputStream out = Files.newOutputStream(temporary)) {
            state.store(out, "Immersive Blocks Quarry");
         }

         try {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException var8) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
         }

         this.dirty = false;
      } catch (IOException var10) {
         LogUtils.getLogger().warn("Couldn't save quarry progress", var10);
         this.dirty = true;
         this.saveDelay = 100;
      }
   }

   private static int number(Properties properties, String key, int max) {
      return Mth.clamp(NumberUtils.toInt(properties.getProperty(key)), 0, max);
   }

   private static record Box(int x, int y, int w, int h) {
      boolean contains(double pointX, double pointY) {
         return pointX >= (double)this.x && pointX < (double)(this.x + this.w) && pointY >= (double)this.y && pointY < (double)(this.y + this.h);
      }
   }

   private static record Chip(int x, int y, float vx, float vy, int color, long start) {
   }

   private static enum Layer {
      STONE("Surface Stone", "stone", -8203851),
      GRANITE("Granite Seam", "granite", -805770),
      SLATE("Deepslate Shelf", "deepslate", -5515022),
      BASALT("Basalt Pocket", "basalt_side", -945288),
      CRYSTAL("Amethyst Vein", "amethyst_block", -2049040),
      TUFF("Tuff Cavern", "tuff", -2698873);

      private static final CreditsScreen.Layer[] VALUES = values();
      private final String title;
      private final ResourceLocation texture;
      private final int tint;

      private Layer(String title, String texture, int tint) {
         this.title = title;
         this.texture = new ResourceLocation("minecraft", "textures/block/" + texture + ".png");
         this.tint = tint;
      }
   }

   private static enum Upgrade {
      POWER("Pickaxe Tier", 16, 4),
      AREA("Cut Area", 22, 4),
      HASTE("Swing Speed", 31, 4),
      YIELD("Shard Yield", 48, 3);

      private final String title;
      private final int base;
      private final int max;

      private Upgrade(String title, int base, int max) {
         this.title = title;
         this.base = base;
         this.max = max;
      }

      private int cost(int level) {
         return this.base * (level + 1) * (level + 1);
      }
   }
}
