ServerEvents.recipes(event => {
  let frame = [{x: 1, y: 0, z: 0, block: 'minecraft:iron_block'}, {x: -1, y: 0, z: 0, block: 'minecraft:iron_block'}]
  event.custom({type: 'mbd2:p3_mixed', structure: frame, inputs: {item: 'minecraft:cobblestone'},
    outputs: {item: 'minecraft:gravel'}, duration: 200, minRPM: 128}).id('mbd2:p3_mixed/powered')
  event.custom({type: 'mbd2:p3_mixed', structure: frame, inputs: {item: 'minecraft:sand'},
    outputs: {item: 'minecraft:glass'}, duration: 200}).id('mbd2:p3_mixed/free')
})
