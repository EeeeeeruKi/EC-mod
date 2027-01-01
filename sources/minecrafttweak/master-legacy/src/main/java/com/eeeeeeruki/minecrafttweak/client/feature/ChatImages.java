package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.client.ChatAttachScreen;
import com.eeeeeeruki.minecrafttweak.core.NetGuard;
import com.eeeeeeruki.minecrafttweak.core.SafeImage;
import com.eeeeeeruki.minecrafttweak.core.ImageShrink;
import com.eeeeeeruki.minecrafttweak.feature.client.ChatImageFeature;
import com.eeeeeeruki.minecrafttweak.legacy.ClientEvents;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.LButton;
import com.eeeeeeruki.minecrafttweak.legacy.Net;
import com.eeeeeeruki.minecrafttweak.legacy.Reflect;
import com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork;
import com.eeeeeeruki.minecrafttweak.server.ChatImageFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.ChatType;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * チャットの画像（クライアント側、1.12.2 版）。
 *
 * 1.12.2 には mixin がないので、新しい版とはちがう仕組みで出す。
 * - チャットを受け取ったとき（ClientChatReceivedEvent）に、メッセージの後ろに「画像の行」を足す。
 *   画像の行は中身が空白だけの行で、文字の insertion に「どの画像の何行目か」を入れておく。
 * - チャットを描いたあと（RenderGameOverlayEvent の CHAT の後）に、チャットと同じ位置の計算をして、
 *   画像の行のところに、その行の高さぶんに切った画像を重ねて描く。GIF は時間で絵を切り替える。
 * - 読み込みが終わったら、画像の行の数を正しい高さに直して、チャットを並べ直す。
 * - チャット画面のいちばん左に「＋」ボタンを足す（入力欄は少し右にずらす）。
 */
