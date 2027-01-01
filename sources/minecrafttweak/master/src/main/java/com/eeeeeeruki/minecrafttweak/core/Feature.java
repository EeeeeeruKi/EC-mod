package com.eeeeeeruki.minecrafttweak.core;

//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 1つの改善機能。これを継承して feature パッケージに作り、Features に登録する。
 *
 * - Quark にある機能は作らない（Quark は前提MOD）。
 * - 機能は最初はオフ（ゑるきが「デフォルトで有効」と言ったものだけオン）。
 * - イベントは register() で登録する。処理の最初で isEnabled() を確認すれば、
 *   設定でオフにした瞬間から止まる。
 * - 機能ごとの追加設定は addOptions() の中で intOption / doubleOption / boolOption を使って作る。
 *   作った順に「機能番号a」「機能番号b」…の番号が付き、詳細設定画面と設定コードで変更できる。
 * - 名前と説明は lang の minecrafttweak.feature.&lt;id&gt; と .desc、
 *   詳細設定の名前は minecrafttweak.feature.&lt;id&gt;.&lt;設定id&gt;、説明は .desc に書く。
 * - クライアント専用のクラスを使う処理は、別クラスに分けて Dist を確認してから呼ぶ。
 */
public abstract class Feature {
    private final String id;
    private final FeatureCategory category;
    private final String comment;
    private final boolean enabledByDefault;
    private final List<FeatureOption> options = new ArrayList<>();
    private ModConfigSpec.BooleanValue enabled;
    /** {@link #bannable()} の機能を、サーバーが禁止するか。 */
    private ModConfigSpec.BooleanValue serverBan;
    /** {@link #advantage()} の機能の、数字の設定の上限（サーバーが決める）。 */
    private final List<FeatureOption> limits = new ArrayList<>();

    protected Feature(String id, FeatureCategory category, String comment) {
        this(id, category, false, comment);
    }

    /** 最初からオンにしたい機能だけ（ゑるきが指定したもの）。 */
    protected Feature(String id, FeatureCategory category, boolean enabledByDefault, String comment) {
        this.id = id;
        this.category = category;
        this.enabledByDefault = enabledByDefault;
        this.comment = comment;
    }

    public final String id() {
        return id;
    }

    public final FeatureCategory category() {
        return category;
    }

    /**
     * 設定画面のホームで、どちらに出すか。「クライアント」の節の機能はクライアント、それ以外はサーバー。
     * プレイヤーとサーバーのどちらにも要る機能や、節と動く場所が違う機能は上書きする。
     */
    public FeatureSide side() {
        return category == FeatureCategory.CLIENT ? FeatureSide.CLIENT : FeatureSide.SERVER;
    }

    /**
     * 「その他の設定」（サーバーの画面の右下）に出すなら、その場所。null ならふつうの一覧に出す。
     * ほかのmodの修正は「修正」に入る。「機能」に入れたい機能は、上書きして OtherSection.FEATURES を返す。
     */
    public OtherSection otherSection() {
        return category == FeatureCategory.FIXES ? OtherSection.FIXES : null;
    }

    /**
     * 自分の画面だけで動くけれど、ほかの人より有利になるかもしれない機能か。
     * true にすると、「その他の設定」の「サーバー設定」に、「禁止する」と、数字の設定の上限が自動で並ぶ
     * （数字が大きいほど有利、という決まりにする）。オン/オフと値は、その範囲でプレイヤーが自分で決める。
     * 数字は値を直接読まず、{@link #limited} で読むこと。hostControlled（サーバーが全部決める機能）とは一緒に使わない。
     */
    public boolean advantage() {
        return false;
    }

    /**
     * サーバーが禁止できる機能か。true にすると、「その他の設定」の「サーバー設定」に「禁止する」（最初はオフ）が並ぶ。
     * 上限も決められるようにするなら、代わりに {@link #advantage()} を true にする。
     */
    public boolean bannable() {
        return advantage();
    }

    /**
     * 機能の全部ではなく一部だけを、サーバーが禁止できるか。true にすると「サーバー設定」に「禁止する」が並ぶけれど、
     * 機能は止まらない（禁止した分は、サーバー側で {@link #serverBanLocally()} を見て止める）。bannable とは違って hostControlled でも使える。
     */
    public boolean partialBan() {
        return false;
    }

