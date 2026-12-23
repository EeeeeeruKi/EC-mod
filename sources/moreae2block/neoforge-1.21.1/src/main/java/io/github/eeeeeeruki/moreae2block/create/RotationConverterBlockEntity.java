package io.github.eeeeeeruki.moreae2block.create;

import java.util.List;

import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;

import io.github.eeeeeeruki.moreae2block.MabConfig;
import io.github.eeeeeeruki.moreae2block.util.MatterAcceptor;
import io.github.eeeeeeruki.moreae2block.util.MatterInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 入れた物質を回転力に変える。貯蓄はしない。
 * 搬入はとぎれとぎれに来るので、直近の一定時間の平均量から応力を決める。
 */
public class RotationConverterBlockEntity extends GeneratingKineticBlockEntity
        implements MatterAcceptor, MenuProvider {
    public static final int MIN_RPM = 16;
    public static final int MAX_RPM = 256;
    private static final int UPDATE_INTERVAL = 5;

    private final MatterInput input = new MatterInput(this);

    /** 直近のtickごとの搬入量 */
    private long[] window = new long[0];
    private int windowIndex;
    private long windowSum;
    /** ワールドを読み込んだ直後に、平均がたまるまで前の応力を保つための残りtick */
    private int holdTicks;

    private int rpm = MIN_RPM;
    private boolean reversed;
    /** 今出している応力（SU）。0なら止まっている */
    private int suOutput;

    public RotationConverterBlockEntity(BlockPos pos, BlockState state) {
        super(CreateCompat.ROTATION_CONVERTER_BE.get(), pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    // ---- 物質の搬入 ----

    @Override
    public long acceptable(long requested) {
        ensureWindow();
        // 上限の応力にちょうど届く量まで受け取る
        double perSecond = MabConfig.MAX_SU.get() / MabConfig.SU_PER_ITEM.get();
        long limit = Math.max(UNIT, (long) Math.ceil(perSecond * UNIT * window.length / 20.0));
        return Mth.clamp(limit - windowSum, 0, Math.max(0, Math.min(requested, MAX_MILLI)));
    }

    @Override
    public void accept(long milli) {
        ensureWindow();
        window[windowIndex] += milli;
        windowSum += milli;
    }

    @Override
    public Component matterName() {
        return getBlockState().getBlock().getName();
    }

    public MatterInput input() {
        return input;
    }

    private void ensureWindow() {
        int length = MabConfig.AVERAGE_TICKS.get();
        if (window.length != length) {
            window = new long[length];
            windowIndex = 0;
            windowSum = 0;
        }
    }

    // ---- 回転 ----

    @Override
    public void initialize() {
        super.initialize();
        if (!hasSource() || getGeneratedSpeed() > getTheoreticalSpeed()) {
            updateGeneratedRotation();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) {
            return;
        }
        ensureWindow();
        if (holdTicks > 0) {
            holdTicks--;
        } else if (level.getGameTime() % UPDATE_INTERVAL == 0) {
            int next = (int) Math.min(MabConfig.MAX_SU.get(),
                    Math.round(milliPerSecond() / (double) UNIT * MabConfig.SU_PER_ITEM.get()));
            if (next != suOutput) {
                suOutput = next;
                updateGeneratedRotation();
                setChanged();
            } else {
                // 動力側が逆転した時（ギアシフトなど）に、画面の向きの表示も合わせる
                followDriver();
            }
        }
        // 一番古い分を捨てて、次のtickの置き場所にする
        windowIndex = (windowIndex + 1) % window.length;
        windowSum -= window[windowIndex];
        window[windowIndex] = 0;
    }

    @Override
    public float getGeneratedSpeed() {
        if (suOutput <= 0 || !(getBlockState().getBlock() instanceof RotationConverterBlock)) {
            return 0;
        }
        return convertToDirection(reversed ? -rpm : rpm, getBlockState().getValue(RotationConverterBlock.FACING));
    }

    @Override
    public float calculateAddedStressCapacity() {
        // Create の応力は「1RPMあたり × 回転数」なので、回転数を変えても合計は変わらない
        lastCapacityProvided = suOutput / (float) rpm;
        return lastCapacityProvided;
    }

    public void changeRpm(int delta) {
        setRotation(Mth.clamp(rpm + delta, MIN_RPM, MAX_RPM), reversed);
    }

    public void toggleReversed() {
        if (!hasOtherGenerator()) {
            setRotation(rpm, !reversed);
        }
    }

    @Override
    public void updateGeneratedRotation() {
        // 搬入が始まった時だけでなく、レンチで向きを変えてつなぎ直した時などもここを通る
        if (level != null && !level.isClientSide) {
            followDriver();
        }
        super.updateGeneratedRotation();
    }

    /**
     * Create では逆向きの動力どうしがつながると、ブロックが壊れて落ちる。
     * 止まっている間に別の動力で回されていた時は、壊れないように相手の向きに合わせる。
     */
    private void followDriver() {
        float own = getGeneratedSpeed();
        if (own != 0 && hasSource() && own * getTheoreticalSpeed() < 0) {
            reversed = !reversed;
            setChanged();
        }
    }

    /** 同じ回転のつながりの中に、ほかの動力があるか */
    private boolean hasOtherGenerator() {
        return hasSource() || hasNetwork()
                && getOrCreateNetwork().sources.keySet().stream().anyMatch(other -> other != this);
    }

    private void setRotation(int newRpm, boolean newReversed) {
        if (newRpm == rpm && newReversed == reversed) {
            return;
        }
        rpm = newRpm;
        reversed = newReversed;
        updateGeneratedRotation();
        setChanged();
    }

    // ---- GUI ----

    public int milliPerSecond() {
        return window.length == 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, windowSum * 20 / window.length);
    }

    public int stressOutput() {
        return suOutput;
    }

    public int rpm() {
        return rpm;
    }

    public boolean reversed() {
        return reversed;
    }

    @Override
    public Component getDisplayName() {
        return matterName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new RotationConverterMenu(id, inventory, this);
    }

    // ---- 保存 ----

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Rpm", rpm);
        tag.putBoolean("Reversed", reversed);
        tag.putInt("StressOutput", suOutput);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        rpm = tag.contains("Rpm") ? Mth.clamp(tag.getInt("Rpm"), MIN_RPM, MAX_RPM) : MIN_RPM;
        reversed = tag.getBoolean("Reversed");
        suOutput = Math.max(0, tag.getInt("StressOutput"));
        if (!clientPacket) {
            holdTicks = suOutput > 0 ? MabConfig.AVERAGE_TICKS.get() : 0;
        }
        super.read(tag, registries, clientPacket);
    }
}
