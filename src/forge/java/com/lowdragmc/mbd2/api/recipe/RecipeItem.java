package com.lowdragmc.mbd2.api.recipe;

import com.google.gson.JsonElement;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

public record RecipeItem(ResourceLocation item, int count, int slot, boolean consume, boolean tag, CompoundTag nbt, boolean anyNbt) {
    public RecipeItem(ResourceLocation id, int count) { this(id, count, 0, true, false, null, false); }

    public RecipeItem {
        if (slot < 0 || count < 1 || count > 64) throw new IllegalArgumentException("Invalid item entry " + item);
    }

    public boolean accepts(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (tag ? !stack.is(TagKey.create(Registries.ITEM, item)) : !item.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) return false;
        return nbt != null ? NbtUtils.compareNbt(nbt, stack.getTag(), true) : anyNbt || !stack.hasTag();
    }

    public boolean matches(ItemStack stack) { return stack.getCount() >= count && accepts(stack); }

    public ItemStack stack() {
        var stack = new ItemStack(ForgeRegistries.ITEMS.getValue(item), count);
        if (nbt != null) stack.setTag(nbt.copy());
        return stack;
    }

    static List<RecipeItem> parse(JsonElement element) {
        if (element == null) return List.of();
        var items = new ArrayList<RecipeItem>();
        Iterable<JsonElement> entries = element.isJsonArray() ? element.getAsJsonArray() : List.of(element);
        for (var entry : entries) {
            var e = entry.getAsJsonObject();
            var slot = GsonHelper.getAsInt(e, "slot", items.size());
            if (items.stream().anyMatch(p -> p.slot == slot)) throw new IllegalArgumentException("Duplicate slot " + slot);
            try {
                items.add(new RecipeItem(ResourceLocation.parse(GsonHelper.getAsString(e, e.has("tag") ? "tag" : "item")),
                        GsonHelper.getAsInt(e, "count", 1), slot, GsonHelper.getAsBoolean(e, "consume", true),
                        e.has("tag"), e.has("nbt") ? TagParser.parseTag(GsonHelper.getAsString(e, "nbt")) : null,
                        GsonHelper.getAsBoolean(e, "anyNbt", false)));
            } catch (CommandSyntaxException bad) { throw new IllegalArgumentException(bad); }
        }
        return items;
    }

    static void save(CompoundTag data, String key, List<RecipeItem> items) {
        if (items.size() == 1 && items.get(0).equals(new RecipeItem(items.get(0).item, items.get(0).count))) {
            data.putString(key, items.get(0).item.toString());
            data.putInt(key + "Count", items.get(0).count);
            return;
        }
        var list = new ListTag();
        for (var port : items) {
            var e = new CompoundTag();
            e.putString("item", port.item.toString());
            e.putInt("count", port.count);
            e.putInt("slot", port.slot);
            e.putBoolean("consume", port.consume);
            e.putBoolean("tag", port.tag);
            if (port.nbt != null) e.put("nbt", port.nbt.copy());
            e.putBoolean("anyNbt", port.anyNbt);
            list.add(e);
        }
        data.put(key + "s", list);
    }

    static List<RecipeItem> load(CompoundTag data, String key) {
        if (data.contains(key)) return List.of(new RecipeItem(ResourceLocation.parse(data.getString(key)), data.getInt(key + "Count")));
        var items = new ArrayList<RecipeItem>();
        for (var raw : data.getList(key + "s", Tag.TAG_COMPOUND)) {
            var e = (CompoundTag) raw;
            items.add(new RecipeItem(ResourceLocation.parse(e.getString("item")), e.getInt("count"), e.getInt("slot"),
                    e.getBoolean("consume"), e.getBoolean("tag"), e.contains("nbt") ? e.getCompound("nbt").copy() : null, e.getBoolean("anyNbt")));
        }
        return items;
    }
}
