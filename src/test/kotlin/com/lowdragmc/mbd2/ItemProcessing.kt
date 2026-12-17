package com.lowdragmc.mbd2

import com.google.gson.JsonParser
import com.lowdragmc.mbd2.api.recipe.MBDRecipe
import com.lowdragmc.mbd2.api.recipe.RecipeLogic
import com.lowdragmc.mbd2.api.recipe.RecipeLogic.Status
import net.minecraft.nbt.NbtIo
import java.io.ByteArrayOutputStream

fun checkItemProcessing() {
    val recipe = MBDRecipe.parse(MBD2.id("other"), JsonParser.parseString("""{"type":"mbd2:press",
        "inputs":{"item":"minecraft:stone","count":3},"outputs":{"item":"minecraft:sand","count":2},"duration":5}""").asJsonObject)
    val states = mutableListOf<Status>()
    fun newLogic() = RecipeLogic { _, status -> states.add(status) }
    var logic = newLogic()
    var stock = 6
    var produced = 0
    fun tick(enabled: Boolean = true, room: Boolean = true) {
        logic.serverTick(if (stock >= recipe.inputCount()) recipe else null, enabled, room) {
            check(room && enabled && stock >= recipe.inputCount())
            stock -= recipe.inputCount()
            produced += recipe.outputCount()
        }
    }
    fun restart() {
        val bytes = ByteArrayOutputStream().also { NbtIo.writeCompressed(logic.save(), it) }.toByteArray()
        logic = newLogic().also { it.load(NbtIo.readCompressed(bytes.inputStream())) }
    }
    repeat(3) { tick() }
    check(logic.progress == 3 && logic.status == Status.WORKING)
    tick(enabled = false)
    restart()
    check(logic.status == Status.SUSPEND && logic.progress == 3)
    repeat(10) { tick(room = false) }
    restart()
    check(logic.status == Status.WAITING && logic.progress == 3 && stock == 6 && produced == 0)
    tick()
    restart()
    check(logic.status == Status.WORKING && logic.progress == 4)
    tick()
    check(stock == 3 && produced == 2 && logic.status == Status.IDLE)
    restart()
    repeat(10) { tick(room = false) }
    check(stock == 3 && produced == 2 && logic.progress == 0)
    repeat(20) { tick() }
    check(stock == 0 && produced == 4 && logic.status == Status.IDLE)
    check(states.toSet() == setOf(Status.IDLE, Status.WORKING, Status.SUSPEND, Status.WAITING))
    stock = 3
    repeat(4) { tick() }
    val changed = MBDRecipe(recipe.id(), recipe.recipeType(), recipe.input(), 3, recipe.output(), 4, 5)
    logic.serverTick(changed, true, true) { error("Changed recipe inherited progress") }
    check(logic.progress == 1)
    logic.serverTick(null, true, true) { error("Removed recipe committed") }
    check(logic.status == Status.IDLE && logic.progress == 0)
    check(runCatching { MBDRecipe(recipe.id(), recipe.recipeType(), recipe.input(), 0, recipe.output(), 1, 5) }.isFailure)
    // Adversarial saves must not turn an incomplete or invalid job into free output.
    val invalid = net.minecraft.nbt.CompoundTag().apply {
        putString("status", "WORKING")
        put("lastRecipe", recipe.save())
        putInt("progress", recipe.duration())
    }
    logic.load(invalid)
    check(logic.progress == 0 && logic.status == Status.IDLE)
    invalid.putInt("progress", 2)
    invalid.getCompound("lastRecipe").putString("input", "Bad ID")
    logic.load(invalid)
    check(logic.progress == 0 && logic.status == Status.IDLE)
    val serializer = com.lowdragmc.mbd2.api.recipe.MBDRecipeSerializer(recipe.recipeType())
    val buffer = net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer())
    try {
        serializer.toNetwork(buffer, recipe)
        check(serializer.fromNetwork(recipe.id(), buffer) == recipe && buffer.readableBytes() == 0)
    } finally {
        buffer.release()
    }
    println("Invalid jobs reset; Forge recipe network buffer round trip passed")
    if (java.lang.Boolean.getBoolean("expectProbe")) {
        val file = MBD2::class.java.getResourceAsStream("/data/mbd2/recipes/p2_press.json")!!
        val probe = file.bufferedReader().use { MBDRecipe.parse(MBD2.id("p2_press"), JsonParser.parseReader(it).asJsonObject) }
        check(probe.duration() == 200 && probe.inputCount() == 2 && probe.outputCount() == 1)
        check(probe.recipeType() == MBD2.id("p2_press"))
    }
    println("Item RecipeLogic passed: exact ticks, suspend, blocked output, compressed restart, no duplicate settlement, changed/removed recipe")
}
