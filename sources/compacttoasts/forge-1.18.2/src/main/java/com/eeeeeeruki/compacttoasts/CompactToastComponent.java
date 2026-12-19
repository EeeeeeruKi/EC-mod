package com.eeeeeeruki.compacttoasts;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * バニラの ToastComponent を置き換えるトースト管理（1.18.2 版）。
 * 1.18.2 ではトーストの位置を RenderSystem のモデルビュー行列で動かす。
 */
public class CompactToastComponent extends ToastComponent {
    private static final long ANIMATION_TIME = 600L;
    static final int ROW_W = 160;
    static final int ROW_H = 16;
    static final int ROW_GAP = 1;
    static final long HEADER_TIME = 2000L;

    private final Minecraft mc;
    private final List<Entry> visibleEntries = new ArrayList<>();
    private final Deque<Toast> queuedToasts = new ArrayDeque<>();
    private long lastFrame = -1L;

    public CompactToastComponent(Minecraft mc) {
        super(mc);
        this.mc = mc;
    }

    @Override
    public void addToast(Toast toast) {
        if (this.isExternallyBlocked(toast)) return;
        this.queuedToasts.add(toast);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends Toast> T getToast(Class<? extends T> cls, Object token) {
        for (Entry e : this.visibleEntries) {
            if (cls.isAssignableFrom(e.toast.getClass()) && Objects.equals(e.toast.getToken(), token)) {
                return (T) e.toast;
            }
        }
        for (Toast t : this.queuedToasts) {
            if (cls.isAssignableFrom(t.getClass()) && Objects.equals(t.getToken(), token)) {
                return (T) t;
            }
        }
        return null;
    }

    @Override
    public void clear() {
        this.visibleEntries.clear();
        this.queuedToasts.clear();
        super.clear();
    }


    // Toast Control などが入れていた「止めるトーストを選ぶキュー」。引き継いで同じトーストを止める
    @Nullable private Object externalFilter;
    @Nullable private java.lang.reflect.Method externalFilterMethod;

    private void rememberFilter(@Nullable Object queue) {
        if (queue == null || this.externalFilter != null) return;
        if (queue.getClass().getName().startsWith("java.")) return;
        for (Class<?> c = queue.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals("isBlocked") || m.getParameterCount() != 1) continue;
                if (m.getReturnType() != boolean.class) continue;
                if (!m.getParameterTypes()[0].isAssignableFrom(Toast.class)) continue;
                try {
                    m.setAccessible(true);
                    this.externalFilter = queue;
                    this.externalFilterMethod = m;
                    CompactToasts.LOGGER.info("Compact Toasts: using toast filter from {}", queue.getClass().getName());
                } catch (Throwable ignored) {}
                return;
            }
        }
    }

    private boolean isExternallyBlocked(Toast toast) {
        if (this.externalFilterMethod == null) return false;
        try {
            return (boolean) this.externalFilterMethod.invoke(this.externalFilter, toast);
        } catch (Throwable t) {
            CompactToasts.LOGGER.warn("Compact Toasts: toast filter failed, ignoring it", t);
            this.externalFilterMethod = null;
            this.externalFilter = null;
            return false;
        }
    }

    /** 置き換え前のバニラの ToastComponent に残っていたトーストを引き継ぐ。 */
    void adopt(ToastComponent old) {
        try {
            for (Field f : ToastComponent.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                Object value = f.get(old);
                this.rememberFilter(value);
                if (value instanceof Collection<?> col) {
                    for (Object o : col) addOld(o);
                } else if (value != null && value.getClass().isArray() && !value.getClass().getComponentType().isPrimitive()) {
                    for (int i = 0; i < Array.getLength(value); i++) addOld(Array.get(value, i));
                }
            }
        } catch (Throwable t) {
            CompactToasts.LOGGER.debug("Could not move old toasts", t);
        }
    }

    private void addOld(@Nullable Object o) throws IllegalAccessException {
        Toast t = o instanceof Toast toast ? toast : unwrapInstance(o);
        if (t != null) this.queuedToasts.add(t);
    }

    @Nullable
    private static Toast unwrapInstance(@Nullable Object instance) throws IllegalAccessException {
        if (instance == null) return null;
        for (Class<?> c = instance.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (Toast.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return (Toast) f.get(instance);
                }
            }
        }
        return null;
    }

    @Override
    public void render(PoseStack pose) {
        if (this.mc.options.hideGui) return;

        long now = Util.getMillis();
        long dt = this.lastFrame < 0 ? 0 : Math.min(250L, now - this.lastFrame);
        this.lastFrame = now;

        int screenW = this.mc.getWindow().getGuiScaledWidth();
        int screenH = this.mc.getWindow().getGuiScaledHeight();
        int max = ToastsConfig.maxToasts();
        int threshold = ToastsConfig.compactThreshold();

        // 待ち行列から表示に入れる
        while (!this.queuedToasts.isEmpty() && this.visibleEntries.size() < max) {
            Toast next = this.queuedToasts.peekFirst();
            if (!this.visibleEntries.isEmpty()) {
                boolean compactAfter = this.visibleEntries.size() + 1 >= threshold;
                if (stackHeight(compactAfter, next) > screenH) break;
            }
            this.queuedToasts.pollFirst();
            this.visibleEntries.add(new Entry(next));
        }

        boolean compact = this.visibleEntries.size() >= threshold;
        float follow = dt <= 0 ? 1.0F : 1.0F - (float) Math.exp(-dt / 70.0);

        int targetY = 0;
        Iterator<Entry> it = this.visibleEntries.iterator();
        while (it.hasNext()) {
            Entry e = it.next();
            if (e.y < 0) {
                e.y = targetY;
            } else {
                e.y = Mth.lerp(follow, e.y, (float) targetY);
                if (Math.abs(e.y - targetY) < 0.05F) e.y = targetY;
            }
            boolean finished = e.render(pose, screenW, compact, now);
            targetY += compact ? ROW_H + ROW_GAP : e.toast.height();
            if (finished) it.remove();
        }
    }

    private int stackHeight(boolean compact, Toast extra) {
        if (compact) return (this.visibleEntries.size() + 1) * (ROW_H + ROW_GAP);
        int h = extra.height();
        for (Entry e : this.visibleEntries) h += e.toast.height();
        return h;
    }

    /** モデルビュー行列を動かしてから描く（1.18.2 のアイテム描画はこちらの行列を使うため）。 */
    private static void pushView(double x, double y, double z, float scale) {
        PoseStack view = RenderSystem.getModelViewStack();
        view.pushPose();
        view.translate(x, y, z);
        if (scale != 1.0F) view.scale(scale, scale, 1.0F);
        RenderSystem.applyModelViewMatrix();
    }

    private static void popView() {
        RenderSystem.getModelViewStack().popPose();
        RenderSystem.applyModelViewMatrix();
    }

    private final class Entry {
        final Toast toast;
        float y = -1F;
        private long animationTime = -1L;
        private long visibleTime = -1L;
        private Toast.Visibility visibility = Toast.Visibility.SHOW;

        Entry(Toast toast) {
            this.toast = toast;
        }

        private float slide(long now) {
            float f = Mth.clamp((float) (now - this.animationTime) / (float) ANIMATION_TIME, 0.0F, 1.0F);
            f *= f;
            return this.visibility == Toast.Visibility.HIDE ? 1.0F - f : f;
        }

        /** @return true ならこのトーストは表示を終えた */
        boolean render(PoseStack pose, int screenW, boolean compact, long now) {
            if (this.animationTime == -1L) {
                this.animationTime = now;
                this.visibility.playSound(mc.getSoundManager());
            }
            if (this.visibility == Toast.Visibility.SHOW && now - this.animationTime <= ANIMATION_TIME) {
                this.visibleTime = now;
            }
            float s = slide(now);
            long shown = now - this.visibleTime;
            Toast.Visibility result;

            if (!compact) {
                pushView(screenW - this.toast.width() * s, this.y, 800.0, 1.0F);
                try {
                    result = this.toast.render(pose, CompactToastComponent.this, shown);
                } finally {
                    popView();
                }
            } else {
                ToastInfo info = ToastInfo.of(this.toast);
                if (info != null) {
                    // 表示時間の管理と効果音のため、元のトーストは画面の外で描画する
                    pushView(-10000.0, -10000.0, 0.0, 1.0F);
                    try {
                        result = this.toast.render(pose, CompactToastComponent.this, shown);
                    } finally {
                        popView();
                    }
                    pushView(screenW - ROW_W * s, this.y, 800.0, 1.0F);
                    try {
                        drawRow(pose, info, shown);
                    } finally {
                        popView();
                    }
                } else {
                    // 中身が分からないトーストは縮小して表示する
                    float scale = (float) ROW_H / (float) Math.max(1, this.toast.height());
                    pushView(screenW - this.toast.width() * scale * s, this.y, 800.0, scale);
                    try {
                        result = this.toast.render(pose, CompactToastComponent.this, shown);
                    } finally {
                        popView();
                    }
                }
            }

            if (result != this.visibility) {
                this.animationTime = now - (long) ((int) ((1.0F - slide(now)) * (float) ANIMATION_TIME));
                this.visibility = result;
                this.visibility.playSound(mc.getSoundManager());
            }
            return this.visibility == Toast.Visibility.HIDE && now - this.animationTime > ANIMATION_TIME;
        }
    }

    private void drawRow(PoseStack pose, ToastInfo info, long shown) {
        Font font = this.mc.font;
        GuiComponent.fill(pose, 0, 0, ROW_W, ROW_H, 0xE0101014);
        GuiComponent.fill(pose, 0, 0, 2, ROW_H, info.accent());
        int textX = 6;
        if (info.icon() != null && !info.icon().isEmpty()) {
            this.mc.getItemRenderer().renderAndDecorateFakeItem(info.icon(), 4, 0);
            textX = 22;
        } else if (info.painter() != null) {
            try {
                info.painter().paint(pose, 4, 0);
            } catch (Throwable ignored) {
            }
            textX = 22;
        }
        int maxW = ROW_W - textX - 3;
        int y = (ROW_H - 8) / 2;
        // バニラと同じく、はじめの2秒は「進捗を達成しました！」などの見出しを出してから名前に切り替える
        if (info.header() != null && shown < HEADER_TIME && ToastsConfig.headerMode().show(info.advancement())) {
            drawClipped(pose, font, info.header(), textX, y, maxW, info.accent() & 0xFFFFFF);
            return;
        }
        Component text = info.text();
        if (info.extra() != null) {
            int mainW = font.width(text);
            int extraW = font.width(info.extra());
            if (mainW + 4 + extraW <= maxW) {
                font.drawShadow(pose, text, textX, y, 0xFFFFFF);
                font.drawShadow(pose, info.extra(), textX + mainW + 4, y, 0xA0A0A0);
                return;
            }
            if (mainW + 4 < maxW - 20) {
                font.drawShadow(pose, text, textX, y, 0xFFFFFF);
                drawClipped(pose, font, info.extra(), textX + mainW + 4, y, maxW - mainW - 4, 0xA0A0A0);
                return;
            }
        }
        drawClipped(pose, font, text, textX, y, maxW, 0xFFFFFF);
    }

    private static void drawClipped(PoseStack pose, Font font, Component c, int x, int y, int maxW, int color) {
        if (font.width(c) <= maxW) {
            font.drawShadow(pose, c, x, y, color);
            return;
        }
        FormattedText cut = font.substrByWidth(c, Math.max(0, maxW - font.width("...")));
        font.drawShadow(pose, Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of("..."))), x, y, color);
    }
}
