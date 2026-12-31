package com.github.yimeng261.maidspell.api;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 法术书提供者抽象类
 * 用于支持不同模组的法术书系统
 *
 * <p>法术数据按女仆惰性建档。{@code SpellBookManager} 只对 {@link #hasData} 为 true 的提供者调用
 * {@link #castSpell}、{@link #processContinuousCasting}、{@link #updateCooldown}、{@link #refundCooldowns}，
 * 以及清除失效目标时的 {@link #setTarget}；这些方法本身都不建档。默认由 {@link #handleItemStack}
 * 放入法术书时建档，不靠法术书物品施法的提供者（例如只带法杖、靠饰品或其他物品施法）
 * 必须在合适的时机自己调用 {@link #getData} 建档（可在 {@link #handleItemStack} 的重写里调用），
 * 否则管理器会跳过它们。
 *
 * @param <T> 对应的法术数据类型，必须继承自 IMaidSpellData
 * @param <S> 对应的法术类型（不是法术物品类）
 */
public abstract class ISpellBookProvider<T extends IMaidSpellData, S> {

    /**
     * 数据工厂方法，用于获取或创建指定女仆的法术数据
     */
    protected final Function<UUID, T> dataFactory;

    /**
     * 只查询不创建的数据获取方法，供卸载与死亡清理使用
     */
    private final Function<UUID, T> dataLookup;
    private final Consumer<UUID> dataRemover;
    private final Runnable dataClearer;

    /**
     * 法术类的Class对象，用于类型识别
     */
    protected final Class<S> spellClass;

    /**
     * 构造函数
     * @param dataFactory 数据工厂方法，根据女仆UUID获取或创建对应的法术数据
     * @param spellClass 法术类的Class对象
     */
    protected ISpellBookProvider(Function<UUID, T> dataFactory,
                                 Function<UUID, T> dataLookup,
                                 Consumer<UUID> dataRemover,
                                 Runnable dataClearer,
                                 Class<S> spellClass) {
        this.dataFactory = dataFactory;
        this.dataLookup = dataLookup;
        this.dataRemover = dataRemover;
        this.dataClearer = dataClearer;
        this.spellClass = spellClass;
    }

    /**
     * 从所有可用的法术书中收集法术
     * @param maid 女仆实体
     * @return 收集到的法术列表
     */
    protected List<S> collectSpellFromAvailableSpellBooks(EntityMaid maid){
        List<S> spells = new ArrayList<>();
        T data = getExistingData(maid);
        if (data == null) {
            return spells;
        }
        for(ItemStack spellBook : data.getSpellBooks()){
            spells.addAll(collectSpellFromSingleSpellBook(spellBook,maid));
        }
        return spells;
    }

    /**
     * 从单个法术书中收集法术
     * @param spellBook 法术书物品
     * @param maid 女仆
     * @return 该法术书中的所有法术
     */
    protected abstract List<S> collectSpellFromSingleSpellBook(ItemStack spellBook, EntityMaid maid);

    /**
     * 获取指定女仆的法术数据，数据不存在时创建（即建档），但不会触发 {@link #onDataCreated}；
     * 只查询不创建用 {@link #getExistingData}
     * @param maid 女仆实体
     * @return 对应的法术数据，如果女仆为null则返回null
     */
    protected T getData(EntityMaid maid) {
        if (maid == null) {
            return null;
        }
        return dataFactory.apply(maid.getUUID());
    }

    /**
     * 只查询已有的法术数据，不建档；未建档时返回 null
     */
    protected T getExistingData(EntityMaid maid) {
        return maid == null ? null : getExistingData(maid.getUUID());
    }

    protected T getExistingData(UUID maidId) {
        return maidId == null ? null : dataLookup.apply(maidId);
    }

    public boolean hasData(UUID maidId) {
        return getExistingData(maidId) != null;
    }

    /**
     * 供子类绑定第三方运行时状态。只在服务端由 {@link #handleItemStack} 放入 {@link #isSpellBook} 为真的物品、
     * 且该女仆此前没有数据时调用，调用时机在 {@code addSpellBook} 之前；
     * 子类直接调用 {@link #getData} 或 {@link #applySpellCooldown} 建档时不会触发
     */
    protected void onDataCreated(EntityMaid maid, T data) {
    }

    /**
     * 女仆实体加载时调用，供需要绑定第三方运行时状态的提供者重写
     */
    public void onMaidJoin(EntityMaid maid) {
    }

    /**
     * 停止提供者的运行时工作（不创建数据），并始终清除共享的实体引用
     */
    public final void releaseRuntimeReferences(EntityMaid maid) {
        T data = getExistingData(maid);
        try {
            releaseProviderRuntimeReferences(maid, data);
        } finally {
            if (data != null) {
                data.releaseRuntimeReferences();
            }
        }
    }

    protected void releaseProviderRuntimeReferences(EntityMaid maid, T data) {
        if (data != null && data.isCasting()) {
            stopCasting(maid);
        }
    }

    public void removeData(UUID maidId) {
        dataRemover.accept(maidId);
    }

    public void clearAllData() {
        dataClearer.run();
    }

    /**
     * 处理物品堆栈，用于初始化或更新法术书
     */
    public void handleItemStack(EntityMaid maid, ItemStack spellBook, boolean isAddOperation) {
        if(maid.level().isClientSide){
            return;
        }
        if(isAddOperation) {
            if (isSpellBook(spellBook)) {
                boolean created = getExistingData(maid) == null;
                T data = getData(maid);
                if (data != null) {
                    if (created) {
                        onDataCreated(maid, data);
                    }
                    data.addSpellBook(spellBook, maid);
                }
            }
        }else{
            T data = getExistingData(maid);
            if (data != null) {
                data.removeSpellBook(spellBook);
            }
        }

    }

    /**
     * 清除女仆的法术物品数据
     */
    public void clearSpellItems(EntityMaid maid) {
        T data = getExistingData(maid);
        if (data == null) {
            return;
        }
        data.clearSpellBooks();
        stopCasting(maid);
    }

    /**
     * 检查物品是否为该模组的法术书
     */
    public abstract boolean isSpellBook(ItemStack itemStack);

    /**
     * 执行法术施放。本方法不会建档
     */
    public void castSpell(EntityMaid entityMaid){
        T spellData = getExistingData(entityMaid);
        if(spellData == null || spellData.getSpellBooks().isEmpty() || spellData.isCasting()){
            return;
        }
        initiateCasting(entityMaid);
    }

    /**
     * 更新法术冷却：每次一 tick。本方法不会建档
     */
    public void updateCooldown(EntityMaid maid){
        T data = getExistingData(maid);
        if (data != null) {
            data.updateCooldowns();
        }
    }

    /**
     * 写入法术冷却，{@code baseTicks} 之上再叠加全局冷却倍率与饰品修正；数据不存在时会建档
     */
    public void applySpellCooldown(EntityMaid maid, String spellId, int baseTicks) {
        T data = getData(maid);
        if (data != null) {
            data.setSpellCooldown(spellId, baseTicks, maid);
        }
    }

    /**
     * 剩余冷却 tick，不在冷却中为 0；不为女仆创建数据
     */
    public int getSpellCooldownRemaining(EntityMaid maid, String spellId) {
        T data = getExistingData(maid);
        return data == null ? 0 : Math.max(0, data.getSpellCooldown(spellId));
    }

    /**
     * 按比例返还冷却
     */
    public void refundCooldowns(EntityMaid maid, double refundRatio) {
        T data = getExistingData(maid);
        if (data != null) {
            data.refundCooldowns(refundRatio);
        }
    }

    /**
     * 设置当前目标。本方法不会建档，未建档时目标被忽略
     */
    public void setTarget(EntityMaid maid, LivingEntity target) {
        T data = getExistingData(maid);
        if (data != null) {
            data.setTarget(target);
        }
    }

    /**
     * 获取当前目标
     */
    public LivingEntity getTarget(EntityMaid maid) {
        T data = getExistingData(maid);
        return data != null ? data.getTarget() : null;
    }

    /**
     * 目标失效时是否应立即停止施法；持续型特殊法术可覆写为 false。
     */
    public boolean shouldStopWhenTargetInvalid(EntityMaid maid) {
        return true;
    }


    /**
     * 是否占用施法槽：占槽的 provider 同一时刻只有一个在施法（见 {@code SpellBookManager#castSpell}）。
     * 与普攻并行、不影响朝向和动画的（如拔刀剑）返回 false
     */
    public boolean occupiesCastingSlot() {
        return true;
    }

    /**
     * 该模组的女仆施法动画是否由 provider 一方自行驱动；为 true 时本模组对应的施法动画对女仆让出。客户端也会调用
     */
    public boolean drivesOwnCastingAnimation() {
        return false;
    }

    /**
     * 本轮是否持有施法优先权（例如已选好法术、尚未起手）；为 true 时其余未持有优先权的占槽 provider 让出。
     * 持有优先权的 provider 之间只对正在施法的一方让出，先起手的占槽。默认不持有
     */
    public boolean holdsCastPriority(EntityMaid maid) {
        return false;
    }

    /**
     * 检查是否正在施法
     */
    public boolean isCasting(EntityMaid maid) {
        T data = getExistingData(maid);
        return data != null && data.isCasting();
    }

    /**
     * 精确对准目标：法术/弹幕通常直接读取 shooter 的朝向向量，普通的 lookAt 记忆不够即时，
     * 这里把女仆的 yaw/pitch（含上一 tick 的 O 值）一次性同步到指向目标。各 Provider 共用。
     */
    protected void updatePreciseOrientation(EntityMaid maid, LivingEntity target) {
        if (target == null) return;
        double dx = target.getX() - maid.getX();
        double dy = target.getEyeY() - maid.getEyeY();
        double dz = target.getZ() - maid.getZ();
        double horizontalDistance = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
        float pitch = (float) (-(Math.atan2(dy, horizontalDistance) * 180.0 / Math.PI));
        maid.setYRot(yaw);
        maid.setXRot(pitch);
        maid.setYHeadRot(yaw);
        maid.yBodyRot = yaw;
        maid.yRotO = yaw;
        maid.xRotO = pitch;
        maid.yHeadRotO = yaw;
        maid.yBodyRotO = yaw;
    }

    /**
     * 开始施法
     */
    protected abstract void initiateCasting(EntityMaid maid);

    /**
     * 处理持续性施法的tick
     */
    public abstract void processContinuousCasting(EntityMaid maid);

    /**
     * 停止当前施法
     */
    public abstract void stopCasting(EntityMaid maid);


}
