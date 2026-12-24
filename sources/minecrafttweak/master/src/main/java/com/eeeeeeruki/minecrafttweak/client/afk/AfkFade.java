//#file-if AFK
package com.eeeeeeruki.minecrafttweak.client.afk;

import com.eeeeeeruki.minecrafttweak.mixin.afk.AfkRenderStateAccess;
import com.eeeeeeruki.minecrafttweak.mixin.afk.AfkRenderTypeAccess;
import com.eeeeeeruki.minecrafttweak.mixin.afk.AfkTextureAccess;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.WeakHashMap;

/** 描く種類を半透明用に差しかえて、頂点の透明度をかける。 */
public final class AfkFade {
    private static final Map<RenderType, RenderType> TRANSLUCENT = new WeakHashMap<>();

    private AfkFade() {
    }

    public static MultiBufferSource wrap(Entity entity, MultiBufferSource buffers) {
        float alpha = AfkClient.opacity(entity);
        if (alpha >= 1f || buffers == null) {
            return buffers;
        }
        return type -> type.format() == DefaultVertexFormat.NEW_ENTITY
                ? new Faded(buffers.getBuffer(TRANSLUCENT.computeIfAbsent(type, AfkFade::translucent)), alpha)
                : buffers.getBuffer(type);
    }

    private static RenderType translucent(RenderType type) {
        if (type instanceof AfkRenderTypeAccess composite) {
            Object texture = ((AfkRenderStateAccess) (Object) composite.minecrafttweak$state()).minecrafttweak$texture();
            return ((AfkTextureAccess) texture).minecrafttweak$texture().map(RenderType::entityTranslucent).orElse(type);
        }
        return type;
    }

    private record Faded(VertexConsumer out, float alpha) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            out.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            out.setColor(r, g, b, (int) (a * alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            out.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            out.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            out.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            out.setNormal(x, y, z);
            return this;
        }
    }
}
