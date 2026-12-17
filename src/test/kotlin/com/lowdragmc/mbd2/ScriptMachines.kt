package com.lowdragmc.mbd2

import com.google.gson.JsonParser
import com.lowdragmc.mbd2.api.recipe.MBDRecipe
import com.lowdragmc.mbd2.integration.kubejs.MBDKubeJSPlugin
import com.lowdragmc.mbd2.integration.kubejs.events.MBDMachineRegistryEventJS
import com.lowdragmc.mbd2.integration.kubejs.events.MBDStartupEvents
import dev.latvian.mods.kubejs.KubeJS
import dev.latvian.mods.kubejs.generator.DataJsonGenerator
import dev.latvian.mods.kubejs.script.ScriptManager
import dev.latvian.mods.kubejs.script.ScriptType
import dev.latvian.mods.kubejs.script.data.GeneratedData
import dev.latvian.mods.rhino.Context
import dev.latvian.mods.rhino.ScriptableObject
import java.nio.file.Files
import java.nio.file.Path
import net.minecraft.resources.ResourceLocation

fun checkScriptMachines() {
    val context = Context.enter()
    val scope = context.initStandardObjects()
    val root = Path.of("../examples/p2/kubejs")
    val event = MBDMachineRegistryEventJS()
    fun eval(code: String) = context.evaluateString(scope, code, "mbd2_press.js", 1, null)
    val type = ScriptType.STARTUP
    val handler = MBDStartupEvents.MACHINE
    val manager = ScriptManager(type)
    val managerField = KubeJS::class.java.getDeclaredField("startupScriptManager")
    managerField.isAccessible = true
    val original = managerField.get(null)
    val kinetic = Path.of("../examples/p3-input/kubejs")
    val generator = Path.of("../examples/p3-output/kubejs")
    val frame = Path.of("../examples/p3-frame/kubejs")
    val startup = frame.resolve("startup_scripts/mbd2_frame.js")
    check(Files.isRegularFile(startup)) { "Missing independent KubeJS controller" }
    val machines = try {
        managerField.set(null, manager)
        check(MBDKubeJSPlugin.collectMachines().isEmpty())
        context.setProperty("Type", type)
        val group = context.newObject(scope)
        ScriptableObject.putProperty(group, "machine", handler, context)
        ScriptableObject.putProperty(scope, "MBDRegistryEvents", group, context)
        manager.canListenEvents = true
        eval(Files.readString(root.resolve("startup_scripts/mbd2_press.js")))
        eval(Files.readString(kinetic.resolve("startup_scripts/mbd2_drive.js")))
        eval(Files.readString(generator.resolve("startup_scripts/mbd2_generator.js")))
        eval(Files.readString(startup))
        manager.canListenEvents = false
        MBDKubeJSPlugin.collectMachines().associateBy { it.id() }
    } finally {
        handler.clear(type)
        managerField.set(null, original)
    }
    val generated = mutableMapOf<ResourceLocation, GeneratedData>()
    MBDKubeJSPlugin().generateDataJsons(DataJsonGenerator(generated))
    val press = machines.getValue(MBD2.id("p2_press"))
    val drive = machines.getValue(MBD2.id("p3_drive"))
    val controller = machines.getValue(MBD2.id("p3_frame"))
    check(machines.size == 4 && drive is com.lowdragmc.mbd2.integration.create.machine.CreateKineticMachineDefinition)
    val lootId = MBD2.id("loot_tables/blocks/p2_press.json")
    val driveLoot = MBD2.id("loot_tables/blocks/p3_drive.json")
    val generatorLoot = MBD2.id("loot_tables/blocks/p3_generator.json")
    val frameLoot = MBD2.id("loot_tables/blocks/p3_frame.json")
    check(generated.keys == setOf(lootId, driveLoot, generatorLoot, frameLoot)) { "Missing machine block loot: $generated" }
    val loot = generated.getValue(lootId).get().bufferedReader().use { JsonParser.parseReader(it) }
    val reference = Files.readString(Path.of("../src/probe/resources/data/mbd2/loot_tables/blocks/p2_press.json"))
    check(loot == JsonParser.parseString(reference)) { "Script machine must only drop itself once: $loot" }
    val drop = generated.getValue(frameLoot).get().bufferedReader().use { JsonParser.parseReader(it) }
    check(drop == JsonParser.parseString(reference.replace("p2_press", "p3_frame")))
    println("Generated loot passed: $lootId matches probe; inventory not duplicated by block loot")
    val recipeJson = eval("""
        var recipe, recipeId
        var ServerEvents = {recipes: callback => callback({custom: data => {
          recipe = data
          return {id: id => { recipeId = id }}
        }})}
        ${Files.readString(root.resolve("server_scripts/mbd2_press.js"))}
        JSON.stringify(recipe)
    """).toString()
    val recipe = MBDRecipe.parse(ResourceLocation.parse(eval("recipeId").toString()),
        JsonParser.parseString(recipeJson).asJsonObject)
    check(recipe.id() == MBD2.id("p2_press") && recipe.duration() == 200)
    check(recipe.input().path == "cobblestone" && recipe.inputCount() == 2)
    check(recipe.output().path == "gravel" && recipe.outputCount() == 1)
    ScriptableObject.putProperty(scope, "machineEvent", Context.javaToJS(context, event, scope), context)
    eval("machineEvent.create('single', 'mbd2:p2_press')")
    check(press.id() == recipe.recipeType() && press.recipeLogicSettings().recipeType() == recipe.recipeType())
    check(press.recipeLogicSettings().enable() && press.recipeLogicSettings().consumeInputsAfterWorking())
    check(runCatching { eval("machineEvent.create('single', 'mbd2:p2_press')") }.isFailure)
    check(runCatching { eval("machineEvent.create('single', 'minecraft:other')") }.isFailure)
    check(runCatching { eval("machineEvent.create('multiblock', 'mbd2:other')") }.isFailure)
    eval("machineEvent.create('single', 'mbd2:other').strength(3.5, 9).maxStackSize(16)")
    val second = event.buildDefinitions().last()
    check(second.blockProperties().destroyTime() == 3.5f && second.itemProperties().maxStackSize() == 16)
    check(second.recipeLogicSettings().recipeType() == MBD2.id("other"))
    val kineticJson = eval(Files.readString(kinetic.resolve("server_scripts/mbd2_drive.js")) + "\nJSON.stringify(recipe)")
    val kineticRecipe = MBDRecipe.parse(ResourceLocation.parse(eval("recipeId").toString()),
        JsonParser.parseString(kineticJson.toString()).asJsonObject)
    check(kineticRecipe.id() == drive.id() && kineticRecipe.recipeType() == drive.recipeLogicSettings().recipeType())
    check(kineticRecipe.minRPM() == 8 && kineticRecipe.duration() == 200)
    check(kineticRecipe.inputCount() == 2 && kineticRecipe.outputCount() == 1)
    check(kineticRecipe.input() == recipe.input() && kineticRecipe.output() == recipe.output())
    check(runCatching { eval("machineEvent.create('kinetic', 'mbd2:bad').stressImpact(0)") }.isFailure)
    check(runCatching { event.buildDefinitions() }.isFailure)
    val frameJson = eval(Files.readString(frame.resolve("server_scripts/mbd2_frame.js")) + "\nJSON.stringify(recipe)")
    val frameRecipe = MBDRecipe.parse(ResourceLocation.parse(eval("recipeId").toString()),
        JsonParser.parseString(frameJson.toString()).asJsonObject)
    check(frameRecipe.id() == controller.id() && frameRecipe.recipeType() == controller.recipeLogicSettings().recipeType())
    check(frameRecipe.input() == recipe.input() && frameRecipe.inputCount() == 2)
    check(frameRecipe.output() == recipe.output() && frameRecipe.outputCount() == 1)
    check(frameRecipe.minRPM() == 0 && frameRecipe.torque() == 0 && frameRecipe.duration() == 200)
    check(frameRecipe.structure()?.blocks()?.size == 3)
    checkFrame(frameRecipe)
    val torqueJson = eval("""
        var sources = {}
        ServerEvents.recipes = callback => callback({custom: data => ({id: id => { sources[id] = data }})})
        ${Files.readString(generator.resolve("server_scripts/mbd2_generator.js"))}
        JSON.stringify(sources)
    """)
    val output = machines.getValue(MBD2.id("p3_generator")) as com.lowdragmc.mbd2.integration.create.machine.CreateKineticMachineDefinition
    check(output.generatedRPM() == 256 && drive.generatedRPM() == 0)
    val values = JsonParser.parseString(torqueJson.toString()).asJsonObject.entrySet().map { (id, json) ->
        val entry = MBDRecipe.parse(ResourceLocation.parse(id), json.asJsonObject)
        check(entry.recipeType() == MBD2.id("p3_generator") && entry.input() == entry.output() && entry.duration() == 1200)
        check(entry.inputCount() == 1 && entry.outputCount() == 1 && entry.minRPM() == 0)
        entry.torque()
    }
    check(values == listOf(32, 64, 96, 128, 576))
    println("Generator script torque: $values")
    println("Kinetic + single: input and output startup scripts, loot IDs, 8 RPM / 200 ticks, zero or missing impact rejected")
    println("Rhino callbacks passed: startup machine and server JSON example, duplicate and unsupported definitions rejected")
}
