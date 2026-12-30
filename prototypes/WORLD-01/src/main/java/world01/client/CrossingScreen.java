package world01.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionTransitionScreenEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import spacemod.SpaceMod;
import spacemod.client.SkyState;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;
import world01.Way;
import world01.math.Hold;
import world01.net.Messages.Crossing;

/** What a rider's screen shows while their craft crosses: spec R4's three ways. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class CrossingScreen {
    private static final Hold HOLD = new Hold();
    private static Way way = Way.VANILLA;
    /** Between the crossing's first message and its last. */
    private static boolean crossing;
    /** The last crossing's message; for the recording. */
    private static Crossing last;
    private static int ticksSince;
    private static boolean look;
    private static float yaw;
    private static float pitch;
    private static float opacity;
    private static RenderTarget picture;
    private static boolean opaque;

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        world01.net.Messages.onCrossing = CrossingScreen::receive;
    }

    private static void receive(Crossing message) {
        way = Way.values()[message.way()];
        last = message;
        long now = System.nanoTime();
        Recorder.mark(switch (message.phase()) {
            case Crossing.SOON -> "soon";
            case Crossing.BEGIN -> "begin";
            case Crossing.END -> "end";
            default -> "off";
        }, message);
        switch (message.phase()) {
            case Crossing.SOON -> {
                LeanBuffers.on = message.lean();
                if (way == Way.HOLD) {
                    HOLD.soon();
                }
            }
            case Crossing.BEGIN -> {
                LeanBuffers.on = message.lean();
                crossing = true;
                look = false;
                if (way == Way.HOLD) {
                    HOLD.begin(now);
                }
            }
            case Crossing.END -> end(now);
            default -> HOLD.off();
        }
    }

    private static void end(long now) {
        crossing = false;
        ticksSince = 0;
        LocalPlayer player = Minecraft.getInstance().player;
        if (!(player.getVehicle() instanceof CraftEntity)) {
            HOLD.cancel(now); // Refused, or the craft is not there: nothing to wait for.
        }
        if (way != Way.VANILLA && look) {
            // The server's look is older than the mouse's.
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.yRotO = yaw;
            player.xRotO = pitch;
            player.setYHeadRot(yaw);
            player.yHeadRotO = yaw;
            look = false;
        }
        if (way != Way.VANILLA) {
            // "Press Left Shift to dismount": nobody has just mounted.
            Minecraft.getInstance().gui.setOverlayMessage(Component.empty(), false);
        }
    }

    // The old player's look, after the last mouse movement that still reached them.
    @SubscribeEvent
    static void replaced(ClientPlayerNetworkEvent.Clone event) {
        if (crossing) {
            look = true;
            yaw = event.getOldPlayer().getYRot();
            pitch = event.getOldPlayer().getXRot();
        }
    }

    /** Between {@code CLEAR} and Minecraft's own screen the choice is made when one is opened. */
    @SubscribeEvent
    static void transitions(RegisterDimensionTransitionScreenEvent event) {
        ReceivingScreens.register(event);
    }

    static final class ReceivingScreens {
        static void register(RegisterDimensionTransitionScreenEvent event) {
            event.registerIncomingEffect(SpaceDimension.KEY, ReceivingScreens::create);
            event.registerOutgoingEffect(SpaceDimension.KEY, ReceivingScreens::create);
        }

        private static ReceivingLevelScreen create(java.util.function.BooleanSupplier received,
                ReceivingLevelScreen.Reason reason) {
            return way == Way.CLEAR && crossing ? new Clear(received, reason)
                    : new ReceivingLevelScreen(received, reason);
        }

        private ReceivingScreens() {}
    }

    /** Closes itself as Minecraft's does, and draws nothing. */
    private static final class Clear extends ReceivingLevelScreen {
        Clear(java.util.function.BooleanSupplier received, Reason reason) {
            super(received, reason);
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}
    }

    // Opening any screen lets go of all keys and of the mouse, so with HOLD none is opened.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void opening(ScreenEvent.Opening event) {
        if (crossing && HOLD.holding() && event.getNewScreen() instanceof ReceivingLevelScreen) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        ticksSince++;
    }

    /** Whether a frame drawn now shows the new world as it should be. */
    static boolean ready() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (crossing || last == null || player == null || !(player.getVehicle() instanceof CraftEntity craft)
                || !craft.craftId().equals(last.craft()) || craft.seatOf(player) < 0 || ticksSince < 1) {
            return false;
        }
        Level level = player.level();
        return level.dimension() != SpaceDimension.KEY || skyIsOf(craft);
    }

    static boolean skyIsOf(CraftEntity craft) {
        return SkyState.drawn().source().equals("craft " + craft.shortId());
    }

    // After everything else has been drawn, also in the frame Minecraft draws between the two worlds.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void finished(RenderFrameEvent.Post event) {
        Hold.Frame frame = HOLD.frame(System.nanoTime(), ready());
        opacity = frame.opacity();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (frame.keep()) {
            keep(main);
        } else if (opacity > 0) {
            show(main, opacity);
        }
        Recorder.frame(way, opacity, crossing, HOLD.gaveUp());
    }

    private static void keep(RenderTarget main) {
        if (picture == null) {
            picture = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        } else if (picture.width != main.width || picture.height != main.height) {
            picture.resize(main.width, main.height, Minecraft.ON_OSX);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, picture.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        opaque = false;
        main.bindWrite(true);
    }

    /** The finished frame's own alpha means nothing, and would show the sky as transparent. */
    private static void makeOpaque() {
        picture.bindWrite(true);
        RenderSystem.colorMask(false, false, false, true);
        RenderSystem.clearColor(0, 0, 0, 1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.colorMask(true, true, true, true);
        opaque = true;
    }

    private static void show(RenderTarget main, float alpha) {
        if (!opaque) {
            makeOpaque();
        }
        main.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, picture.getColorTextureId());
        BufferBuilder quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX_COLOR);
        quad.addVertex(-1, -1, 0).setUv(0, 0).setColor(1, 1, 1, alpha);
        quad.addVertex(1, -1, 0).setUv(1, 0).setColor(1, 1, 1, alpha);
        quad.addVertex(1, 1, 0).setUv(1, 1).setColor(1, 1, 1, alpha);
        quad.addVertex(-1, 1, 0).setUv(0, 1).setColor(1, 1, 1, alpha);
        BufferUploader.drawWithShader(quad.buildOrThrow());
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
    }

    static Way way() {
        return way;
    }

    public static boolean crossing() {
        return crossing;
    }

    private CrossingScreen() {}
}
