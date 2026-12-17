ServerEvents.recipes(event => {
  let id = 'mbd2:p4_work/batch'
  MBDWork.on(id, 'check', ctx => !ctx.getItemStored('catalyst').isEmpty())
  MBDWork.on(id, 'start', ctx => {
    let data = ctx.getData()
    data.putInt('starts', data.getInt('starts') + 1)
    return true
  })
  MBDWork.on(id, 'tick', ctx => {
    let data = ctx.getData()
    data.putInt('ticks', data.getInt('ticks') + 1)
    return true
  })
  MBDWork.on(id, 'finish', ctx => {
    let data = ctx.getData()
    data.putInt('done', data.getInt('done') + 1)
    let owner = ctx.getOwner()
    if (owner) data.putFloat('health', owner.getHealth())
    return true
  })
  event.custom({type:'mbd2:p4_work', duration:200, scripted:true,
    inputs:[{item:'minecraft:coal',count:2},{item:'minecraft:sand',consume:false}],
    outputs:[{item:'minecraft:glass'},{item:'minecraft:gravel',count:2}]}).id(id)
})
