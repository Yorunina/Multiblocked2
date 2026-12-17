package com.lowdragmc.mbd2.common.machine;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.slot.ItemHandlerSlot;
import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.SupplierDataSource;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ProgressBar;
import com.lowdragmc.lowdraglib2.gui.ui.elements.inventory.InventorySlots;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.misc.ItemStackTransfer;
import com.lowdragmc.mbd2.api.capability.recipe.IO;
import com.lowdragmc.mbd2.api.recipe.MBDRecipe;
import com.lowdragmc.mbd2.api.recipe.RecipeLogic;
import com.lowdragmc.mbd2.common.block.MBDMachineBlock;
import com.lowdragmc.mbd2.common.blockentity.MachineBlockEntity;
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import com.lowdragmc.mbd2.common.machine.definition.config.MachineState;
import com.lowdragmc.mbd2.common.trait.item.ItemHandlerWrapper;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.fluids.capability.IFluidHandler;
import java.util.Locale;

public class MBDMachine {
    private static final int PROGRESS_SYNC_INTERVAL = 10;

    @Getter private final MBDMachineDefinition definition;
    @Getter private final BlockEntity machineHolder;
    @Getter private final RecipeLogic recipeLogic;
    final ItemStackTransfer input, output;
    final FluidTank tank;
    CompoundTag data = new CompoundTag();
    private UUID owner;
    @Getter private int powerLevel;

    public void setOwner(UUID id) {
        owner = id;
        markChangedAndSync();
    }

    @Nullable public ServerPlayer getOwner() {
        var level = machineHolder.getLevel();
        return owner == null || level == null || level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(owner);
    }

    void setPowerLevel(int value) {
        if (powerLevel == value || !definition.signal()) return;
        powerLevel = value;
        var level = machineHolder.getLevel();
        if (level != null) level.updateNeighborsAt(machineHolder.getBlockPos(), machineHolder.getBlockState().getBlock());
    }

    private String machineState;
    private BlockPos sourceFrom;

    public void bindSource(@Nullable BlockPos from) {
        sourceFrom = from;
        markChangedAndSync();
    }

