package com.eeeeeeruki.claudeupdater.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
//#if MC<260300
import org.lwjgl.glfw.GLFW;
//#endif
//#if FABRIC and MC>=260100
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
//#elif FABRIC
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
//#elif NEO21
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
//#elif not (FORGE and MC>=12109)
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
//#endif

import java.util.Locale;

/**
 * The two key mappings (they show up in Controls and can be changed there), and reading them straight from the
 * keyboard. The keys are read every client tick instead of through key events: that works the same way on
 * the title screen, on any other menu and while playing, on every loader and version.
 */
public final class Keys {
    private Keys() {
    }

    // key codes: GLFW keys up to 26.2, SDL scancodes from 26.3 (Minecraft moved from GLFW to SDL)
//#if MC>=260300
    private static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYBOARD;
    private static final int K_U = InputConstants.KEY_U;
    private static final int K_LSHIFT = InputConstants.KEY_LSHIFT, K_RSHIFT = InputConstants.KEY_RSHIFT;
    private static final int K_LCTRL = InputConstants.KEY_LCONTROL, K_RCTRL = InputConstants.KEY_RCONTROL;
    private static final int K_LALT = InputConstants.KEY_LALT, K_RALT = InputConstants.KEY_RALT;
    private static final int K_LSUPER = InputConstants.KEY_LGUI, K_RSUPER = InputConstants.KEY_RGUI;
//#else
    private static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYSYM;
    private static final int K_U = GLFW.GLFW_KEY_U;
    private static final int K_LSHIFT = GLFW.GLFW_KEY_LEFT_SHIFT, K_RSHIFT = GLFW.GLFW_KEY_RIGHT_SHIFT;
    private static final int K_LCTRL = GLFW.GLFW_KEY_LEFT_CONTROL, K_RCTRL = GLFW.GLFW_KEY_RIGHT_CONTROL;
    private static final int K_LALT = GLFW.GLFW_KEY_LEFT_ALT, K_RALT = GLFW.GLFW_KEY_RIGHT_ALT;
    private static final int K_LSUPER = GLFW.GLFW_KEY_LEFT_SUPER, K_RSUPER = GLFW.GLFW_KEY_RIGHT_SUPER;
//#endif

//#if MC>=12109
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.MISC;
//#else
    private static final String CATEGORY = "key.categories.misc";
//#endif

//#if FABRIC or (FORGE and MC>=12109)
    /** Ctrl + this key (U by default) opens the update check, from any menu or while playing. */
    public static final KeyMapping UPDATE = new KeyMapping("MODの更新を確認", KEYBOARD, K_U, CATEGORY);
    /**
     * Hold this together with Ctrl while opening the update menu to get the install screen. Shown as ??? in
     * Controls. Right Shift by default so it does not take Left Shift away from sneaking; either Shift works.
     */
    public static final KeyMapping SECRET = new KeyMapping("???", KEYBOARD, K_RSHIFT, CATEGORY);
//#else
    /** Opens the update check from any menu or while playing. Ctrl+U by default. */
    public static final KeyMapping UPDATE = new KeyMapping("MODの更新を確認", KeyConflictContext.UNIVERSAL, KeyModifier.CONTROL,
            KEYBOARD, K_U, CATEGORY);
    /** Hold this while opening the update menu to get the install screen. Ctrl+Shift by default, shown as ??? in Controls. */
    public static final KeyMapping SECRET = new KeyMapping("???", KeyConflictContext.GUI, KeyModifier.CONTROL,
            KEYBOARD, K_LSHIFT, CATEGORY);
//#endif

//#if FABRIC
    /** Fabric: adds the keys to Controls (called from the client entry point). */
    public static void registerFabric() {
//#if MC>=260100
        KeyMappingHelper.registerKeyMapping(UPDATE);
        KeyMappingHelper.registerKeyMapping(SECRET);
//#else
        KeyBindingHelper.registerKeyBinding(UPDATE);
        KeyBindingHelper.registerKeyBinding(SECRET);
//#endif
    }
//#endif

    private static boolean updateWasDown;

    /** True once per press of the update shortcut (with its modifier). */
    public static boolean updatePressed() {
        boolean down = isDown(UPDATE);
        boolean pressed = down && !updateWasDown;
        updateWasDown = down;
        return pressed;
    }

    /** True while the ??? key (and its modifier) is held. */
    public static boolean secretHeld() {
        return isDown(SECRET);
    }

    private static boolean isDown(KeyMapping k) {
        InputConstants.Key key = boundKey(k);
        if (key == null || key.equals(InputConstants.UNKNOWN)) return false;
        int code = key.getValue();
        boolean down;
        if (key.getType() == KEYBOARD) {
            down = keyDown(code);
            // either Shift / Ctrl / Alt counts, whichever side was bound
            if (code == K_LSHIFT || code == K_RSHIFT) down = shift();
            if (code == K_LCTRL || code == K_RCTRL) down = ctrl();
            if (code == K_LALT || code == K_RALT) down = alt();
        } else if (key.getType() == InputConstants.Type.MOUSE) {
            down = mouseDown(code);
        } else {
            down = false;
        }
        return down && modifierDown(k);
    }

    private static InputConstants.Key boundKey(KeyMapping k) {
//#if FABRIC and MC>=260100
        return KeyMappingHelper.getBoundKeyOf(k);
//#elif FABRIC
        return KeyBindingHelper.getBoundKeyOf(k);
//#else
        return k.getKey();
//#endif
    }

    private static boolean modifierDown(KeyMapping k) {
//#if FABRIC or (FORGE and MC>=12109)
        return ctrl(); // no key modifiers here (Fabric, Forge 1.21.9+): both keys are used together with Ctrl
//#else
        KeyModifier m = k.getKeyModifier();
        if (m == KeyModifier.CONTROL) return ctrl();
        if (m == KeyModifier.SHIFT) return shift();
        if (m == KeyModifier.ALT) return alt();
        return true;
//#endif
    }

    private static boolean keyDown(int code) {
        if (code <= 0) return false;
//#if MC>=260300
        return InputConstants.isKeyDown(code);
//#elif MC>=12109
        return GLFW.glfwGetKey(Minecraft.getInstance().getWindow().handle(), code) == GLFW.GLFW_PRESS;
//#else
        return GLFW.glfwGetKey(Minecraft.getInstance().getWindow().getWindow(), code) == GLFW.GLFW_PRESS;
//#endif
    }

    private static boolean mouseDown(int button) {
//#if MC>=260300
        return false; // SDL: mouse buttons are not polled here (bind the shortcut to a key)
//#elif MC>=12109
        return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().handle(), button) == GLFW.GLFW_PRESS;
//#else
        return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(), button) == GLFW.GLFW_PRESS;
//#endif
    }

    private static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

    /** Ctrl (Command on a Mac, like the game's own shortcuts). */
    static boolean ctrl() {
        if (MAC) return keyDown(K_LSUPER) || keyDown(K_RSUPER);
        return keyDown(K_LCTRL) || keyDown(K_RCTRL);
    }

    static boolean shift() {
        return keyDown(K_LSHIFT) || keyDown(K_RSHIFT);
    }

    static boolean alt() {
        return keyDown(K_LALT) || keyDown(K_RALT);
    }

    /** How the shortcut is shown in texts, e.g. "Ctrl+U". */
    public static String updateName() {
        String key = UPDATE.getTranslatedKeyMessage().getString();
//#if FABRIC or (FORGE and MC>=12109)
        return (MAC ? "Cmd+" : "Ctrl+") + key;
//#else
        return key; // Forge already writes the modifier in front ("Ctrl + U")
//#endif
    }
}
