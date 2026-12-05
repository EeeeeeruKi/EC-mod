package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.feature.client.SystemLanguageFeature;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.LButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiLanguage;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.Language;
import net.minecraft.client.resources.LanguageManager;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.resource.VanillaResourceType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.FMLClientHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * ゲームの言語を、パソコン（システム）の言語に合わせる（1.12.2 版）。
 * 初めて起動したときに言語を選んでいなければ合わせる。言語の画面の右上のボタンで、合わせるかどうかを切りかえられる。
 */
public final class SystemLanguage {
    private static boolean checkedAtStart;
    /** 起動時の読み込みが終わってから言語を切り替えるための印。 */
    private static boolean pendingApply;
    private static int readyTicks;
    private static LButton toggle;
    private static boolean registered;

    private SystemLanguage() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        MinecraftForge.EVENT_BUS.register(new Handler());
    }

    private static boolean enabled() {
        SystemLanguageFeature f = SystemLanguageFeature.INSTANCE;
        return f != null && f.isEnabled();
    }

    // ------------------------------------------------------------------ 「合わせる」の保存

    private static Path stateFile() {
        return Minecraft.getMinecraft().gameDir.toPath().resolve("config").resolve("minecrafttweak").resolve("system_language.txt");
    }

    private static boolean following() {
        if (!enabled()) {
            return false;
        }
        try {
            Path f = stateFile();
            if (!Files.exists(f)) {
                // まだ決めていない（初めて起動したとき）: 言語を自分で選んでいなければ（最初の英語のままなら）、システムの言語に合わせる
                boolean first = "en_us".equals(Minecraft.getMinecraft().gameSettings.language);
                setFollowing(first);
                return first;
            }
            return new String(Files.readAllBytes(f), StandardCharsets.UTF_8).trim().equals("true");
        } catch (IOException e) {
            return false;
        }
    }

    private static void setFollowing(boolean value) {
        try {
            Path f = stateFile();
            Files.createDirectories(f.getParent());
            Files.write(f, (value ? "true" : "false").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save the system language setting", e);
        }
    }

    // ------------------------------------------------------------------ パソコンの言語

    /** パソコンの言語に一番近い、マイクラにある言語のコード（例: ja_jp）。 */
    public static String systemCode(LanguageManager languages) {
        String[] lc = OsLanguage.get();
        String lang = lc[0];
        String country = lc[1];
        String full = lang + "_" + country;
        if (!country.isEmpty() && languages.getLanguage(full) != null) {
            return full;
        }
        if (lang.equals("zh") && languages.getLanguage("zh_cn") != null) {
            return "zh_cn"; // 国が分からない中国語は簡体字にする
        }
        for (Language li : languages.getLanguages()) {
            if (li.getLanguageCode().startsWith(lang + "_")) {
                return li.getLanguageCode();
            }
        }
        return "en_us";
    }

    private static void applySystemLanguage() {
        Minecraft mc = Minecraft.getMinecraft();
        LanguageManager languages = mc.getLanguageManager();
        String code = systemCode(languages);
        Language target = languages.getLanguage(code);
        if (target == null || code.equals(languages.getCurrentLanguage().getLanguageCode())) {
            return;
        }
        MinecraftTweak.LOGGER.info("minEcraft twEEk: switching to the system language {}", code);
        // 言語の画面で選んだときと同じ順で切りかえる
        languages.setCurrentLanguage(target);
        mc.gameSettings.language = code;
        FMLClientHandler.instance().refreshResources(VanillaResourceType.LANGUAGES);
        mc.fontRenderer.setUnicodeFlag(languages.isCurrentLocaleUnicode() || mc.gameSettings.forceUnicodeFont);
        mc.fontRenderer.setBidiFlag(languages.isCurrentLanguageBidirectional());
        mc.gameSettings.saveOptions();
    }

    private static Component toggleText() {
        return Component.translatable("minecrafttweak.system_language.entry").append(": ").append(TextSettings.onOff(following()));
    }

    public static final class Handler {
        @SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END || !pendingApply) {
                return;
            }
            // 読み込みがすべて終わって、少し落ち着いてから（1秒）切り替える
            if (!SoundReady.ready()) {
                readyTicks = 0;
                return;
            }
            if (++readyTicks < 20) {
                return;
            }
            pendingApply = false;
            applySystemLanguage();
        }

        @SubscribeEvent
        public void onScreenInit(GuiScreenEvent.InitGuiEvent.Post event) {
            GuiScreen screen = event.getGui();
            if (screen instanceof GuiMainMenu && !checkedAtStart) {
                checkedAtStart = true;
                pendingApply = following();
            }
            toggle = null;
            if (!(screen instanceof GuiLanguage) || !enabled()) {
                return;
            }
            toggle = new LButton(screen.width - 156, 5, 150, 20, toggleText(), b -> {
                boolean now = !following();
                setFollowing(now);
                if (now) {
                    applySystemLanguage();
                }
                b.setMessage(toggleText());
            }).tooltip(Component.literal(OsLanguage.get()[0] + "_" + OsLanguage.get()[1]));
            event.getButtonList().add(toggle);
        }

        /** 言語の画面を閉じるとき、システムの言語ではない言語を選んでいたら「合わせる」をやめる。 */
        @SubscribeEvent
        public void onScreenClosing(GuiOpenEvent event) {
            Minecraft mc = Minecraft.getMinecraft();
            if (!(mc.currentScreen instanceof GuiLanguage) || event.getGui() instanceof GuiLanguage || !enabled()) {
                return;
            }
            if (following() && !systemCode(mc.getLanguageManager()).equals(mc.gameSettings.language)) {
                setFollowing(false);
            }
        }
    }
}
