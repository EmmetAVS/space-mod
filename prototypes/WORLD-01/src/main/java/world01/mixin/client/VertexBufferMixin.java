package world01.mixin.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.mojang.blaze3d.platform.GlStateManager;
import world01.client.LeanBuffers;

/** See {@link LeanBuffers}. Everything that uses a buffer binds it first. */
@Mixin(VertexBuffer.class)
abstract class VertexBufferMixin {
    @Shadow
    private int vertexBufferId;
    @Shadow
    private int indexBufferId;
    @Shadow
    private int arrayObjectId;

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenBuffers()I"))
    private int world01$buffer() {
        return LeanBuffers.buffer();
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenVertexArrays()I"))
    private int world01$array() {
        return LeanBuffers.array();
    }

    @Inject(method = "bind", at = @At("HEAD"))
    private void world01$make(CallbackInfo info) {
        if (arrayObjectId == LeanBuffers.LATER) {
            vertexBufferId = GlStateManager._glGenBuffers();
            indexBufferId = GlStateManager._glGenBuffers();
            arrayObjectId = GlStateManager._glGenVertexArrays();
        }
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void world01$closed(CallbackInfo info) {
        if (arrayObjectId == LeanBuffers.LATER) {
            vertexBufferId = indexBufferId = arrayObjectId = -1;
        }
    }
}