    /** 「サーバー設定」に行が並ぶか。 */
    public final boolean hasServerRule() {
        return bannable() || partialBan();
    }

    /** 「サーバー設定」の行の「〜を禁止する」に入れる名前と、{@link #partialBan()} の行の説明の lang キー。 */
    public final String banNameKey() {
        return partialBan() ? nameKey() + ".ban" : nameKey();
    }

    /** 禁止するかを保存する、コンフィグの中の名前と説明。 */
    protected String serverBanKey() {
        return "server_ban";
    }

    protected String serverBanComment() {
        return "Server: do not let players use this feature on this server.\n"
                + "サーバー用: このサーバーで、プレイヤーがこの機能を使うことを禁止します。";
    }

    /** ほかの人のサーバーに入っていて、そのサーバーの「サーバー設定」で禁止になっている。 */
    public final boolean bannedByServer() {
        return hasServerRule() && HostSettings.onRemoteServer()
                && Boolean.FALSE.equals(HostSettings.enabled(id + HostSettings.LIMIT));
    }

    /** 設定画面からサーバーの値を変えるのに要る OP レベル。 */
    public int editLevel() {
        return 3;
    }

    /** 設定コード（/minecrafttweak import など）で読み書きするか。レベル3の人に変えさせない機能は false。 */
    public boolean inTextSettings() {
        return true;
    }

    public final String nameKey() {
        return "minecrafttweak.feature." + id;
    }

    public final String descriptionKey() {
        return nameKey() + ".desc";
    }

    /**
     * 表示しない機能。設定の画面や一覧には出さず、コンフィグ（config/minecrafttweak.toml）にだけ出す。
     * 番号はふつうの機能とは別に数えて、頭に「#」を付ける（#1, #2…）。
     * 画面に説明が出ないので、コンフィグの説明（comment と、追加設定の comment）に番号・英語・日本語を必ず書く。
     */
    public boolean hiddenFeature() {
        return false;
    }

    /** ほかの機能にまとめて、なくした機能（番号の場所だけ残す）。 */
    public boolean retired() {
        return false;
    }

    /** あとから表示しないようにした機能は、もとの番号の場所を空けておく。 */
    public boolean keepsNumber() {
        return false;
    }

    /** コンフィグの中のオン/オフの名前。 */
    protected String enabledKey() {
        return "enabled";
    }

    /** テキスト設定で使う番号（1から。表示しない機能は #1 から）。 */
    public final String number() {
        return Features.numberOf(this);
    }

    public final List<FeatureOption> options() {
        return Collections.unmodifiableList(options);
    }

    final void buildConfig(ModConfigSpec.Builder builder) {
        enabled = builder.comment(comment).define(enabledKey(), enabledByDefault);
        addOptions(builder);
        if (bannable()) {
            if (hostControlled()) {
                throw new IllegalStateException("bannable() and hostControlled() cannot be used together: " + id);
            }
        }
        if (hasServerRule()) {
            serverBan = builder.comment(serverBanComment()).define(serverBanKey(), false);
        }
        if (advantage()) {
            for (FeatureOption o : new ArrayList<>(options)) {
                if (o.canLimit()) {
                    limits.add(o.createLimit(builder));
                }
            }
        }
    }

    /** サーバーが決める上限の一覧（{@link #advantage()} の機能だけ）。 */
    public final List<FeatureOption> limits() {
        return Collections.unmodifiableList(limits);
    }

    /** 自分の設定ファイルで、サーバーとして禁止しているか。 */
    public final boolean serverBanLocally() {
        return serverBan != null && TweakConfig.SPEC.isLoaded() && serverBan.get();
    }

    public final void setServerBan(boolean value) {
        if (serverBan != null && TweakConfig.SPEC.isLoaded()) {
            serverBan.set(value);
            serverBan.save();
        }
    }

    /** ほかの人のサーバーに入っていて、そのサーバーが禁止している（このMODがないサーバーは、禁止していないものとする）。 */
    public final boolean blockedByServer() {
        return bannable() && bannedByServer();
    }

    /** 数字の設定の、いま使う値（設定の id で探す）。 */
    public final double limited(String optionId) {
        for (FeatureOption o : options) {
            if (o.id().equals(optionId)) {
                return limited(o);
            }
        }
        throw new IllegalArgumentException(id + "." + optionId);
    }

