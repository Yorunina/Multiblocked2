ServerEvents.recipes(event => {
  const tiers = [
    ['cobblestone', 32],
    ['iron_ingot', 64],
    ['gold_ingot', 96],
    ['diamond', 128],
    ['emerald', 576]
  ]
  tiers.forEach(tier => {
    const selector = 'minecraft:' + tier[0]
    event.custom({
      type: 'mbd2:p3_generator',
      inputs: { item: selector },
      outputs: { item: selector },
      duration: 1200,
      torque: tier[1]
    }).id('mbd2:p3_generator/' + tier[0])
  })
})
