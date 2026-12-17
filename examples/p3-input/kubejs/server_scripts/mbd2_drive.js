ServerEvents.recipes(event => {
  event.custom({
    type: 'mbd2:p3_drive',
    inputs: { item: 'minecraft:cobblestone', count: 2 },
    outputs: { item: 'minecraft:gravel', count: 1 },
    duration: 200,
    minRPM: 8
  }).id('mbd2:p3_drive')
})
