package com.lowdragmc.mbd2

import com.google.gson.JsonParser
import com.lowdragmc.mbd2.api.recipe.MBDRecipe
import com.lowdragmc.mbd2.api.recipe.RecipeLogic

fun checkGeneration() {
    val type = MBD2.id("p3_generator")
    fun source(torque: Int) = MBDRecipe.parse(type, JsonParser.parseString("""{"type":"mbd2:p3_generator",
        "inputs":{"item":"minecraft:stone"},"outputs":{"item":"minecraft:stone"},
        "duration":3,"torque":$torque}""").asJsonObject)
    val low = source(32)
    val high = source(576)
    check(low != high) { "recipe torque is ignored" }
    check(MBDRecipe.load(high.save()) == high)
    check(runCatching { source(-1) }.isFailure)
    println("Output: torque is part of recipe identity and save")
    var completed = 0
    var logic = RecipeLogic { _, _ -> }
    fun run(recipe: MBDRecipe?, expected: Int, progress: Int, enabled: Boolean = true, room: Boolean = true) {
        val torque = logic.serverTick(recipe, enabled, room, 0f) { completed++ }
        check(torque == expected && logic.progress == progress) { "expected $expected at $progress, got $torque at ${logic.progress}" }
    }
    run(low, 32, 1)
    run(source(32), 32, 2)
    run(low, 32, 0)
    run(low, 32, 1)
    check(completed == 1)
    val saved = logic.save()
    logic = RecipeLogic { _, _ -> }.also { it.load(saved) }
    run(low, 32, 2)
    run(high, 576, 1)
    run(high, 0, 1, enabled = false)
    run(high, 0, 1, room = false)
    run(high, 576, 2)
    run(null, 0, 0)
    run(low, 32, 1)
    check(completed == 1)
    println("Generation passed: final tick, adjacent cycles, NBT restore, same-ID torque change, stop/resume, deletion")
}
