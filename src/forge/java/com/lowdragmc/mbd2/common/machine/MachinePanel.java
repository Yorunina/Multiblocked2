package com.lowdragmc.mbd2.common.machine;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.sync.SyncValue;
import com.lowdragmc.lowdraglib2.gui.texture.DynamicTexture;
import com.lowdragmc.lowdraglib2.gui.texture.FluidStackTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.inventory.InventorySlots;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.mbd2.api.capability.recipe.IO;
import com.lowdragmc.mbd2.api.recipe.RecipeLogic;
import dev.vfyjxf.taffy.style.TaffyPosition;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class MachinePanel {
    private record Point(int x, int y) {}
    private record Meter(String id, int x, int y, int w, int h, String image, String direction, int max) {}
    private final int width, height, invX, invY;
    private final String folder, slotTexture;
    private final Map<String, Point> slots = new HashMap<>();
    private final List<Meter> meters = new ArrayList<>();
    private Meter status, tank;
    private Point config;

    public MachinePanel(int width, int height, String folder, int invX, int invY, String slotTexture) {
        this.width = width;
        this.height = height;
        this.folder = folder;
        this.invX = invX;
        this.invY = invY;
        this.slotTexture = slotTexture;
    }

    public MachinePanel slot(String name, int x, int y) {
        if (slots.put(name, new Point(x, y)) != null) throw new IllegalArgumentException("Duplicate slot: " + name);
        return this;
    }

    public MachinePanel meter(String id, int x, int y, int w, int h, String image, String direction, int max) {
        if (max <= 0 || !List.of("top", "bottom", "right").contains(direction)) throw new IllegalArgumentException(id);
        meters.add(new Meter(id, x, y, w, h, image, direction, max));
        return this;
    }

    public MachinePanel status(int x, int y, int w, int h, String error) {
        status = new Meter("status", x, y, w, h, error, "", 0);
        return this;
    }

    public MachinePanel tank(String id, int x, int y, int w, int h) {
        tank = new Meter(id, x, y, w, h, "fluid_bar.png", "top", 0);
        return this;
    }

    public MachinePanel config(int x, int y) {
        config = new Point(x, y);
        return this;
    }

    boolean configurable() { return config != null; }

    public void validate(List<String> inputs, List<String> outputs) {
        if (slots.size() != inputs.size() + outputs.size() || !slots.keySet().containsAll(inputs) || !slots.keySet().containsAll(outputs)) {
            throw new IllegalArgumentException("Panel slots do not match registered slots: " + slots.keySet());
        }
        if (configurable() && slots.size() > 4) throw new IllegalArgumentException("Port editor supports up to four slots");
    }

    private static UIElement at(UIElement node, int x, int y, int w, int h) {
        return node.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).left(x).top(y).width(w).height(h));
    }

    private UIElement image(String file) {
        return new UIElement().style(s -> s.background(SpriteTexture.of(folder + file)));
    }

    private static <T> void bind(UIElement node, String id, Class<T> type, Supplier<T> provider, Consumer<T> update) {
        T initial = provider.get();
        var sync = new SyncValue<>(id, type, initial);
        sync.setValueProvider(provider);
        sync.addListener(update);
        node.addSyncValue(sync);
        update.accept(initial);
    }

    ModularUI create(MBDMachine machine, BlockUIMenuType.BlockUIHolder holder) {
        var root = image("background.png").layout(l -> l.width(width).height(height)).setOverflowVisible(true);
        var logic = machine.getRecipeLogic();
        if (status != null) {
            var icon = at(new UIElement(), status.x, status.y, status.w, status.h).setId("status");
            bind(icon, "status", String.class, () -> logic.getStatus().name(), value -> {
                String file = switch (value) {
                    case "WORKING" -> "runing_icon.png";
                    case "IDLE" -> "idle_icon.png";
                    default -> status.image;
                };
                icon.getStyle().background(SpriteTexture.of(folder + file)).tooltips(state(value));
            });
            root.addChild(icon);
        }
        for (var meter : meters) root.addChild(gauge(machine, meter));
        if (tank != null) root.addChild(fluid(machine));
        var def = machine.getDefinition();
        addSlots(root, machine, IO.IN, def.inputs());
        addSlots(root, machine, IO.OUT, def.outputs());
        var inventory = new InventorySlots().apply(slot -> slot.getStyle().background(IGuiTexture.EMPTY));
        inventory.hotbar.getLayout().marginTop(4);
        inventory.getStyle().background(SpriteTexture.of(folder + "player_inventory.png"));
        root.addChild(at(inventory, invX, invY, 162, 76));
        if (configurable()) addConfig(root, inventory, machine, holder);
        return new ModularUI(UI.of(root, StylesheetManager.MC), holder.player);
    }

    private void addSlots(UIElement root, MBDMachine machine, IO io, List<String> names) {
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            var pos = slots.get(name);
            var slot = new ItemSlot(machine.menuSlot(io, i));
            slot.getLayout().paddingAll(0);
            slot.getStyle().background(SpriteTexture.of(slotTexture));
            root.addChild(at(slot, pos.x, pos.y, 16, 16).setId(name));
        }
    }

    private static Component state(String status) {
        return Component.translatable("mbd2.machine.status." + status.toLowerCase(Locale.ROOT));
    }

    private UIElement gauge(MBDMachine machine, Meter m) {
        var node = at(image(m.image + "_empty.png"), m.x, m.y, m.w, m.h).setId(m.id);
        var clip = new UIElement().setOverflowVisible(false).setAllowHitTest(false);
        var fill = image(m.image + "_full.png").setAllowHitTest(false);
        clip.addChild(fill);
        node.addChild(clip);
        var logic = machine.getRecipeLogic();
        boolean progress = m.id.equals("progress");
        bind(node, m.id, Double.class, () -> {
            if (!progress) return machine.data.getDouble(m.id);
            var recipe = logic.getLastRecipe();
            return recipe == null ? 0d : (double) logic.getProgress() / recipe.duration();
        }, value -> {
            double fraction = Math.max(0, Math.min(1, value / m.max));
            int w = m.direction.equals("right") ? (int) (m.w * fraction) : m.w;
            int h = m.direction.equals("right") ? m.h : (int) (m.h * fraction);
            int y = m.direction.equals("top") ? m.h - h : 0;
            at(clip, 0, y, w, h).setVisible(w > 0 && h > 0);
            at(fill, 0, -y, m.w, m.h);
            if (!progress) node.getStyle().tooltips(Component.literal(value + " / " + m.max));
        });
        if (progress) node.addEventListener(UIEvents.TICK, e -> {
            if (!node.isHover()) return;
            var recipe = logic.getLastRecipe();
            var text = state(logic.getStatus().name()).copy();
            if (recipe != null) text.append("  " + logic.getProgress() + " / " + recipe.duration());
            if (machine.getDefinition().source()) text.append("  ").append(Component.translatable("mbd2.source.stored", logic.getSource(), RecipeLogic.SOURCE_CAPACITY));
            node.getStyle().tooltips(text);
        });
        return node;
    }

    private UIElement fluid(MBDMachine machine) {
        var frame = at(image(tank.image), tank.x, tank.y, tank.w, tank.h).setId(tank.id);
        var fluid = new UIElement().setAllowHitTest(false);
        frame.addChild(fluid);
        var storage = machine.tank;
        bind(frame, tank.id, net.minecraftforge.fluids.FluidStack.class, () -> storage.getFluid().copy(), stack -> {
            int h = (int) ((long) stack.getAmount() * (tank.h - 2) / storage.getCapacity());
            at(fluid, 1, tank.h - 1 - h, tank.w - 2, h).setVisible(h > 0);
            if (!stack.isEmpty()) fluid.getStyle().background(new FluidStackTexture(stack));
            var amount = Component.translatable("mbd2.tank.stored", stack.getAmount(), storage.getCapacity());
            if (stack.isEmpty()) frame.getStyle().tooltips(amount);
            else frame.getStyle().tooltips(stack.getDisplayName(), amount);
        });
        return frame;
    }

    private void addConfig(UIElement root, InventorySlots inventory, MBDMachine machine, BlockUIMenuType.BlockUIHolder holder) {
        var icon = at(new UIElement(), config.x, config.y, 20, 20).setId("config");
        var normal = SpriteTexture.of(folder + "config.png");
        var hovered = SpriteTexture.of(folder + "config_hovered.png");
        icon.getStyle().background(DynamicTexture.of(() -> icon.isHover() ? hovered : normal)).tooltips(Component.translatable("mbd2.ports"));
        var editor = at(new UIElement().addClass("panel_bg"), invX, invY, 162, 76).setId("ports").setVisible(false);
        editor.getLayout().paddingAll(0);
        icon.addEventListener(UIEvents.CLICK, e -> {
            boolean open = !editor.isVisible();
            editor.setVisible(open);
            inventory.setVisible(!open).setActive(!open);
        });
        var names = new ArrayList<>(machine.getDefinition().inputs());
        names.addAll(machine.getDefinition().outputs());
        for (int i = 0; i < names.size(); i++) {
            int slot = i;
            boolean in = i < machine.input.getSlots();
            var label = new Label().setText(Component.literal(in ? "I" + (i + 1) : "O" + (i + 1 - machine.input.getSlots())));
            label.textStyle(t -> t.textColor(0xff404040).textShadow(false));
            editor.addChild(at(label, 4, 6 + i * 18, 16, 10));
            for (int j = 0; j <= MachinePorts.AUTO; j++) {
                int bit = j;
                var button = new Button();
                at(button, 20 + j * 20, 2 + i * 18, 19, 17).setId(names.get(i) + "_" + j);
                button.getLayout().paddingAll(0);
                button.getStyle().tooltips(Component.literal(names.get(i) + " · ").append(Component.translatable("mbd2.port." + bit)));
                button.setOnServerClick(e -> {
                    if (holder.isStillValid(holder.player)) machine.togglePort(slot, bit);
                });
                bind(button, "enabled", Boolean.class, () -> machine.enabledPort(slot, bit), enabled ->
                        button.setText(Component.translatable("mbd2.port." + bit).withStyle(enabled ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.DARK_GRAY)));
                editor.addChild(button);
            }
        }
        root.addChildren(icon, editor);
    }
}
