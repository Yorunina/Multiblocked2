package com.lowdragmc.mbd2

import com.google.gson.JsonParser
import com.lowdragmc.mbd2.api.capability.recipe.IO
import com.lowdragmc.mbd2.api.recipe.MBDRecipe
import com.lowdragmc.mbd2.api.recipe.MBDRecipeSerializer
import com.lowdragmc.mbd2.api.recipe.RecipeLogic
import com.lowdragmc.mbd2.api.recipe.RecipeLogic.Status
import io.netty.buffer.Unpooled
import net.minecraft.network.FriendlyByteBuf

fun checkRotation() {
    val id = MBD2.id("p3_drive")
    fun recipe(rpm: Int) = MBDRecipe.parse(id, JsonParser.parseString("""{"type":"mbd2:p3_drive",
        "inputs":{"item":"minecraft:cobblestone","count":2},"outputs":{"item":"minecraft:gravel"},
        "duration":5,"minRPM":$rpm}""").asJsonObject)
    val press = recipe(8)
    check(press != recipe(16)) { "minimum RPM is ignored during recipe reload" }
    check(runCatching { recipe(-1) }.isFailure)
    val buffer = FriendlyByteBuf(Unpooled.buffer())
    val serializer = MBDRecipeSerializer(id, IO.IN)
    serializer.toNetwork(buffer, press)
    check(serializer.fromNetwork(id, buffer) == press && buffer.readableBytes() == 0)
    buffer.release()
    println("Minimum RPM: parse, validation, reload identity, network NBT passed")
    var job = RecipeLogic { _, _ -> }
    var batches = 0
    fun tick(speed: Float, expected: Int, status: Status, current: MBDRecipe? = press, enabled: Boolean = true, room: Boolean = true) {
        job.serverTick(current, enabled, room, speed) { batches++ }
        check(job.progress == expected && job.status == status) { "speed=$speed: ${job.progress} ${job.status}" }
    }
    tick(0f, 0, Status.NO_POWER)
    tick(7.99f, 0, Status.NO_POWER)
    tick(-7.99f, 0, Status.NO_POWER)
    tick(8f, 1, Status.WORKING)
    tick(-8f, 2, Status.WORKING)
    repeat(20) { tick(0f, 2, Status.NO_POWER) }
    val saved = job.save()
    job = RecipeLogic { _, _ -> }.also { it.load(saved) }
    check(job.progress == 2 && job.status == Status.NO_POWER && job.lastRecipe == press)
    tick(8f, 2, Status.SUSPEND, enabled = false)
    tick(8f, 2, Status.WAITING, room = false)
    tick(-128f, 3, Status.WORKING, recipe(8))
    tick(256f, 4, Status.WORKING)
    repeat(20) { tick(0f, 4, Status.NO_POWER) }
    check(batches == 0)
    tick(-8f, 0, Status.IDLE)
    tick(8f, 0, Status.IDLE, null)
    tick(8f, 1, Status.WORKING)
    tick(0f, 0, Status.NO_POWER, recipe(16))
    tick(-8f, 0, Status.NO_POWER, recipe(16))
    tick(-16f, 1, Status.WORKING, recipe(16))
    tick(0f, 0, Status.IDLE, null)
    check(batches == 1)
    println("Drive gate passed: +/- threshold, below, stopped, restored, blocked, redstone, reload and one settlement")
}
