package dev.pixelhewn;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber(
   modid = "pixelhewn",
   value = {Dist.CLIENT},
   bus = Bus.MOD
)
final class EmberParticle extends TextureSheetParticle {
   private final SpriteSet sprites;
   private final float initialSize;
   private final float flicker;

   private EmberParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
      super(level, x, y, z);
      this.sprites = sprites;
      this.xd = dx * 0.78;
      this.yd = dy * 0.64 + 0.024;
      this.zd = dz * 0.78;
      this.gravity = -0.035F;
      this.friction = 0.91F;
      this.hasPhysics = false;
      this.lifetime = 11 + this.random.nextInt(14);
      this.initialSize = 0.082F + this.random.nextFloat() * 0.103F;
      this.flicker = this.random.nextFloat() * (float) (Math.PI * 2);
      this.quadSize = this.initialSize;
      this.setSpriteFromAge(sprites);
   }

   public void tick() {
      super.tick();
      float phase = (float)this.age / (float)this.lifetime;
      this.quadSize = this.initialSize * (1.02F + 0.15F * Mth.sin((float)this.age * 1.76F + this.flicker)) * (1.0F - 0.54F * phase);
      this.setAlpha(1.0F - Mth.clamp((phase - 0.53F) * 1.87F, 0.0F, 0.86F));
      this.setSpriteFromAge(this.sprites);
   }

   public ParticleRenderType getRenderType() {
      return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
   }

   public int getLightColor(float partial) {
      return 15728880;
   }

   @SubscribeEvent
   public static void register(RegisterParticleProvidersEvent event) {
      event.registerSpriteSet((ParticleType)Pixelhewn.EMBER.get(), EmberParticle.Provider::new);
   }

   private static record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
      public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
         return new EmberParticle(level, x, y, z, dx, dy, dz, this.sprites);
      }
   }
}
