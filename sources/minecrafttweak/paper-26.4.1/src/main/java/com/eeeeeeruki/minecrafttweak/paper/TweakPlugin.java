package com.eeeeeeruki.minecrafttweak.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * minEcraft twEEk の Paper 版。サーバーだけで動く機能を入れている。
 * twEEk（mod 版）を入れているプレイヤーには、ホストの設定・ダイスの見た目・メッセージの削除なども、mod 版と同じ通信で届ける。
 * 意見箱はサーバーには要らないので入れていない。
 */
public final class TweakPlugin extends JavaPlugin implements Listener {
    Settings settings;
    Net net;
    ChatImages chatImages;
    ChatFiles chatFiles;
    LongChat longChat;
    DiceBot diceBot;
    ChatExtras chatExtras;
    Cooldowns cooldowns;
    Spawns spawns;
    CommandLevels commandLevels;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (Settings.migrate(getConfig())) {
            saveConfig();
        }
        settings = new Settings(getConfig());
        net = new Net(this);
        chatImages = new ChatImages(this);
        chatFiles = new ChatFiles(this);
        longChat = new LongChat(this);
        diceBot = new DiceBot(this);
        chatExtras = new ChatExtras(this);
        cooldowns = new Cooldowns(this);
        spawns = new Spawns(this);
        commandLevels = new CommandLevels(this);
        getServer().getScheduler().runTaskTimer(this, commandLevels::applyAll, 100L, 100L);
        net.register();
        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(new Mention(this), this);
        pm.registerEvents(diceBot, this);
        pm.registerEvents(chatExtras, this);
        pm.registerEvents(cooldowns, this);
        pm.registerEvents(spawns, this);
        pm.registerEvents(new XpPickup(this), this);
        pm.registerEvents(new MobTweaks(this), this);
        applySettings();
        getLogger().info("minEcraft twEEk (Paper) を読み込みました");
    }

    @Override
    public void onDisable() {
        cooldowns.clearAll();
        spawns.restore();
        diceBot.shutdown();
        chatFiles.shutdown();
    }

    /** 設定が変わったとき、ワールドやプレイヤーに合わせる。 */
    void applySettings() {
        cooldowns.applyAll();
        spawns.apply();
        commandLevels.applyAll();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            if (Settings.migrate(getConfig())) {
                saveConfig();
            }
            settings = new Settings(getConfig());
            applySettings();
            // twEEk を入れているプレイヤーには、新しい設定をすぐ送る
            byte[] host = settings.hostSettings();
            for (var p : getServer().getOnlinePlayers()) {
                if (Net.modded(p)) {
                    net.sendData(p, "@host", 0, 1, host);
                }
            }
            sender.sendMessage(Component.text("minEcraft twEEk の設定を読みなおしました。", NamedTextColor.GREEN));
            return true;
        }
        return false;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        cooldowns.apply(e.getPlayer());
        commandLevels.apply(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        commandLevels.forget(e.getPlayer());
        var id = e.getPlayer().getUniqueId();
        Net.MODDED.remove(id);
        chatImages.onLogout(id);
        chatFiles.onLogout(id);
        longChat.onLogout(id);
    }
}