    public MBDMachine(BlockEntity machineHolder, MBDMachineDefinition definition) {
        this.machineHolder = machineHolder;
        this.definition = definition;
        machineState = definition.stateMachine().getRootState().name();
        recipeLogic = new RecipeLogic(this::notifyRecipeStatusChanged, pattern -> pattern.matches(
                machineHolder.getBlockPos(), machineHolder.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING),
                this::loadedBlock));
        input = new ItemStackTransfer(definition.inputs().size()) {
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                if (!definition.namedSlots()) return super.isItemValid(slot, stack);
                var filter = definition.filters().get(definition.inputs().get(slot));
                return filter == null || filter.test(stack);
            }
        };
        output = new ItemStackTransfer(definition.outputs().size());
        tank = definition.tankCapacity() == 0 ? null : new FluidTank(definition.tankCapacity()) {
            @Override protected void onContentsChanged() { markChangedAndSync(); }
        };
        if (!definition.namedSlots()) input.setFilter(stack -> recipes().stream().anyMatch(recipe -> recipe.accepts(stack)));
        input.setOnContentsChanged(this::markChangedAndSync);
        output.setOnContentsChanged(this::markChangedAndSync);
        createHandlers();
    }

    private MachinePorts ports;
    private LazyOptional<IItemHandler> inputHandler;
    private LazyOptional<IItemHandler> outputHandler;

    private LazyOptional<IFluidHandler> fluidHandler;
    public LazyOptional<IFluidHandler> fluidCapability() { return fluidHandler; }

    public void createHandlers() {
        fluidHandler = tank == null ? LazyOptional.empty() : LazyOptional.of(() -> tank);
        if (definition.panel() != null && definition.panel().configurable()) {
            if (ports == null) ports = new MachinePorts(this);
            ports.createHandlers();
        }
        inputHandler = LazyOptional.of(() -> handler(IO.IN));
        outputHandler = LazyOptional.of(() -> handler(IO.OUT));
    }

    public void invalidateHandlers() {
        if (tank != null) fluidHandler.invalidate();
        if (ports != null) ports.invalidate();
        inputHandler.invalidate();
        outputHandler.invalidate();
    }

    public LazyOptional<IItemHandler> itemCapability(Direction side) {
        if (ports != null && side != null) return ports.handler(side);
        return MachineBlockEntity.ioForSide(side) == IO.OUT ? outputHandler : inputHandler;
    }

    void togglePort(int slot, int bit) {
        ports.toggle(slot, bit);
        markChangedAndSync();
    }

    boolean enabledPort(int slot, int bit) { return ports.enabled(slot, bit); }

    private void markChangedAndSync() {
        machineHolder.setChanged();
        var level = machineHolder.getLevel();
        if (level == null || level.isClientSide || machineHolder.isRemoved()) return;
        var state = machineHolder.getBlockState();
        level.sendBlockUpdated(machineHolder.getBlockPos(), state, state, Block.UPDATE_CLIENTS);
    }

    public IItemHandler handler(IO io) {
        return new ItemHandlerWrapper(io == IO.OUT ? output : input, io, false);
    }

    ItemHandlerSlot menuSlot(IO io, int slot) {
        return new ItemHandlerSlot(io == IO.OUT ? output : input, slot) {
            @Override
            public int getMaxStackSize(ItemStack stack) {
                // LDLib2 otherwise clears and restores the live slot just to query its limit.
                return Math.min(getMaxStackSize(), stack.getMaxStackSize());
            }
        }.setCanPlace(stack -> io == IO.IN);
    }

    public ModularUI createUI(BlockUIMenuType.BlockUIHolder holder) {
        if (definition.panel() != null) return definition.panel().create(this, holder);
        var title = new Label().setText(holder.getDisplayName());
        var status = new Label().bindDataSource(SupplierDataSource.of(() ->
                Component.translatable("mbd2.machine.status." + recipeLogic.getStatus().name().toLowerCase(Locale.ROOT))));
        title.textStyle(style -> style.textColor(0xff404040).textShadow(false));
        status.textStyle(style -> style.textColor(0xff404040).textShadow(false).textAlignHorizontal(Horizontal.RIGHT));
        var header = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW).gapAll(2));
        header.addChildren(title.layout(layout -> layout.flex(1)), status.layout(layout -> layout.flex(1)));

        var progress = new ProgressBar().bindDataSource(SupplierDataSource.of(recipeLogic::getProgressPercent));
        progress.label.bindDataSource(SupplierDataSource.of(() -> {
            var recipe = recipeLogic.getLastRecipe();
            return recipe == null ? Component.empty() : Component.literal(recipeLogic.getProgress() + " / " + recipe.duration());
        }));
        var row = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER).justifyContent(AlignContent.CENTER).gapAll(6));
        boolean compact = input.getSlots() == 1 && output.getSlots() == 1;
        if (compact) {
            progress.layout(layout -> layout.width(104).height(18));
            row.addChildren(new ItemSlot(menuSlot(IO.IN, 0)), progress, new ItemSlot(menuSlot(IO.OUT, 0)));
        } else {
            progress.layout(layout -> layout.width(156).height(16));
            row.addChildren(progress);
        }
        var panel = new UIElement().addClass("panel_bg").layout(layout -> layout.paddingAll(7).gapAll(6));
        panel.addChildren(header);
        if (!compact) addRows(panel, IO.IN, input.getSlots());
        panel.addChildren(row);
        if (!compact) addRows(panel, IO.OUT, output.getSlots());
        if (tank != null) panel.addChildren(new Label().bindDataSource(SupplierDataSource.of(() ->
                Component.translatable("mbd2.tank.stored", tank.getFluidAmount(), tank.getCapacity()))));
        if (definition.source()) {
            panel.addChildren(new Label().bindDataSource(SupplierDataSource.of(() ->
                    Component.translatable("mbd2.source.stored", recipeLogic.getSource(), RecipeLogic.SOURCE_CAPACITY))));
        }
        panel.addChildren(new InventorySlots());
        return new ModularUI(UI.of(panel, StylesheetManager.MC), holder.player);
    }

    private void addRows(UIElement panel, IO io, int size) {
        for (int offset = 0; offset < size; offset += 9) {
            var row = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW).justifyContent(AlignContent.CENTER));
            for (int slot = offset; slot < Math.min(size, offset + 9); slot++) row.addChildren(new ItemSlot(menuSlot(io, slot)));
            panel.addChildren(row);
        }
    }

    private List<MBDRecipe> recipes() {
        var level = machineHolder.getLevel();
        if (level == null || !definition.recipeLogicSettings().enable()) return List.of();
        return level.getRecipeManager().getAllRecipesFor(definition.recipeType());
    }

    public void notifyRecipeStatusChanged(RecipeLogic.Status oldStatus, RecipeLogic.Status newStatus) {
        machineState = switch (newStatus) {
            case WORKING -> definition.getState("working").name();
            case IDLE -> definition.stateMachine().getRootState().name();
            case WAITING -> definition.getState("waiting").name();
            case CONDITION, INCOMPLETE, NO_POWER, NO_SOURCE, SUSPEND -> definition.getState("suspend").name();
        };
    }

    @Nullable
    private ResourceLocation loadedBlock(BlockPos pos) {
        var chunk = machineHolder.getLevel().getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return chunk == null ? null : ForgeRegistries.BLOCKS.getKey(chunk.getBlockState(pos).getBlock());
    }

    public int serverTick(float speed) {
        if (ports != null) ports.transfer();
        int torque = 0;
        int received = 0;
        if (sourceFrom != null) {
            received = com.lowdragmc.mbd2.integration.ars.SourceMachine.pull(machineHolder, sourceFrom, recipeLogic.getSource());
            if (received > 0) recipeLogic.addSource(received);
        }
        var level = machineHolder.getLevel();
        var pos = machineHolder.getBlockPos();
        var before = recipeLogic.getStatus();
        if (received > 0 || definition.namedSlots() || !input.getStackInSlot(0).isEmpty() || before != RecipeLogic.Status.IDLE) {
            int previous = recipeLogic.getProgress();
            var last = recipeLogic.getLastRecipe();
            torque = process(recipes(), () -> !level.hasNeighborSignal(pos), speed);
            int progress = recipeLogic.getProgress();
            boolean jobChanged = before != recipeLogic.getStatus() || last != recipeLogic.getLastRecipe() || settled;
            if (jobChanged || (received > 0 && previous == progress) || (previous != progress && progress % PROGRESS_SYNC_INTERVAL == 0)) markChangedAndSync();
            else if (previous != progress) machineHolder.setChanged();
        }
        var state = machineHolder.getBlockState();
        boolean lit = torque > 0 || getMachineState().name().equals("working");
        if (state.getValue(MBDMachineBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(MBDMachineBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
        return torque;
    }

    private boolean settled;

    private boolean matches(MBDRecipe recipe) {
        for (var port : recipe.inputs()) if (!port.matches(input.getStackInSlot(port.slot()))) return false;
        return true;
    }

    private MBDRecipe select(List<MBDRecipe> recipes) {
        var running = recipeLogic.getLastRecipe();
        if (running != null && running.torque() == 0 && recipeLogic.getProgress() > 0 && recipes.contains(running) && matches(running)) return running;
        MBDRecipe selected = null;
        for (var r : recipes) {
            if ((selected != null && r.priority() <= selected.priority()) || !matches(r)) continue;
            if (!r.scripted() || WorkHooks.run(r.id(), "check", new MachineWork(this, r, 0))) selected = r;
        }
        return selected;
    }

    int process(List<MBDRecipe> recipes, BooleanSupplier enabled, float speed) {
        settled = false;
        var recipe = select(recipes);
        boolean ready = recipe != null && recipe.outputs().stream().allMatch(p -> output.insertItem(p.slot(), p.stack(), true).isEmpty());
        int torque = recipeLogic.step(recipe, enabled, ready, speed, () -> {
            int progress = recipeLogic.getProgress();
            boolean last = progress + 1 == recipe.duration();
            if (recipe.scripted() && recipe.torque() == 0 && progress > 0 && !WorkHooks.run(recipe.id(), "check", new MachineWork(this, recipe, progress))) return false;
            if (!last && !WorkHooks.has(recipe.id(), "tick") && (progress > 0 || !WorkHooks.has(recipe.id(), "start"))) return true;
            if (!new MachineWork(this, recipe, progress).advance()) return false;
            settled = last;
            return true;
        });
        if (recipeLogic.getStatus() != RecipeLogic.Status.WORKING) setPowerLevel(0);
        return torque;
    }

    private void writeItems(CompoundTag tag, List<String> names, ItemStackTransfer storage) {
        for (int i = 0; i < names.size(); i++) tag.put(names.get(i), storage.getStackInSlot(i).save(new CompoundTag()));
    }

    private void readItems(CompoundTag tag, List<String> names, ItemStackTransfer storage) {
        for (int i = 0; i < names.size(); i++) storage.setStackInSlot(i, ItemStack.of(tag.getCompound(names.get(i))), false);
    }

    public void save(CompoundTag tag) {
        var slots = definition.namedSlots() ? new CompoundTag() : tag;
        writeItems(slots, definition.inputs(), input);
        writeItems(slots, definition.outputs(), output);
        if (definition.namedSlots()) tag.put("slots", slots);
        if (ports != null) ports.save(tag);
        if (owner != null) tag.putUUID("owner", owner);
        if (!data.isEmpty()) tag.put("workData", data.copy());
        if (tank != null) tag.put("tank", tank.writeToNBT(new CompoundTag()));
        if (definition.signal()) tag.putInt("power", powerLevel);
        if (sourceFrom != null) tag.putLong("sourceFrom", sourceFrom.asLong());
        tag.put("recipeLogic", recipeLogic.save());
        tag.putString("machineState", machineState);
    }

    public void load(CompoundTag tag) {
        var slots = definition.namedSlots() ? tag.getCompound("slots") : tag;
        readItems(slots, definition.inputs(), input);
        readItems(slots, definition.outputs(), output);
        if (ports != null) ports.load(tag);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        data = tag.getCompound("workData").copy();
        if (tank != null) tank.readFromNBT(tag.getCompound("tank"));
        powerLevel = tag.getInt("power");
        sourceFrom = definition.source() && tag.contains("sourceFrom") ? BlockPos.of(tag.getLong("sourceFrom")) : null;
        recipeLogic.load(tag.getCompound("recipeLogic"));
    }

    public void onMachineRemoved() {
        var level = machineHolder.getLevel();
        var pos = machineHolder.getBlockPos();
        var contents = new java.util.ArrayList<ItemStack>();
        for (var storage : List.of(input, output)) {
            for (int i = 0; i < storage.getSlots(); i++) {
                contents.add(storage.getStackInSlot(i));
                storage.setStackInSlot(i, ItemStack.EMPTY, false);
            }
        }
        for (var stack : contents) {
            if (!stack.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack);
        }
    }

    public MachineState getMachineState() {
        return definition.getState(machineState);
    }
}
