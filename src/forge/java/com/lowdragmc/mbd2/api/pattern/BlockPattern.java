package com.lowdragmc.mbd2.api.pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.lowdragmc.mbd2.api.pattern.util.RotationHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public record BlockPattern(Map<BlockPos, ResourceLocation> blocks) {
    public BlockPattern {
        if (blocks.isEmpty() || blocks.containsKey(BlockPos.ZERO)) {
            throw new IllegalArgumentException("Expected structure parts outside the controller");
        }
        blocks = Map.copyOf(blocks);
    }

    private static int coordinate(JsonObject part, String key) {
        try {
            return GsonHelper.getAsBigDecimal(part, key).intValueExact();
        } catch (ArithmeticException e) {
            throw new JsonSyntaxException("Expected integer offset " + key, e);
        }
    }

    public static BlockPattern parse(JsonArray parts) {
        var blocks = new HashMap<BlockPos, ResourceLocation>();
        for (var element : parts) {
            var part = GsonHelper.convertToJsonObject(element, "structure part");
            var offset = new BlockPos(coordinate(part, "x"), coordinate(part, "y"), coordinate(part, "z"));
            if (blocks.put(offset, ResourceLocation.parse(GsonHelper.getAsString(part, "block"))) != null) {
                throw new JsonSyntaxException("Duplicate structure offset " + offset);
            }
        }
        return new BlockPattern(blocks);
    }

    public boolean matches(BlockPos origin, Direction facing, Function<BlockPos, ResourceLocation> blockAt) {
        for (var part : blocks.entrySet()) {
            var pos = origin.offset(RotationHelper.rotateOffset(part.getKey(), facing));
            if (!part.getValue().equals(blockAt.apply(pos))) return false;
        }
        return true;
    }

    public ListTag save() {
        var parts = new ListTag();
        blocks.forEach((offset, block) -> {
            var part = NbtUtils.writeBlockPos(offset);
            part.putString("block", block.toString());
            parts.add(part);
        });
        return parts;
    }

    public static BlockPattern load(ListTag parts) {
        var blocks = new HashMap<BlockPos, ResourceLocation>();
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.getCompound(i);
            blocks.put(NbtUtils.readBlockPos(part), ResourceLocation.parse(part.getString("block")));
        }
        return new BlockPattern(blocks);
    }
}
