package com.lowdragmc.mbd2.api.recipe;

import com.lowdragmc.mbd2.api.pattern.BlockPattern;
import lombok.Getter;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Port of RecipeLogic's synchronous consumeInputsAfterWorking path, without fuel, async search or modifiers. */
public class RecipeLogic {
    public enum Status {
        IDLE, WORKING, WAITING, SUSPEND, NO_POWER, INCOMPLETE, NO_SOURCE, CONDITION
    }

    private final BiConsumer<Status, Status> statusChanged;
    private final Predicate<BlockPattern> formed;
    @Getter private Status status = Status.IDLE;
    @Getter @Nullable protected MBDRecipe lastRecipe;
    @Getter protected int progress;

    public RecipeLogic(BiConsumer<Status, Status> statusChanged) {
        this(statusChanged, pattern -> false);
    }

    public RecipeLogic(BiConsumer<Status, Status> statusChanged, Predicate<BlockPattern> formed) {
        this.statusChanged = statusChanged;
        this.formed = formed;
    }

    @Getter private int source;
    public static final int SOURCE_CAPACITY = 10000;

    public void addSource(int amount) {
        if (amount < 0 || amount > SOURCE_CAPACITY - source) throw new IllegalArgumentException("Bad source transfer");
        source += amount;
    }

    private void setStatus(Status status) {
        if (this.status != status) {
            statusChanged.accept(this.status, status);
            this.status = status;
        }
    }

    public float getProgressPercent() {
        return lastRecipe == null ? 0f : (float) progress / lastRecipe.duration();
    }

    private void setupRecipe(@Nullable MBDRecipe recipe) {
        lastRecipe = recipe;
        progress = 0;
    }

    public void endBatch() {
        setupRecipe(null);
        setStatus(Status.IDLE);
    }

    /** The holder provides a current match and preflights both private slots on the same server tick. */
    public void serverTick(@Nullable MBDRecipe recipe, boolean workingEnabled, boolean outputReady, Runnable finish) {
        serverTick(recipe, workingEnabled, outputReady, 0, finish);
    }

    public int serverTick(@Nullable MBDRecipe recipe, boolean workingEnabled, boolean outputReady, float speed, Runnable finish) {
        return serverTick(recipe, () -> workingEnabled, outputReady, speed, finish);
    }

    public int serverTick(@Nullable MBDRecipe recipe, BooleanSupplier workingEnabled, boolean outputReady, float speed, Runnable finish) {
        return step(recipe, workingEnabled, outputReady, speed, () -> {
            if (progress + 1 == recipe.duration()) finish.run();
            return true;
        });
    }

    public int step(@Nullable MBDRecipe recipe, BooleanSupplier workingEnabled, boolean outputReady, float speed, BooleanSupplier advance) {
        if (!Objects.equals(recipe, lastRecipe)) setupRecipe(recipe);
        if (recipe != null && recipe.structure() != null && !formed.test(recipe.structure())) {
            setStatus(Status.INCOMPLETE);
            return 0;
        }
        if (!workingEnabled.getAsBoolean()) {
            setStatus(Status.SUSPEND);
            return 0;
        }
        if (recipe == null) {
            setStatus(Status.IDLE);
            return 0;
        }
        if (!outputReady) {
            setStatus(Status.WAITING);
            return 0;
        }
        if (Math.abs(speed) < recipe.minRPM()) {
            setStatus(Status.NO_POWER);
            return 0;
        }
        int cost = recipe.sourcePerTick() + (progress == 0 ? recipe.sourceStart() : 0);
        if (source < cost) {
            setStatus(Status.NO_SOURCE);
            return 0;
        }
        if (!advance.getAsBoolean()) {
            setStatus(Status.CONDITION);
            return 0;
        }
        if (lastRecipe == null) return 0;
        source -= cost;
        setStatus(Status.WORKING);
        if (++progress >= recipe.duration()) {
            endBatch();
        }
        return recipe.torque();
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        if (source != 0) tag.putInt("source", source);
        tag.putString("status", status.name());
        tag.putInt("progress", progress);
        if (lastRecipe != null) tag.put("lastRecipe", lastRecipe.save());
        return tag;
    }

    public void load(CompoundTag tag) {
        setupRecipe(null);
        setStatus(Status.IDLE);
        source = Math.max(0, Math.min(SOURCE_CAPACITY, tag.getInt("source")));
        if (!tag.contains("status")) return;
        try {
            var restored = Status.valueOf(tag.getString("status"));
            if (restored == Status.IDLE) return;
            if (tag.contains("lastRecipe")) {
                var recipe = MBDRecipe.load(tag.getCompound("lastRecipe"));
                int saved = tag.getInt("progress");
                if (saved < 0 || saved >= recipe.duration()) return;
                lastRecipe = recipe;
                progress = saved;
            } else if (restored != Status.SUSPEND) return;
            setStatus(restored);
        } catch (IllegalArgumentException | net.minecraft.ResourceLocationException invalid) {
            // No inputs are charged until completion; an unreadable job can safely restart from zero.
            setupRecipe(null);
        }
    }
}
