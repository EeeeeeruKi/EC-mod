//#file-if MC>=260400
package com.eeeeeeruki.minecrafttweak.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.nio.file.Path;

/**
 * 26.4 から DynamicTexture が無くなったので、手元の画像（チャットの画像など）をテクスチャにするための入れ物。
 * テクスチャを作るたびに画像の写しを渡し（作ったあと写しは閉じられる）、手放すときに元の画像も閉じる。
 */
public class NativeImageTexture implements TextureProvider<TextureContents, TextureResources> {
    private NativeImage image;

    public NativeImageTexture(NativeImage image) {
        this.image = image;
    }

    @Override
    public TextureContents prepareState(ResourceManager resources, Identifier id) {
        NativeImage src = image;
        if (src == null) {
            return TextureContents.createMissing();
        }
        NativeImage copy = new NativeImage(src.getWidth(), src.getHeight(), false);
        copy.copyFrom(src);
        return new TextureContents(copy, null);
    }

    @Override
    public TextureContents missingState() {
        return TextureContents.createMissing();
    }

    @Override
    public TextureResources createTexture(TextureContents contents, Identifier id) {
        return TextureProvider2d.INSTANCE.createTexture(contents, id);
    }

    @Override
    public void dumpContents(Identifier id, Path dir, TextureResources handle) {
        TextureProvider2d.INSTANCE.dumpContents(id, dir, handle);
    }

    @Override
    public void releaseTexture(TextureResources handle) {
        TextureProvider2d.INSTANCE.releaseTexture(handle);
        NativeImage src = image;
        image = null;
        if (src != null) {
            src.close(); // メモリの方針: 手放したら元の画像も捨てる
        }
    }
}
