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
