package com.mcadminpanel.server;

import com.mcadminpanel.data.PlayerSnapshot;
import com.mcadminpanel.network.C2SPayloads;
import com.mcadminpanel.network.S2CPayloads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/**
 * Reads and changes player state with vanilla APIs.
 *
 * <p>Actions (argument in parentheses): {@code gamemode}(survival|creative|adventure|spectator), {@code heal},
 * {@code feed}, {@code set_health}(float), {@code set_xp_level}(int), {@code effect_give}(id;seconds;amplifier),
 * {@code effect_clear}, {@code tp_to}, {@code tp_here}, {@code toggle_fly}, {@code extinguish}, {@code kill},
 * {@code kick}(reason), {@code op}, {@code deop}.
 */
public final class PlayerService {
    private PlayerService() {
    }

    public static S2CPayloads.Players snapshotAll(MinecraftServer server) {
        List<PlayerSnapshot> list = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            list.add(snapshot(server, p));
        }
        list.sort(Comparator.comparing(PlayerSnapshot::name, String.CASE_INSENSITIVE_ORDER));
        return new S2CPayloads.Players(list);
    }

    private static PlayerSnapshot snapshot(MinecraftServer server, ServerPlayer p) {
        List<PlayerSnapshot.Effect> effects = new ArrayList<>();
        for (MobEffectInstance e : p.getActiveEffects()) {
            String id = e.getEffect().unwrapKey().map(k -> k.location().toString()).orElse("?");
            effects.add(new PlayerSnapshot.Effect(id, e.getAmplifier(), e.getDuration()));
        }
        return new PlayerSnapshot(
                p.getUUID(),
                p.getGameProfile().getName(),
                p.getHealth(),
                p.getMaxHealth(),
                p.getFoodData().getFoodLevel(),
                p.getFoodData().getSaturationLevel(),
                p.experienceLevel,
                p.gameMode.getGameModeForPlayer().getId(),
                p.level().dimension().location().toString(),
                p.getX(), p.getY(), p.getZ(),
                p.connection.latency(),
                server.getProfilePermissions(p.getGameProfile()),
                p.getAbilities().mayfly,
                p.getAbilities().flying,
                p.getAbilities().invulnerable,
                effects);
    }

    public static S2CPayloads.Inventory inventoryOf(ServerPlayer p) {
        Inventory inv = p.getInventory();
        List<ItemStack> items = new ArrayList<>(Inventory.INVENTORY_SIZE + 5);
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) items.add(inv.items.get(i).copy());
        for (int i = 0; i < inv.armor.size(); i++) items.add(inv.armor.get(i).copy());
        items.add(inv.offhand.get(0).copy());
        return new S2CPayloads.Inventory(p.getUUID(), items);
    }

    private static boolean isSensitive(String action) {
        return action.equals("kick") || action.equals("op") || action.equals("deop");
    }

    public static void handle(ServerPlayer actor, C2SPayloads.PlayerAction a) {
        if (!PermissionGuard.require(actor, isSensitive(a.action()), "player:" + a.action())) return;
        // OP と OP 解除は、設定に関係なく権限レベル 3 以上が必要
        if ((a.action().equals("op") || a.action().equals("deop")) && !actor.hasPermissions(3)) {
            AdminLog.failure(actor, Component.translatable("mcadminpanel.error.no_permission"));
            return;
        }

        MinecraftServer server = actor.server;
        ServerPlayer target = server.getPlayerList().getPlayer(a.target());
        if (target == null) {
            AdminLog.failure(actor, Component.translatable("mcadminpanel.error.player_offline"));
            return;
        }
        String name = target.getGameProfile().getName();
        Component nameC = target.getDisplayName();

        try {
            switch (a.action()) {
                case "gamemode" -> {
                    GameType type = GameType.byName(a.arg(), null);
                    if (type == null) throw new IllegalArgumentException(a.arg());
                    target.setGameMode(type);
                    AdminLog.success(actor, "gamemode " + type.getName() + " -> " + name,
                            Component.translatable("mcadminpanel.log.gamemode", nameC, type.getLongDisplayName()));
                }
                case "heal" -> {
                    target.setHealth(target.getMaxHealth());
                    target.clearFire();
                    AdminLog.success(actor, "heal " + name, Component.translatable("mcadminpanel.log.heal", nameC));
                }
                case "feed" -> {
                    target.getFoodData().setFoodLevel(20);
                    target.getFoodData().setSaturation(20.0F);
                    AdminLog.success(actor, "feed " + name, Component.translatable("mcadminpanel.log.feed", nameC));
                }
                case "set_health" -> {
                    float hp = Mth.clamp(Float.parseFloat(a.arg()), 0.5F, target.getMaxHealth());
                    target.setHealth(hp);
                    AdminLog.success(actor, "set health " + hp + " -> " + name,
                            Component.translatable("mcadminpanel.log.set_health", nameC, hp));
                }
                case "set_xp_level" -> {
                    int lvl = Mth.clamp(Integer.parseInt(a.arg().trim()), 0, 1_000_000);
                    target.setExperienceLevels(lvl);
                    AdminLog.success(actor, "set xp level " + lvl + " -> " + name,
                            Component.translatable("mcadminpanel.log.set_xp", nameC, lvl));
                }
                case "effect_give" -> {
                    String[] parts = a.arg().split(";");
                    ResourceLocation id = ResourceLocation.parse(parts[0].trim());
                    int seconds = parts.length > 1 ? Mth.clamp(Integer.parseInt(parts[1].trim()), 1, 1_000_000) : 30;
                    int amp = parts.length > 2 ? Mth.clamp(Integer.parseInt(parts[2].trim()), 0, 255) : 0;
                    Optional<Holder.Reference<MobEffect>> effect = BuiltInRegistries.MOB_EFFECT.getHolder(id);
                    if (effect.isEmpty()) {
                        AdminLog.failure(actor, Component.translatable("mcadminpanel.error.unknown_effect", id.toString()));
                        return;
                    }
                    target.addEffect(new MobEffectInstance(effect.get(), seconds * 20, amp), actor);
                    AdminLog.success(actor, "effect " + id + " " + seconds + "s amp " + amp + " -> " + name,
                            Component.translatable("mcadminpanel.log.effect_give", effect.get().value().getDisplayName(), nameC));
                }
                case "effect_clear" -> {
                    target.removeAllEffects();
                    AdminLog.success(actor, "clear effects " + name, Component.translatable("mcadminpanel.log.effect_clear", nameC));
                }
                case "tp_to" -> {
                    actor.teleportTo(target.serverLevel(), target.getX(), target.getY(), target.getZ(), target.getYRot(), target.getXRot());
                    AdminLog.success(actor, "teleport to " + name, Component.translatable("mcadminpanel.log.tp_to", actor.getDisplayName(), nameC));
                }
                case "tp_here" -> {
                    target.teleportTo(actor.serverLevel(), actor.getX(), actor.getY(), actor.getZ(), actor.getYRot(), actor.getXRot());
                    AdminLog.success(actor, "teleport " + name + " here", Component.translatable("mcadminpanel.log.tp_to", nameC, actor.getDisplayName()));
                }
                case "toggle_fly" -> {
                    var abilities = target.getAbilities();
                    abilities.mayfly = !abilities.mayfly;
                    if (!abilities.mayfly && !target.isCreative() && !target.isSpectator()) abilities.flying = false;
                    target.onUpdateAbilities();
                    AdminLog.success(actor, "fly " + abilities.mayfly + " -> " + name,
                            Component.translatable(abilities.mayfly ? "mcadminpanel.log.fly_on" : "mcadminpanel.log.fly_off", nameC));
                }
                case "extinguish" -> {
                    target.clearFire();
                    AdminLog.success(actor, "extinguish " + name, Component.translatable("mcadminpanel.log.extinguish", nameC));
                }
                case "kill" -> {
                    target.kill();
                    AdminLog.success(actor, "kill " + name, Component.translatable("mcadminpanel.log.kill", nameC));
                }
                case "kick" -> {
                    if (target == actor) {
                        AdminLog.failure(actor, Component.translatable("mcadminpanel.error.self"));
                        return;
                    }
                    String reason = a.arg().isBlank() ? "Kicked by an operator" : a.arg();
                    target.connection.disconnect(Component.literal(reason));
                    AdminLog.success(actor, "kick " + name + " (" + reason + ")", Component.translatable("mcadminpanel.log.kick", nameC, reason));
                }
                case "op" -> {
                    server.getPlayerList().op(target.getGameProfile());
                    AdminLog.success(actor, "op " + name, Component.translatable("mcadminpanel.log.op", nameC));
                }
                case "deop" -> {
                    if (target == actor) {
                        AdminLog.failure(actor, Component.translatable("mcadminpanel.error.self"));
                        return;
                    }
                    server.getPlayerList().deop(target.getGameProfile());
                    AdminLog.success(actor, "deop " + name, Component.translatable("mcadminpanel.log.deop", nameC));
                }
                default -> AdminLog.failure(actor, Component.translatable("mcadminpanel.error.unknown_action", a.action()));
            }
        } catch (IllegalArgumentException e) {
            // NumberFormatException and ResourceLocationException are both IllegalArgumentExceptions
            AdminLog.failure(actor, Component.translatable("mcadminpanel.error.bad_value", a.arg()));
        }
    }
}