    /** 数字の設定の、いま使う値。ほかの人のサーバーでは、サーバーの上限までにする。 */
    public final double limited(FeatureOption option) {
        double own = option.numberValue();
        if (!advantage() || !HostSettings.onRemoteServer()) {
            return own;
        }
        return Math.min(own, HostSettings.number(id + HostSettings.LIMIT, option.limitId(), own));
    }

    /** 機能ごとの追加設定を作る（必要なときだけ上書き）。 */
    protected void addOptions(ModConfigSpec.Builder builder) {
    }

    protected final ModConfigSpec.IntValue intOption(ModConfigSpec.Builder builder, String optionId,
                                                     String comment, int def, int min, int max) {
        ModConfigSpec.IntValue value = builder.comment(comment).defineInRange(optionId, def, min, max);
        options.add(new FeatureOption(this, optionId, FeatureOption.Type.INT, value, min, max));
        return value;
    }

    protected final ModConfigSpec.DoubleValue doubleOption(ModConfigSpec.Builder builder, String optionId,
                                                           String comment, double def, double min, double max) {
        ModConfigSpec.DoubleValue value = builder.comment(comment).defineInRange(optionId, def, min, max);
        options.add(new FeatureOption(this, optionId, FeatureOption.Type.DOUBLE, value, min, max));
        return value;
    }

    protected final ModConfigSpec.BooleanValue boolOption(ModConfigSpec.Builder builder, String optionId,
                                                          String comment, boolean def) {
        ModConfigSpec.BooleanValue value = builder.comment(comment).define(optionId, def);
        options.add(new FeatureOption(this, optionId, FeatureOption.Type.BOOLEAN, value, 0, 1));
        return value;
    }

    protected final ModConfigSpec.ConfigValue<String> stringOption(ModConfigSpec.Builder builder, String optionId,
                                                                   String comment, String def) {
        ModConfigSpec.ConfigValue<String> value = builder.comment(comment).define(optionId, def);
        options.add(new FeatureOption(this, optionId, FeatureOption.Type.STRING, value, 0, 0));
        return value;
    }

    /** 直前に作った設定を、条件に合うときだけ詳細設定の画面に出す。 */
    /** 直前に作った設定を、人に見せないもの（APIキーなど）にする。設定コードに入らず、画面では伏せ字になる。 */
    protected final void secretOption() {
        options.get(options.size() - 1).setSecret();
    }

    /** 直前に作った設定を、サーバーに合わせない自分のPCだけの設定にする（ホストの設定に合わせている間も自分で変えられる）。 */
    protected final void localOption() {
        options.get(options.size() - 1).setLocal();
    }

    /** 直前に作った設定を、設定コードでは変えられないもの（プログラムの場所など）にする。 */
    protected final void deviceOption() {
        options.get(options.size() - 1).setDeviceOnly();
    }

    /** 0 から count-1 までを、ボタンで順に選ぶ設定。詳細設定の画面ではいちばん上に出す。 */
    protected final ModConfigSpec.IntValue choiceOption(ModConfigSpec.Builder builder, String optionId,
                                                        String comment, int def, int count) {
        ModConfigSpec.IntValue value = intOption(builder, optionId, comment, def, 0, count - 1);
        options.get(options.size() - 1).setChoices(count);
        options.get(options.size() - 1).setFirst();
        return value;
    }

    /** 直前に作った設定を、詳細設定の画面で上のほう（選ぶ設定のすぐ下）に出す。番号は変わらない。 */
    protected final void showFirst() {
        options.get(options.size() - 1).setFirst();
    }

    /** 直前に作った設定は、この版にはないもの（画面や一覧に出さない。番号はそろえるために残す）。 */
    protected final void absentOption() {
        options.get(options.size() - 1).setAbsent();
    }

    protected final void onlyShowWhen(java.util.function.BooleanSupplier visible) {
        options.get(options.size() - 1).setVisible(visible);
    }

