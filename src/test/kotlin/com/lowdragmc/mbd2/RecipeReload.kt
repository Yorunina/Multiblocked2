package com.lowdragmc.mbd2

import com.google.gson.JsonParser
import com.lowdragmc.lowdraglib2.gui.sync.bindings.impl.SupplierDataSource
import com.lowdragmc.mbd2.api.recipe.MBDRecipe
import com.lowdragmc.mbd2.api.recipe.RecipeLogic
import com.lowdragmc.mbd2.api.recipe.RecipeLogic.Status
import java.io.ByteArrayOutputStream
import net.minecraft.nbt.NbtIo
import net.minecraft.resources.ResourceLocation

fun checkRecipeReload() {
    fun press(output: String = "gravel", ticks: Int = 5) = MBDRecipe(MBD2.id("p2_press"), MBD2.id("p2_press"),
        ResourceLocation.parse("minecraft:cobblestone"), 2,
        ResourceLocation.parse("minecraft:$output"), 1, ticks)
    checkReadout(press())
    var job = RecipeLogic { _, _ -> }
    var stock = 4
    val results = mutableListOf<String>()
    fun tick(recipe: MBDRecipe?, enabled: Boolean = true, room: Boolean = true) {
        job.serverTick(recipe, enabled, room) {
            check(enabled && room && recipe != null && stock >= recipe.inputCount())
            stock -= recipe.inputCount()
            repeat(recipe.outputCount()) { results.add(recipe.output().path) }
        }
    }
    fun restart() {
        val bytes = ByteArrayOutputStream().also { NbtIo.writeCompressed(job.save(), it) }.toByteArray()
        job = RecipeLogic { _, _ -> }.also { it.load(NbtIo.readCompressed(bytes.inputStream())) }
    }
    repeat(4) { tick(press()) }
    tick(press(), enabled = false)
    restart()
    tick(press(), enabled = false)
    check(job.status == Status.SUSPEND && job.progress == 4)
    tick(press("sand"), enabled = false)
    check(job.status == Status.SUSPEND && job.progress == 0) { "Changed output retained suspended progress" }
    restart()
    repeat(3) { tick(press("sand")) }
    tick(press("sand", 2), room = false)
    check(job.status == Status.WAITING && job.progress == 0 && results.isEmpty() && stock == 4)
    tick(press("sand", 2))
    check(job.progress == 1)
    tick(null, enabled = false)
    restart()
    check(job.progress == 0 && job.lastRecipe == null && stock == 4) { "Removed recipe survived suspended save" }
    tick(press("sand", 2))
    check(job.progress == 1 && results.isEmpty())
    tick(press("sand", 2))
    check(results == listOf("sand") && stock == 2)
    repeat(4) { tick(press()) }
    tick(null)
    restart()
    check(job.progress == 0 && job.status == Status.IDLE && stock == 2)
    repeat(4) { tick(press()) }
    check(results == listOf("sand"))
    restart()
    tick(press())
    restart()
    repeat(5) { tick(null) }
    check(results == listOf("sand", "gravel") && stock == 0)
    println("Recipe reload passed: equal, same-ID output/duration, suspend, waiting, delete/restore, restart, 4 inputs -> 1 sand + 1 gravel")
}

private fun checkReadout(recipe: MBDRecipe) {
    for (lang in listOf("en_us", "zh_cn")) {
        val stream = checkNotNull(MBD2::class.java.getResourceAsStream("/assets/mbd2/lang/$lang.json")) { "Missing menu language: $lang" }
        val labels = stream.bufferedReader().use { JsonParser.parseReader(it).asJsonObject }
        for (state in Status.entries) check(labels["mbd2.machine.status.${state.name.lowercase()}"].asString.isNotBlank())
    }
    val server = RecipeLogic { _, _ -> }
    val client = RecipeLogic { _, _ -> }
    val bar = SupplierDataSource.of(client::getProgressPercent)
    val values = mutableListOf<Float>()
    bar.registerListener({ values.add(it) }, true)
    fun update(enabled: Boolean, room: Boolean, expected: Status, match: MBDRecipe? = recipe) {
        server.serverTick(match, enabled, room) { error("Unexpected completion") }
        client.load(server.save())
        bar.tick()
        check(client.status == expected)
    }
    update(true, true, Status.WORKING)
    update(false, true, Status.SUSPEND)
    update(true, false, Status.WAITING)
    update(true, true, Status.WORKING)
    update(true, true, Status.IDLE, null)
    check(values == listOf(0f, 0.2f, 0.4f, 0f))
    println("Menu readout: two languages, LDLib2 binding after NBT loads, work/suspend/wait/resume/reset $values")
}
