package com.lowdragmc.mbd2.api.recipe;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.lowdragmc.mbd2.api.capability.recipe.IO;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Objects;


public record MBDRecipeSerializer(ResourceLocation type, IO rotation, boolean source, int inputSlots, int outputSlots) implements RecipeSerializer<MBDRecipe> {
    public MBDRecipeSerializer(ResourceLocation type) {
        this(type, IO.NONE);
    }

    public MBDRecipeSerializer(ResourceLocation type, IO rotation) {
        this(type, rotation, false);
    }

    public MBDRecipeSerializer(ResourceLocation type, IO rotation, boolean source) {
        this(type, rotation, source, 1, 1);
    }

    private static void validate(ResourceLocation id, int count) {
        if (!ForgeRegistries.ITEMS.containsKey(id)) throw new JsonSyntaxException("Unknown item " + id);
        var stack = new ItemStack(ForgeRegistries.ITEMS.getValue(id));
        if (stack.isEmpty() || count > stack.getMaxStackSize()) throw new JsonSyntaxException("Invalid stack for " + id);
    }

    @Override
    public MBDRecipe fromJson(ResourceLocation id, JsonObject json) {
        var recipe = MBDRecipe.parse(id, json);
        if (!type.equals(recipe.recipeType())) throw new JsonSyntaxException("Wrong recipe type " + recipe.recipeType());
        if (!source && (recipe.sourceStart() > 0 || recipe.sourcePerTick() > 0)) {
            throw new JsonSyntaxException("Source storage required: " + id);
        }
        if ((recipe.minRPM() > 0 && rotation != IO.IN) || (rotation == IO.OUT) != (recipe.torque() > 0)) {
            throw new JsonSyntaxException("Wrong rotation for " + id + ": expected " + rotation);
        }
        if (recipe.structure() != null) {
            for (var block : recipe.structure().blocks().values()) {
                if (!ForgeRegistries.BLOCKS.containsKey(block)) throw new JsonSyntaxException("Unknown block " + block);
            }
        }
        for (var in : recipe.inputs()) {
            if (in.slot() >= inputSlots) throw new JsonSyntaxException("Invalid input slot for " + id);
            if (!in.tag()) validate(in.item(), in.count());
        }
        for (var out : recipe.outputs()) {
            if (out.slot() >= outputSlots || out.tag()) throw new JsonSyntaxException("Invalid output for " + id);
            validate(out.item(), out.count());
        }
        return recipe;
    }

    @Override
    public MBDRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
        var recipe = MBDRecipe.load(Objects.requireNonNull(buffer.readNbt()));
        if (!type.equals(recipe.recipeType()) || !id.equals(recipe.id())) throw new IllegalArgumentException("Recipe mismatch: " + id);
        return recipe;
    }

    @Override
    public void toNetwork(FriendlyByteBuf buffer, MBDRecipe recipe) {
        buffer.writeNbt(recipe.save());
    }
}