    /** 文字の設定で、詳細設定の画面に「参照」ボタン（ファイルを選ぶ）を付けるもの。 */
    protected final ModConfigSpec.ConfigValue<String> fileOption(ModConfigSpec.Builder builder, String optionId,
                                                                 String comment, String def, String... patterns) {
        ModConfigSpec.ConfigValue<String> value = stringOption(builder, optionId, comment, def);
        options.get(options.size() - 1).setFilePatterns(patterns);
        return value;
    }

    /** 文字の設定で、詳細設定の画面に「参照」ボタン（フォルダを選ぶ）を付けるもの。空欄はいつもの場所。 */
    protected final ModConfigSpec.ConfigValue<String> folderOption(ModConfigSpec.Builder builder, String optionId,
                                                                   String comment) {
        ModConfigSpec.ConfigValue<String> value = stringOption(builder, optionId, comment, "");
        options.get(options.size() - 1).setFolder();
        return value;
    }

    /** 直前に作った大きさ（KB）の設定を、詳細設定の画面ではボタンで順に選べるようにする。 */
    protected final void presetOption(int... values) {
        options.get(options.size() - 1).setPresets(values);
    }

    /** イベントの登録など（必要なときだけ上書き）。 */
    public void register(IEventBus modBus) {
    }

    /** クライアントだけで動く処理の登録（ClientSetup から呼ばれる）。 */
    public void registerClient(IEventBus modBus) {
    }

    /** このバージョン・ローダーで使えるか（前提のmodがない版では false。番号をそろえるために機能は残す）。 */
    public boolean available() {
        return true;
    }

    public final boolean enabledByDefault() {
        return enabledByDefault;
    }

    /**
     * いまこの機能が動くか。ほかの人のサーバーに入っている間は、{@link #hostControlled()} の機能はホストの設定に合わせる。
     */
    public final boolean isEnabled() {
        if (blockedByServer()) {
            return false;
        }
        if (serverDecides() && HostSettings.onRemoteServer()) {
            if (!HostSettings.active()) {
                return false; // サーバーにこのMODがないので、サーバーが決められない → 動かさない
            }
            Boolean host = HostSettings.enabled(id);
            return host != null && host; // サーバーのMODが古くてこの機能を知らせてこないときも動かさない
        }
        if (hostControlled() && HostSettings.active()) {
            Boolean host = HostSettings.enabled(id);
            if (host != null) {
                return host;
            }
        }
        return isEnabledLocally();
    }

    /** 自分の設定ファイルでのオン/オフ（ホストの設定は見ない）。 */
    public final boolean isEnabledLocally() {
        return enabled != null && TweakConfig.SPEC.isLoaded() && enabled.get();
    }

    /**
     * サーバーで動く機能か（または、サーバーとクライアントで同じ設定でないとずれる機能か）。
     * true の機能は、ほかの人のサーバーに入っている間、ホストのオン/オフと詳細設定を使う。
     */
    public boolean hostControlled() {
        return false;
    }

    /**
     * 設定をサーバー（ホスト）だけが決める機能か。true なら、ほかの人のサーバーでは自分の設定は使わず、
     * そのサーバーにこのMODがなければ動かさない（設定画面でも変えられない）。
     */
    public boolean serverDecides() {
        return false;
    }

    /** ほかの人のサーバーに入っていて、いまホストの設定に合わせているか（設定画面で変えられないようにする）。 */
    public final boolean followingHost() {
        if (serverDecides() && hostControlled() && HostSettings.onRemoteServer()) {
            return true;
        }
        return hostControlled() && HostSettings.active() && HostSettings.enabled(id) != null;
    }

    /** 設定画面で変えられないときに出す説明の lang キー。 */
    public final String hostLockKey() {
        if (!HostSettings.active()) {
            return "minecrafttweak.config.server_missing";
        }
        return HostSettings.enabled(id) != null ? "minecrafttweak.config.host_controlled" : "minecrafttweak.config.server_old";
    }

    /** オフにしたときに、持っているもの（キャッシュなど）を捨てる処理。クライアントの準備のときに登録する。 */
    private Runnable onDisable;

    public final void onDisable(Runnable action) {
        this.onDisable = action;
    }

    public final void setEnabled(boolean value) {
        if (enabled == null || !TweakConfig.SPEC.isLoaded()) {
            return;
        }
        enabled.set(value);
        enabled.save();
        if (!value && onDisable != null) {
            onDisable.run();
        }
    }
}
