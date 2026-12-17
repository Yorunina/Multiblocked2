package com.lowdragmc.mbd2;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import com.lowdragmc.mbd2.config.ConfigHolder;
import com.lowdragmc.mbd2.integration.kubejs.MBDKubeJSPlugin;
import lombok.Getter;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.NewRegistryEvent;
import net.minecraftforge.registries.RegisterEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Random;

@Mod(MBD2.MOD_ID)
public class MBD2 {
    public static final String MOD_ID = "mbd2";
    public static final String NAME = "Multiblocked2";
    public static final Logger LOGGER = LoggerFactory.getLogger(NAME);
    public static final Random RND = new Random();
    @Getter(lazy = true)
    private static final File location = createDir();

    public MBD2(FMLJavaModLoadingContext context) {
        MBD2.init();
        context.registerConfig(ModConfig.Type.COMMON, ConfigHolder.SPEC);
        var machines = new ArrayList<MBDMachineDefinition>();
        // The normal artifact has no project resource and registers no sample content.
        try (var input = MBD2.class.getResourceAsStream("/mbd2/single_machine.snbt")) {
            if (input != null) {
                var project = TagParser.parseTag(new String(input.readAllBytes(), StandardCharsets.UTF_8));
                var definition = MBDMachineDefinition.createDefault().loadProductiveTag(Platform.getFrozenRegistry(), project);
                machines.add(definition);
                LOGGER.info("Loaded single machine definition {}", definition.id());
            }
        } catch (Exception e) {
            throw new IllegalStateException("Invalid mbd2/single_machine.snbt", e);
        }
        var bus = context.getModEventBus();
        bus.addListener((NewRegistryEvent event) -> {
            if (!isKubeJSLoaded()) return;
            for (var machine : MBDKubeJSPlugin.collectMachines()) {
                if (machines.stream().anyMatch(existing -> existing.id().equals(machine.id()))) {
                    throw new IllegalArgumentException("Duplicate probe and script machine: " + machine.id());
                }
                machines.add(machine);
                LOGGER.info("Loaded KubeJS single machine {}", machine.id());
            }
        });
        bus.addListener((RegisterEvent event) -> machines.forEach(machine -> machine.onRegistry(event)));
    }

    private static File createDir() {
        var location = new File(LDLib2.getAssetsDir(), MOD_ID);
        if (location.mkdirs()) {
            LOGGER.info("create mbd2 resources folder");
        }
        return location;
    }

    public static void init() {
        LOGGER.info("{} is initializing on platform: {}", NAME, Platform.platformName());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static boolean isGeckolibLoaded() {
        return LDLib2.isModLoaded("geckolib");
    }

    public static boolean isBotaniaLoaded() {
        return LDLib2.isModLoaded("botania");
    }

    public static boolean isNaturesAuraLoaded() {
        return LDLib2.isModLoaded("naturesaura");
    }

    public static boolean isPneumaticCraftLoaded() {
        return LDLib2.isModLoaded("pneumaticcraft");
    }

    public static boolean isEmbersLoaded() {
        return LDLib2.isModLoaded("embers");
    }

    public static boolean isGTMLoaded() {
        return LDLib2.isModLoaded("gtceu");
    }

    public static boolean isMekanismLoaded() {
        return LDLib2.isModLoaded("mekanism");
    }

    public static boolean isCreateLoaded() {
        return LDLib2.isModLoaded("create");
    }

    public static boolean isPhotonLoaded() {
        return LDLib2.isModLoaded("photon");
    }

    public static boolean isKubeJSLoaded() {
        return LDLib2.isModLoaded("kubejs");
    }

    public static boolean isAE2Loaded() {
        return LDLib2.isModLoaded("ae2");
    }

    public static boolean isEmbeddiumLoaded() {
        return LDLib2.isModLoaded("embeddium");
    }
}
