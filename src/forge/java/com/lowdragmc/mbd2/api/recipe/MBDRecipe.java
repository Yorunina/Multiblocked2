package com.lowdragmc.mbd2.api.recipe;

import com.google.gson.JsonObject;
import com.lowdragmc.mbd2.api.pattern.BlockPattern;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public record MBDRecipe(ResourceLocation id, ResourceLocation recipeType, List<RecipeItem> inputs,
                        List<RecipeItem> outputs, int duration, int minRPM, int torque,
                        @Nullable BlockPattern structure, int sourceStart, int sourcePerTick,
                        boolean scripted, boolean showInJei, int priority) implements Recipe<Container> {
    public MBDRecipe(ResourceLocation id, ResourceLocation type, ResourceLocation input, int count,
                     ResourceLocation output, int produced, int duration, int minRPM, int torque) {
        this(id, type, List.of(new RecipeItem(input, count)), List.of(new RecipeItem(output, produced)),
                duration, minRPM, torque, null, 0, 0, false, false, 0);
    }

    public MBDRecipe(ResourceLocation id, ResourceLocation type, ResourceLocation input, int count,
                     ResourceLocation output, int produced, int duration) {
        this(id, type, input, count, output, produced, duration, 0, 0);
    }

    public MBDRecipe {
        inputs = List.copyOf(inputs);
        outputs = List.copyOf(outputs);
        if (duration < 1 || (!scripted && (inputs.isEmpty() || outputs.isEmpty()))) {
            throw new IllegalArgumentException("Missing duration or IO for " + id);
        }
        if (sourceStart < 0 || sourcePerTick < 0 || sourceStart > RecipeLogic.SOURCE_CAPACITY - sourcePerTick) {
            throw new IllegalArgumentException("Invalid first tick cost for " + id);
        }
        if (minRPM < 0 || torque < 0 || (minRPM > 0 && torque > 0)) throw new IllegalArgumentException("Invalid rotation for " + id);
    }

    public ResourceLocation input() { return inputs.get(0).item(); }
    public int inputCount() { return inputs.get(0).count(); }
    public ResourceLocation output() { return outputs.get(0).item(); }
    public int outputCount() { return outputs.get(0).count(); }

    public static MBDRecipe parse(ResourceLocation id, JsonObject json) {
        return new MBDRecipe(id, ResourceLocation.parse(GsonHelper.getAsString(json, "type")),
                RecipeItem.parse(json.get("inputs")), RecipeItem.parse(json.get("outputs")),
                GsonHelper.getAsInt(json, "duration"), GsonHelper.getAsInt(json, "minRPM", 0), GsonHelper.getAsInt(json, "torque", 0),
                json.has("structure") ? BlockPattern.parse(GsonHelper.getAsJsonArray(json, "structure")) : null,
                GsonHelper.getAsInt(json, "sourceStart", 0), GsonHelper.getAsInt(json, "sourcePerTick", 0),
                GsonHelper.getAsBoolean(json, "scripted", false), GsonHelper.getAsBoolean(json, "jei", false),
                GsonHelper.getAsInt(json, "priority", 0));
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putString("type", recipeType.toString());
        RecipeItem.save(tag, "input", inputs);
        RecipeItem.save(tag, "output", outputs);
        if (scripted) tag.putBoolean("scripted", true);
        if (showInJei) tag.putBoolean("jei", true);
        if (priority != 0) tag.putInt("priority", priority);
        tag.putInt("duration", duration);
        if (minRPM != 0) tag.putInt("minRPM", minRPM);
        if (torque != 0) tag.putInt("torque", torque);
        if (sourceStart != 0) tag.putInt("sourceStart", sourceStart);
        if (sourcePerTick != 0) tag.putInt("sourcePerTick", sourcePerTick);
        if (structure != null) tag.put("structure", structure.save());
        return tag;
    }

    public static MBDRecipe load(CompoundTag tag) {
        return new MBDRecipe(ResourceLocation.parse(tag.getString("id")), ResourceLocation.parse(tag.getString("type")),
                RecipeItem.load(tag, "input"), RecipeItem.load(tag, "output"), tag.getInt("duration"),
                tag.getInt("minRPM"), tag.getInt("torque"),
                tag.contains("structure") ? BlockPattern.load(tag.getList("structure", Tag.TAG_COMPOUND)) : null,
                tag.getInt("sourceStart"), tag.getInt("sourcePerTick"), tag.getBoolean("scripted"), tag.getBoolean("jei"), tag.getInt("priority"));
    }

    public boolean accepts(ItemStack stack) { return inputs.stream().anyMatch(port -> port.accepts(stack)); }
    public boolean matchRecipe(ItemStack stack) { return inputs.size() == 1 && inputs.get(0).matches(stack); }
    @Override public boolean matches(Container container, Level level) {
        return !scripted && inputs.stream().allMatch(p -> p.slot() < container.getContainerSize() && p.matches(container.getItem(p.slot())));
    }
    @Override public boolean canCraftInDimensions(int width, int height) { return false; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean isIncomplete() { return false; }
    @Override public ResourceLocation getId() { return id; }
    @Override public RecipeType<?> getType() { return ForgeRegistries.RECIPE_TYPES.getValue(recipeType); }
    @Override public RecipeSerializer<?> getSerializer() { return ForgeRegistries.RECIPE_SERIALIZERS.getValue(recipeType); }
    @Override public ItemStack assemble(Container container, RegistryAccess access) { return getResultItem(access); }
    @Override public ItemStack getResultItem(RegistryAccess access) {
        return outputs.isEmpty() ? ItemStack.EMPTY : outputs.get(0).stack();
    }
}