public final class ChatImages {
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);
    private static final String[] IMAGE_EXT = {".png", ".jpg", ".jpeg", ".gif", ".bmp"};
    private static final int MAX_DOWNLOAD = 8 * 1024 * 1024;
    /** メモリの方針: 覚えておく画像は 48 個まで、テクスチャの大きさの合計は 48MB まで（古いものから捨てる）。 */
    private static final int MAX_CACHE = 48;
    private static final long MAX_BYTES = 48L * 1024 * 1024;
    private static long cachedBytes;
    private static final int MAX_PER_MESSAGE = 3;
    private static final int LINE_HEIGHT = 9;
    /** 画像の行の目印（文字の insertion）。「目印 + 画像のキー + | + 行の番号」。 */
    private static final String ROW_MARK = "minecrafttweak:imgrow:";
    public static final String[] FILE_PATTERNS = {"*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"};

    private static final Field DRAWN = Reflect.field(GuiNewChat.class, "field_146253_i", "drawnChatLines");
    private static final Field SCROLL = Reflect.field(GuiNewChat.class, "field_146250_j", "scrollPos");
    private static final Field INPUT = Reflect.field(GuiChat.class, "field_146415_a", "inputField");

    private static final LinkedHashMap<String, Img> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static final Map<String, ByteArrayOutputStream> INCOMING = new HashMap<>();
    private static final Set<String> REQUESTED = new java.util.HashSet<>();
    private static final ExecutorService POOL = com.eeeeeeruki.minecrafttweak.core.Workers.pool("minEcraft twEEk chat images", 2);
    private static int textureCounter;
    private static boolean refreshQueued;
    private static boolean registered;
    private static int chatPosX;
    private static int chatPosY = -1;

    /** 送る前の添付ファイル。 */
    private static Path pendingFile;
    /** 添付の画面で入れた画像のリンク（送るときに読み込んで、ファイルと同じようにサーバーへ送る）。 */
    private static String pendingUrl;
    /** 添付の画面に行くときだけ、チャットを閉じても添付を消さない。 */
    private static boolean keepPending;

    public enum LoadState { LOADING, READY, FAILED }

    /** 1つの画像（読み込み中・読み込み済み・失敗）。 */
    public static final class Img {
        final String key;
        volatile LoadState state = LoadState.LOADING;
        String reasonKey = "";
        Object[] reasonArgs = new Object[0];
        int width;
        int height;
        ResourceLocation[] frames = new ResourceLocation[0];
        int[] delays = new int[0];
        int totalDelay;
        /** テクスチャの大きさ（バイト）。 */
        long bytes;
        /** この画像の行を入れたメッセージ（読み込みが終わったら行の数を直す）。 */
        final List<Holder> holders = new ArrayList<>();

        Img(String key) {
            this.key = key;
        }

        ResourceLocation frameAt(long millis) {
            if (frames.length == 1 || totalDelay <= 0) {
                return frames[0];
            }
            long t = millis % totalDelay;
            for (int i = 0; i < frames.length; i++) {
                t -= delays[i];
                if (t < 0) {
                    return frames[i];
                }
            }
            return frames[frames.length - 1];
        }
    }

    /** 画像の行を入れたメッセージと、入れた行のかたまり。 */
    private static final class Holder {
        final ITextComponent message;
        ITextComponent rows;

        Holder(ITextComponent message, ITextComponent rows) {
            this.message = message;
            this.rows = rows;
        }
    }

    /** 読み込んだ画像（まだテクスチャにしていないもの）。 */
    private static final class Decoded {
        final int width;
        final int height;
        final List<BufferedImage> frames;
        final int[] delays;

        Decoded(int width, int height, List<BufferedImage> frames, int[] delays) {
            this.width = width;
            this.height = height;
            this.frames = frames;
            this.delays = delays;
        }
    }

    private ChatImages() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        MinecraftForge.EVENT_BUS.register(new Handler());
        ClientEvents.onSend(ChatImages::onSend);
        // メモリの方針: オフにしたら、持っている画像を捨てる
        if (ChatImageFeature.INSTANCE != null) {
            ChatImageFeature.INSTANCE.onDisable(ChatImages::clearAll);
        }
    }

    public static boolean enabled() {
        return ChatImageFeature.INSTANCE != null && ChatImageFeature.INSTANCE.isEnabled();
    }

    /** サーバーにこのmodがあって、ファイルを送れるか。 */
    public static boolean serverSupportsFiles() {
        return Minecraft.getMinecraft().getConnection() != null && Net.serverHasMod;
    }

    private static void addMessage(Component text) {
        Minecraft.getMinecraft().ingameGUI.getChatGUI().printChatMessage(text.toVanilla());
    }

    public static final class Handler {
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onChatReceived(ClientChatReceivedEvent event) {
            if (event.getType() != ChatType.GAME_INFO && event.getMessage() != null) {
                ChatImages.onChatReceived(event.getMessage());
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onChatPos(RenderGameOverlayEvent.Chat event) {
            chatPosX = event.getPosX();
            chatPosY = event.getPosY();
        }

        @SubscribeEvent
        public void onOverlay(RenderGameOverlayEvent.Post event) {
            if (event.getType() == RenderGameOverlayEvent.ElementType.CHAT) {
                drawImages(event.getResolution().getScaledHeight());
            }
        }

        @SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END && refreshQueued) {
                refreshQueued = false;
                Minecraft mc = Minecraft.getMinecraft();
                if (mc.ingameGUI != null) {
                    mc.ingameGUI.getChatGUI().refreshChat();
                }
            }
        }

        @SubscribeEvent
        public void onScreenInit(GuiScreenEvent.InitGuiEvent.Post event) {
            ChatImages.onScreenInit(event);
        }

        @SubscribeEvent
        public void onMouse(GuiScreenEvent.MouseInputEvent.Pre event) {
            ChatImages.onClick(event);
        }

        @SubscribeEvent
        public void onScreenRender(GuiScreenEvent.DrawScreenEvent.Post event) {
            ChatImages.onScreenRender(event);
        }

        @SubscribeEvent
        public void onScreenClosing(GuiOpenEvent event) {
            if (Minecraft.getMinecraft().currentScreen instanceof GuiChat) {
                if (keepPending) {
                    keepPending = false;
                } else {
                    clearPending();
                }
            }
        }

        @SubscribeEvent
        public void onLogout(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
            // 通信のスレッドから呼ばれるので、テクスチャを消すのはメインスレッドで
            Minecraft.getMinecraft().addScheduledTask(() -> {
                clearAll();
                clearPending();
                ChatFiles.reset();
            });
        }
    }

    // ---------------------------------------------------------------- チャットの行

    /** 受け取ったメッセージに画像があれば、後ろに画像の行を足す。 */
    private static void onChatReceived(ITextComponent message) {
        if (!enabled()) {
            return;
        }
        List<String> keys = findKeys(message);
        for (String key : keys) {
            if (key.startsWith("url:") && !APPROVED.contains(key.substring(4))) {
                ask(message, key.substring(4));
                continue;
            }
            Img img = get(key);
            ITextComponent rows = rowsFor(img);
            message.appendSibling(rows);
            img.holders.add(new Holder(message, rows));
            if (img.holders.size() > 50) {
                img.holders.remove(0);
            }
        }
    }

    // ---------------------------------------------------------------- リンクの画像は、押したら読み込む

    /** 「画像を表示」を押したときの目印（クリックで入力欄に入る文字の頭。押されたら、入れるかわりに読み込む）。 */
    private static final String LOAD_PREFIX = "minecrafttweak:load:";
    private static final int MAX_LINKS = 200;
    /** 「画像を表示」を出しているリンクと、そのメッセージ。 */
    private static final LinkedHashMap<String, List<Holder>> ASKED = new LinkedHashMap<>();
    private static final Set<String> APPROVED = new LinkedHashSet<>();

    /** 勝手に読みに行くと、リンクを貼った人に見た人の IP アドレスが分かってしまうので、押すまで読み込まない。 */
    private static void ask(ITextComponent message, String url) {
        String host;
        try {
            host = java.net.URI.create(url).getHost();
        } catch (IllegalArgumentException e) {
            host = null;
        }
        host = host == null ? "?" : host.length() <= 30 ? host : "…" + host.substring(host.length() - 29);
        TextComponentString row = new TextComponentString("\n" + I18n.format("minecrafttweak.chat_images.show", host));
        row.getStyle().setColor(net.minecraft.util.text.TextFormatting.AQUA).setUnderlined(true)
                .setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, LOAD_PREFIX + url))
                .setHoverEvent(new net.minecraft.util.text.event.HoverEvent(net.minecraft.util.text.event.HoverEvent.Action.SHOW_TEXT,
                        new TextComponentString(I18n.format("minecrafttweak.chat_images.show.hover", host))));
        message.appendSibling(row);
        List<Holder> holders = ASKED.computeIfAbsent(url, k -> new ArrayList<>());
        holders.add(new Holder(message, row));
        if (holders.size() > 50) {
            holders.remove(0);
        }
        Iterator<String> it = ASKED.keySet().iterator();
        while (ASKED.size() > MAX_LINKS && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    /** チャットの「画像を表示」を押した。 */
    private static void onClick(GuiScreenEvent.MouseInputEvent.Pre event) {
        if (!(event.getGui() instanceof GuiChat) || org.lwjgl.input.Mouse.getEventButton() != 0
                || !org.lwjgl.input.Mouse.getEventButtonState()) {
            return;
        }
        ITextComponent hit = Minecraft.getMinecraft().ingameGUI.getChatGUI()
                .getChatComponent(org.lwjgl.input.Mouse.getX(), org.lwjgl.input.Mouse.getY());
        // 添付ファイルの「[ファイル]」と「フォルダを開く」は、目印が insertion に入っている
        String insertion = hit == null ? null : hit.getStyle().getInsertion();
        if (insertion != null && ChatFiles.onClipboard(insertion)) {
            event.setCanceled(true);
            return;
        }
        ClickEvent click = hit == null ? null : hit.getStyle().getClickEvent();
        if (click == null || !click.getValue().startsWith(LOAD_PREFIX)) {
            return;
        }
        event.setCanceled(true);
        String url = click.getValue().substring(LOAD_PREFIX.length());
        List<Holder> holders = ASKED.remove(url);
        if (holders == null || !enabled()) {
            return;
        }
        APPROVED.add(url);
        if (APPROVED.size() > MAX_LINKS) {
            APPROVED.remove(APPROVED.iterator().next());
        }
        Img img = get("url:" + url);
        img.holders.addAll(holders);
        relayout(img);
    }

    /** 画像の行のかたまり（1行ごとに「改行 + 空白」で、空白に目印を付ける）。 */
    private static ITextComponent rowsFor(Img img) {
        int[] size = displaySize(img);
        int rows = size == null ? 1 : Math.max(1, (size[1] + LINE_HEIGHT - 1) / LINE_HEIGHT);
        ITextComponent root = new TextComponentString("");
        for (int r = 0; r < rows; r++) {
            TextComponentString row = new TextComponentString("\n ");
            row.getStyle().setInsertion(ROW_MARK + img.key + "|" + r);
            root.appendSibling(row);
        }
        return root;
    }

    /** 画像をチャットに出す大きさ {幅, 高さ}。まだ読み込めていなければ null。 */
    private static int[] displaySize(Img img) {
        if (img.state != LoadState.READY || img.width <= 0 || img.height <= 0) {
            return null;
        }
        GuiNewChat chat = Minecraft.getMinecraft().ingameGUI.getChatGUI();
        float scale = chat.getChatScale();
        int maxWidth = Math.max(16, (int) Math.floor(chat.getChatWidth() / (scale <= 0 ? 1.0 : scale)) - 4);
        int maxHeight = 60;
        try {
            maxHeight = ChatImageFeature.INSTANCE.maxHeight.get();
        } catch (Exception ignored) {
        }
        double s = Math.min(1.0, Math.min(maxWidth / (double) img.width, maxHeight / (double) img.height));
        return new int[]{Math.max(1, (int) Math.round(img.width * s)), Math.max(1, (int) Math.round(img.height * s))};
    }

    /** 読み込みが終わったので、画像の行の数を直して、チャットを並べ直す。 */
    private static void relayout(Img img) {
        for (Holder h : img.holders) {
            List<ITextComponent> siblings = h.message.getSiblings();
            for (int i = 0; i < siblings.size(); i++) {
                if (siblings.get(i) == h.rows) {
                    ITextComponent fresh = rowsFor(img);
                    siblings.set(i, fresh);
                    h.rows = fresh;
                    break;
                }
            }
        }
        refreshQueued = true;
    }

    private static List<String> findKeys(ITextComponent content) {
        Set<String> keys = new LinkedHashSet<>();
        boolean links = true;
        try {
            links = ChatImageFeature.INSTANCE.loadLinks.get();
        } catch (Exception ignored) {
        }
        for (ITextComponent part : content) {
            String insertion = part.getStyle().getInsertion();
            if (insertion != null && insertion.startsWith(ChatImageFormat.TAG_PREFIX)) {
                String id = insertion.substring(ChatImageFormat.TAG_PREFIX.length());
                if (ChatImageFormat.validId(id)) {
                    keys.add("id:" + id);
                }
            }
            ClickEvent click = part.getStyle().getClickEvent();
            if (links && click != null && click.getAction() == ClickEvent.Action.OPEN_URL && isImageUrl(trimUrl(click.getValue()))) {
                keys.add("url:" + trimUrl(click.getValue()));
            }
        }
        if (links) {
            Matcher m = URL.matcher(content.getUnformattedText());
            while (m.find()) {
                String url = trimUrl(m.group());
                if (isImageUrl(url)) {
                    keys.add("url:" + url);
                }
            }
        }
        List<String> list = new ArrayList<>(keys);
        return list.size() > MAX_PER_MESSAGE ? list.subList(0, MAX_PER_MESSAGE) : list;
    }

    private static String trimUrl(String url) {
        while (!url.isEmpty() && ".,!?)]}>".indexOf(url.charAt(url.length() - 1)) >= 0) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    public static boolean isImageUrl(String url) {
        String path = url;
        int cut = path.indexOf('?');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        cut = path.indexOf('#');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        path = path.toLowerCase(Locale.ROOT);
        for (String ext : IMAGE_EXT) {
            if (path.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    /** チャットの行のうち、画像の行なら {画像のキー, 行の番号}。 */
    private static String[] rowOf(ITextComponent line) {
        for (ITextComponent part : line) {
            String insertion = part.getStyle().getInsertion();
            if (insertion != null && insertion.startsWith(ROW_MARK)) {
                String rest = insertion.substring(ROW_MARK.length());
                int bar = rest.lastIndexOf('|');
                if (bar > 0) {
                    return new String[]{rest.substring(0, bar), rest.substring(bar + 1)};
                }
            }
        }
        return null;
    }

    /** チャットと同じ位置の計算をして、画像の行のところに画像を描く（GuiNewChat.drawChat と同じ数え方）。 */
    @SuppressWarnings("unchecked")
    private static void drawImages(int scaledHeight) {
        if (!enabled() || CACHE.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.gameSettings.chatVisibility == EntityPlayer.EnumChatVisibility.HIDDEN || mc.ingameGUI == null) {
            return;
        }
        GuiNewChat chat = mc.ingameGUI.getChatGUI();
        List<ChatLine> lines = (List<ChatLine>) Reflect.get(DRAWN, chat);
        if (lines == null || lines.isEmpty()) {
            return;
        }
        int scroll = Reflect.getInt(SCROLL, chat, 0);
        int lineCount = chat.getLineCount();
        boolean open = chat.getChatOpen();
        float opacity = mc.gameSettings.chatOpacity * 0.9F + 0.1F;
        float scale = chat.getChatScale();
        int updateCounter = mc.ingameGUI.getUpdateCounter();
        long now = System.currentTimeMillis();
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) chatPosX, (float) (chatPosY < 0 ? scaledHeight - 48 : chatPosY), 0.0F);
        GlStateManager.translate(2.0F, 8.0F, 0.0F);
        GlStateManager.scale(scale, scale, 1.0F);
        for (int i = 0; i + scroll < lines.size() && i < lineCount; i++) {
            ChatLine line = lines.get(i + scroll);
            if (line == null) {
                continue;
            }
            int age = updateCounter - line.getUpdatedCounter();
            if (age >= 200 && !open) {
                continue;
            }
            double d = 1.0D - age / 200.0D;
            d = MathHelper.clamp(d * 10.0D, 0.0D, 1.0D);
            d = d * d;
            int alpha = open ? 255 : (int) (255.0D * d);
            alpha = (int) (alpha * opacity);
            if (alpha <= 3) {
                continue;
            }
            String[] row = rowOf(line.getChatComponent());
            if (row == null) {
                continue;
            }
            Img img = CACHE.get(row[0]);
            if (img == null) {
                // 覚えておく数を超えて捨てた画像が、まだチャットに出ている。読み直す
                img = get(row[0]);
            }
            int r;
            try {
                r = Integer.parseInt(row[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            int top = -i * LINE_HEIGHT - LINE_HEIGHT;
            drawRow(mc, img, r, top, alpha, now);
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.popMatrix();
    }

    private static void drawRow(Minecraft mc, Img img, int row, int y, int alpha, long now) {
        int[] size = img == null ? null : displaySize(img);
        if (img == null || size == null || img.frames.length == 0) {
            if (row != 0) {
                return;
            }
            String text;
            int rgb;
            if (img != null && img.state == LoadState.FAILED) {
                text = I18n.format("minecrafttweak.chat_images.failed", I18n.format(img.reasonKey, img.reasonArgs));
                rgb = 0xFF7070;
            } else {
                text = I18n.format("minecrafttweak.chat_images.loading");
                rgb = 0xAAAAAA;
            }
            GlStateManager.enableBlend();
            mc.fontRenderer.drawStringWithShadow(text, 0, y + 1, rgb | (alpha << 24));
            GlStateManager.disableBlend();
            return;
        }
        int top = row * LINE_HEIGHT;
        int h = Math.min(LINE_HEIGHT, size[1] - top);
        if (h <= 0) {
            return;
        }
        mc.getTextureManager().bindTexture(img.frameAt(now));
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        GlStateManager.enableTexture2D();
        GlStateManager.color(1f, 1f, 1f, alpha / 255f);
        Gui.drawModalRectWithCustomSizedTexture(0, y, 0f, (float) top, size[0], h, (float) size[0], (float) size[1]);
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.disableBlend();
    }

    // ---------------------------------------------------------------- 読み込み

    private static Img get(String key) {
        Img img = CACHE.get(key);
        if (img == null) {
            img = new Img(key);
            CACHE.put(key, img);
            trimCache();
            start(img);
        }
        return img;
    }

    private static void trimCache() {
        Iterator<Map.Entry<String, Img>> it = CACHE.entrySet().iterator();
        while ((CACHE.size() > MAX_CACHE || cachedBytes > MAX_BYTES) && CACHE.size() > 1 && it.hasNext()) {
            Img old = it.next().getValue();
            it.remove();
            release(old);
        }
    }

    private static void release(Img img) {
        for (ResourceLocation rl : img.frames) {
            Minecraft.getMinecraft().getTextureManager().deleteTexture(rl);
        }
        img.frames = new ResourceLocation[0];
        cachedBytes = Math.max(0, cachedBytes - img.bytes);
        img.bytes = 0;
        if (img.key.startsWith("id:")) {
            REQUESTED.remove(img.key.substring(3));
        }
    }

    /** 持っている画像を全部捨てる（機能をオフにしたとき・抜けたとき）。 */
    public static void clearAll() {
        for (Img img : CACHE.values()) {
            release(img);
        }
        CACHE.clear();
        cachedBytes = 0;
        INCOMING.clear();
        REQUESTED.clear();
        ASKED.clear();
        APPROVED.clear();
    }

    private static void start(Img img) {
        Minecraft mc = Minecraft.getMinecraft();
        if (img.key.startsWith("url:")) {
            String url = img.key.substring(4);
            POOL.submit(() -> {
                try {
                    byte[] bytes = download(url);
                    decodeAndUpload(img, bytes);
                } catch (LoadException e) {
                    mc.addScheduledTask(() -> fail(img, e.key, e.args));
                } catch (Exception e) {
                    mc.addScheduledTask(() -> fail(img, "minecrafttweak.chat_images.reason.network"));
                }
            });
        } else {
            String id = img.key.substring(3);
            if (!serverSupportsFiles()) {
                fail(img, "minecrafttweak.chat_images.reason.no_server_mod");
                return;
            }
            if (REQUESTED.add(id)) {
                ChatImageNetwork.sendRequest(id);
            }
        }
    }

    private static final class LoadException extends Exception {
        final String key;
        final Object[] args;

        LoadException(String key, Object... args) {
            super(key);
            this.key = key;
            this.args = args;
        }
    }

    private static byte[] download(String url) throws Exception {
        // 転送は自分でたどり、そのたびに行き先を確かめる
        java.net.URI uri = java.net.URI.create(url);
        for (int hop = 0; ; hop++) {
            try {
                NetGuard.check(uri);
            } catch (NetGuard.BlockedException e) {
                throw new LoadException("minecrafttweak.chat_images.reason.blocked");
            }
            String[] location = new String[1];
            byte[] bytes = request(uri, location);
            if (bytes != null) {
                return bytes;
            }
            java.net.URI next = uri.resolve(location[0]);
            if (hop >= 5 || "https".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(next.getScheme())) {
                throw new LoadException("minecrafttweak.chat_images.reason.network");
            }
            uri = next;
        }
    }

    /** 1回だけ読みに行く。転送されたら null を返し、行き先を location に入れる。 */
    private static byte[] request(java.net.URI uri, String[] location) throws Exception {
        // 1.12.2（Java 8）には java.net.http がないので、HttpURLConnection を使う
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) uri.toURL().openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", "minEcraft-twEEk (Minecraft mod; https://github.com/EeeeeeruKi/EC-mod)");
        conn.setRequestProperty("Accept", "image/png,image/jpeg,image/gif,image/bmp,image/*;q=0.5");
        try {
            int status = conn.getResponseCode();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                location[0] = conn.getHeaderField("Location");
                if (location[0] != null) {
                    return null;
                }
            }
            if (status / 100 != 2) {
                throw new LoadException("minecrafttweak.chat_images.reason.http", status);
            }
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_DOWNLOAD) {
                        throw new LoadException("minecrafttweak.chat_images.reason.too_big");
                    }
                }
                return out.toByteArray();
            }
        } finally {
            conn.disconnect();
        }
    }

    /** 別のスレッドで画像を読み、メインスレッドでテクスチャにする。 */
    private static void decodeAndUpload(Img img, byte[] bytes) {
        Minecraft mc = Minecraft.getMinecraft();
        Decoded decoded;
        try {
            decoded = decode(bytes);
        } catch (LoadException e) {
            mc.addScheduledTask(() -> fail(img, e.key, e.args));
            return;
        } catch (SafeImage.TooLargeException e) {
            mc.addScheduledTask(() -> fail(img, "minecrafttweak.chat_images.reason.too_big"));
            return;
        } catch (Throwable t) {
            MinecraftTweak.LOGGER.debug("minEcraft twEEk: could not decode a chat image", t);
            mc.addScheduledTask(() -> fail(img, "minecrafttweak.chat_images.reason.decode"));
            return;
        }
        mc.addScheduledTask(() -> upload(img, decoded));
    }

    private static void upload(Img img, Decoded d) {
        if (CACHE.get(img.key) != img) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        ResourceLocation[] frames = new ResourceLocation[d.frames.size()];
        for (int i = 0; i < frames.length; i++) {
            ResourceLocation rl = new ResourceLocation(MinecraftTweak.MODID, "chat_image/" + (textureCounter++));
            mc.getTextureManager().loadTexture(rl, new DynamicTexture(d.frames.get(i)));
            frames[i] = rl;
        }
        int total = 0;
        for (int delay : d.delays) {
            total += delay;
        }
        img.frames = frames;
        img.delays = d.delays;
        img.totalDelay = total;
        img.width = d.width;
        img.height = d.height;
        img.bytes = (long) d.width * d.height * 4L * frames.length;
        cachedBytes += img.bytes;
        img.state = LoadState.READY;
        trimCache();
        relayout(img);
    }

    private static void fail(Img img, String reasonKey, Object... args) {
        img.reasonKey = reasonKey;
        img.reasonArgs = args;
        img.state = LoadState.FAILED;
        relayout(img);
    }

    /** サーバーから届いた画像の一部。 */
    public static void onServerData(String id, int index, int total, byte[] data) {
        if (com.eeeeeeruki.minecrafttweak.core.HostSettings.REQUEST_ID.equals(id)) {
            // 画像ではなく、ホストの設定（HostSettings）
            com.eeeeeeruki.minecrafttweak.core.HostSettings.apply(data);
            return;
        }
        if (id.startsWith(com.eeeeeeruki.minecrafttweak.server.ChatFileFormat.REQUEST_PREFIX)) {
            // 画像ではなく、添付ファイル
            ChatFiles.onServerData(id, index, total, data);
            return;
        }
        Img img = CACHE.get("id:" + id);
        if (img == null) {
            return;
        }
        if (total <= 0) {
            INCOMING.remove(id);
            fail(img, "minecrafttweak.chat_images.reason.missing");
            return;
        }
        ByteArrayOutputStream out = INCOMING.computeIfAbsent(id, k -> new ByteArrayOutputStream());
        out.write(data, 0, data.length);
        if (out.size() > MAX_DOWNLOAD) {
            INCOMING.remove(id);
            fail(img, "minecrafttweak.chat_images.reason.too_big");
            return;
        }
        if (index == total - 1) {
            INCOMING.remove(id);
            byte[] bytes = out.toByteArray();
            POOL.submit(() -> decodeAndUpload(img, bytes));
        }
    }

    // ---------------------------------------------------------------- 画像の読み込み（デコード）

    private static Decoded decode(byte[] bytes) throws Exception {
        String format = ChatImageFormat.detect(bytes);
        if (format == null || format.equals("webp")) {
            throw new LoadException("minecrafttweak.chat_images.reason.format");
        }
        if (format.equals("gif")) {
            Decoded gif = decodeGif(bytes);
            if (gif != null) {
                return gif;
            }
        }
        BufferedImage image = SafeImage.read(bytes, 512);
        if (image == null) {
            throw new LoadException("minecrafttweak.chat_images.reason.format");
        }
        BufferedImage scaled = scale(image, 512);
        List<BufferedImage> frames = new ArrayList<>();
        frames.add(scaled);
        return new Decoded(scaled.getWidth(), scaled.getHeight(), frames, new int[]{1000});
    }

    private static Decoded decodeGif(byte[] bytes) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
        if (!readers.hasNext()) {
            return null;
        }
        ImageReader reader = readers.next();
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(in, false);
            int count = Math.min(reader.getNumImages(true), 150);
            if (count <= 1) {
                return null;
            }
            int width = 0;
            int height = 0;
            IIOMetadata stream = reader.getStreamMetadata();
            if (stream != null) {
                IIOMetadataNode root = (IIOMetadataNode) stream.getAsTree("javax_imageio_gif_stream_1.0");
                IIOMetadataNode screen = child(root, "LogicalScreenDescriptor");
                if (screen != null) {
                    width = parse(screen.getAttribute("logicalScreenWidth"));
                    height = parse(screen.getAttribute("logicalScreenHeight"));
                }
            }
            if (width <= 0 || height <= 0) {
                width = reader.getWidth(0);
                height = reader.getHeight(0);
            }
            SafeImage.checkGif(width, height);
            // 1枚の大きさは、枚数が多いほど小さくする（メモリを使いすぎないように）
            int side = 256;
            while (side > 64 && (long) count * Math.min(side, width) * Math.min(side, height) > 3_000_000L) {
                side -= 32;
            }
            BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = canvas.createGraphics();
            List<BufferedImage> frames = new ArrayList<>();
            int[] delays = new int[count];
            try {
                for (int i = 0; i < count; i++) {
                    SafeImage.checkGif(reader.getWidth(i), reader.getHeight(i));
                    BufferedImage frame = reader.read(i);
                    IIOMetadataNode root = (IIOMetadataNode) reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                    IIOMetadataNode desc = child(root, "ImageDescriptor");
                    IIOMetadataNode control = child(root, "GraphicControlExtension");
                    int left = desc == null ? 0 : parse(desc.getAttribute("imageLeftPosition"));
                    int top = desc == null ? 0 : parse(desc.getAttribute("imageTopPosition"));
                    int delay = control == null ? 10 : parse(control.getAttribute("delayTime"));
                    String disposal = control == null ? "none" : control.getAttribute("disposalMethod");
                    BufferedImage previous = "restoreToPrevious".equals(disposal) ? copy(canvas) : null;
                    g.drawImage(frame, left, top, null);
                    frames.add(scale(copy(canvas), side));
                    delays[i] = delay <= 1 ? 100 : delay * 10;
                    if ("restoreToBackgroundColor".equals(disposal)) {
                        g.setComposite(AlphaComposite.Clear);
                        g.fillRect(left, top, frame.getWidth(), frame.getHeight());
                        g.setComposite(AlphaComposite.SrcOver);
                    } else if (previous != null) {
                        g.setComposite(AlphaComposite.Src);
                        g.drawImage(previous, 0, 0, null);
                        g.setComposite(AlphaComposite.SrcOver);
                    }
                }
            } finally {
                g.dispose();
            }
            BufferedImage first = frames.get(0);
            return new Decoded(first.getWidth(), first.getHeight(), frames, delays);
        } finally {
            reader.dispose();
        }
    }

    private static IIOMetadataNode child(IIOMetadataNode node, String name) {
        for (int i = 0; i < node.getLength(); i++) {
            if (node.item(i) instanceof IIOMetadataNode && node.item(i).getNodeName().equals(name)) {
                return (IIOMetadataNode) node.item(i);
            }
        }
        return null;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    private static BufferedImage copy(BufferedImage src) {
        BufferedImage dst = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dst.createGraphics();
        g.setComposite(AlphaComposite.Src);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return dst;
    }

    private static BufferedImage scale(BufferedImage src, int maxSide) {
        int w = src.getWidth();
        int h = src.getHeight();
        double s = Math.min(1.0, maxSide / (double) Math.max(w, h));
        int nw = Math.max(1, (int) Math.round(w * s));
        int nh = Math.max(1, (int) Math.round(h * s));
        if (s >= 1.0 && src.getType() == BufferedImage.TYPE_INT_ARGB) {
            return src;
        }
        BufferedImage dst = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return dst;
    }

    // ---------------------------------------------------------------- 添付と送信

    public static Path pendingFile() {
        return pendingFile;
    }

    public static void setPendingFile(Path file) {
        ChatFiles.clear(); // 添付は一度に1つ
        pendingFile = file;
        pendingUrl = null;
    }

    public static String pendingUrl() {
        return pendingUrl;
    }

    public static void setPendingUrl(String url) {
        ChatFiles.clear();
        pendingUrl = url;
        pendingFile = null;
    }

    public static boolean hasPending() {
        return pendingFile != null || pendingUrl != null;
    }

    public static void clearPending() {
        ChatFiles.clear();
        pendingFile = null;
        pendingUrl = null;
    }

    /** 添付する前に確かめる。だめなら理由の翻訳キー、よければ null。 */
    public static String checkFile(Path file) {
        try {
            long size = Files.size(file);
            if (size > maxUploadBytes() && (compressTarget() <= 0 || size > ImageShrink.MAX_SOURCE)) {
                return "minecrafttweak.chat_images.error.too_big";
            }
            byte[] head = new byte[12];
            try (InputStream in = Files.newInputStream(file)) {
                int n = 0;
                while (n < head.length) {
                    int r = in.read(head, n, head.length - n);
                    if (r <= 0) {
                        break;
                    }
                    n += r;
                }
                if (n < head.length || !ChatImageFormat.supported(head)) {
                    return "minecrafttweak.chat_images.error.not_image";
                }
            }
            return null;
        } catch (Exception e) {
            return "minecrafttweak.chat_images.error.read";
        }
    }

    /** 送る前に圧縮する大きさ（バイト。サーバーの上限も超えない）。圧縮しない設定なら 0。 */
    private static int compressTarget() {
        try {
            return ChatImageFeature.INSTANCE.compress.get()
                    ? Math.min(ChatImageFeature.INSTANCE.compressKb.get() * 1024, maxUploadBytes()) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    /** 圧縮する設定で大きすぎる画像なら、圧縮する（別のスレッドで呼ぶ）。 */
    private static byte[] compressed(byte[] bytes, int target) {
        if (target <= 0 || bytes.length <= target) {
            return bytes;
        }
        byte[] small = ImageShrink.shrink(bytes, target);
        if (small != bytes) {
            Minecraft mc = Minecraft.getMinecraft();
            mc.addScheduledTask(() -> addMessage(Component.translatable("minecrafttweak.chat_images.compressed",
                    (bytes.length + 1023) / 1024, (small.length + 1023) / 1024)));
        }
        return small;
    }

    public static int maxUploadBytes() {
        try {
            // ほかの人のサーバーでは、ホストの上限に合わせる（それより大きいとサーバーに断られる）
            return (int) com.eeeeeeruki.minecrafttweak.core.HostSettings.number(ChatImageFeature.INSTANCE.id(), "max_upload_kb",
                    ChatImageFeature.INSTANCE.maxUploadKb.get()) * 1024;
        } catch (Exception e) {
            return 1024 * 1024;
        }
    }

    /** チャットを送るとき。添付があれば画像として送り、ふつうのチャットは送らない。 */
    public static boolean onSend(String message) {
        if (ChatFiles.onSend(message)) {
            return true;
        }
        if (!hasPending() || !enabled()) {
            return false;
        }
        String text = message == null ? "" : message.trim();
        if (text.startsWith("/")) {
            return false;
        }
        Path file = pendingFile;
        String url = pendingUrl;
        clearPending();
        Minecraft mc = Minecraft.getMinecraft();
        if (!serverSupportsFiles()) {
            addMessage(Component.translatable("minecrafttweak.chat_images.attach.file_unavailable"));
            return true;
        }
        if (text.length() > 256) {
            text = text.substring(0, 256);
        }
        if (!text.isEmpty()) {
            mc.ingameGUI.getChatGUI().addToSentMessages(text);
        }
        if (url != null) {
            // リンクの画像は、自分が読み込んでから、ファイルと同じようにサーバーへ送る（見る人はリンク先につながらない）
            String caption = text;
            int target = compressTarget();
            addMessage(Component.translatable("minecrafttweak.chat_images.sending_link"));
            POOL.submit(() -> {
                try {
                    byte[] data = compressed(download(url), target);
                    mc.addScheduledTask(() -> sendBytes(caption, data));
                } catch (LoadException e) {
                    mc.addScheduledTask(() -> addMessage(Component.translatable("minecrafttweak.chat_images.error.link_failed",
                            Component.translatable(e.key, e.args))));
                } catch (Exception e) {
                    mc.addScheduledTask(() -> addMessage(Component.translatable("minecrafttweak.chat_images.error.link_failed",
                            Component.translatable("minecrafttweak.chat_images.reason.network"))));
                }
            });
            return true;
        }
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            addMessage(Component.translatable("minecrafttweak.chat_images.error.read"));
            return true;
        }
        int target = compressTarget();
        if (target > 0 && bytes.length > target) {
            String caption = text;
            POOL.submit(() -> {
                byte[] small = compressed(bytes, target);
                mc.addScheduledTask(() -> sendBytes(caption, small));
            });
        } else {
            sendBytes(text, bytes);
        }
        return true;
    }

    /** 画像の中身をサーバーへ送る（メインスレッドで呼ぶ）。 */
    private static void sendBytes(String text, byte[] bytes) {
        if (bytes.length > maxUploadBytes() || !ChatImageFormat.supported(bytes)) {
            addMessage(Component.translatable(bytes.length > maxUploadBytes()
                    ? "minecrafttweak.chat_images.error.too_big" : "minecrafttweak.chat_images.error.not_image", maxUploadBytes() / 1024));
            return;
        }
        if (!serverSupportsFiles()) {
            addMessage(Component.translatable("minecrafttweak.chat_images.attach.file_unavailable"));
            return;
        }
        // 自分の画面では、サーバーからもらわなくても出せるように先に読んでおく
        String id = ChatImageFormat.id(bytes);
        String key = "id:" + id;
        if (!CACHE.containsKey(key)) {
            Img img = new Img(key);
            CACHE.put(key, img);
            trimCache();
            REQUESTED.add(id);
            POOL.submit(() -> decodeAndUpload(img, bytes));
        }
        int chunk = ChatImageNetwork.UPLOAD_CHUNK;
        int total = Math.max(1, (bytes.length + chunk - 1) / chunk);
        for (int i = 0; i < total; i++) {
            int from = i * chunk;
            int to = Math.min(bytes.length, from + chunk);
            ChatImageNetwork.sendUpload(i, total, text, java.util.Arrays.copyOfRange(bytes, from, to));
        }
    }

    // ---------------------------------------------------------------- 画面

    private static void onScreenInit(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!(event.getGui() instanceof GuiChat) || !enabled() && !ChatFiles.enabled()) {
            return;
        }
        Object field = Reflect.get(INPUT, event.getGui());
        if (!(field instanceof GuiTextField)) {
            return;
        }
        GuiTextField input = (GuiTextField) field;
        input.x = input.x + 14;
        input.width = input.width - 14;
        int height = event.getGui().height;
        LButton plus = new LButton(2, height - 14, 12, 12, Component.literal("+"), b -> {
            keepPending = true;
            Minecraft.getMinecraft().displayGuiScreen(new ChatAttachScreen(input.getText()));
        }).tooltip(Component.translatable("minecrafttweak.chat_images.plus"));
        event.getButtonList().add(plus);
    }

    private static void onScreenRender(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!(event.getGui() instanceof GuiChat) || !(hasPending() && enabled() || ChatFiles.pending() != null)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        Path file = ChatFiles.pending() != null ? ChatFiles.pending() : pendingFile;
        String name = file != null ? com.eeeeeeruki.minecrafttweak.server.ChatFileFormat.safeName(file.getFileName().toString()) : shorten(pendingUrl);
        String text = I18n.format("minecrafttweak.chat_images.attached", name);
        int w = mc.fontRenderer.getStringWidth(text);
        int height = event.getGui().height;
        Gui.drawRect(2, height - 27, 2 + w + 4, height - 15, 0xC0000000);
        mc.fontRenderer.drawStringWithShadow(text, 4, height - 25, 0x55FF55);
    }

    private static String shorten(String url) {
        if (url == null) {
            return "";
        }
        return url.length() <= 48 ? url : url.substring(0, 45) + "...";
    }
}
