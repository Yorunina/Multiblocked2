# R13｜RibCage 六机接入候选（隔离实例）

使用合并候选 R13 JAR，不叠装 R12 或更早版本。使用配套 P0 修订 LDLib2、Create 6.0.8、Ars Nouveau 4.12.7、KubeJS 6 和主包原有脚本环境；JEI 15.20.0.134 仅客户端。编译用的 LDLib2 原包不作运行替换。仅在隔离副本整套备份后安装，回退时一起还原脚本、JAR 和测试世界。

## 文件接入

- examples/ribcage/kubejs/ 对应实例 kubejs/。startup_scripts 双端，assets 客户端，server_scripts 服务端（单人也要）。完整冷启动。语言按键合并。只支持新世界，不转换旧机。
- server_scripts/recipes/machine 中是 **9 个同路径替换文件**，不是在保留旧配方脚本的同时另放一份。保留其余辅助脚本、事件、标签、材质、模型及自定义物品，包括 growth_vat/util.js、gateways 配置、策略和失败处理、胸腔 API、永冬及数据统计函数。本包不自带这些主包内容；单独将六机脚本放进空白 Forge 无法运行。不移除现有依赖，另测新 ID，不覆盖正式包。
- 六个方块、物品和类型均用 `mbd2:` 加原路径。测试直接 `/give @s mbd2:organ_processing_table` 等；不复用旧 `kubejs:` 注册，避免同名冲突。任务、获取配方、结构和教学使用主控的独立接入件。机器模型引用原 `kubejs:machine/*`，界面使用原 `kubejs:textures/gui/` 下的 44 张 PNG（含 `solt_transparent.png`，文件名原样保留）。请勿清理原贴图。

| 类型 | 路径 | 配方 | 说明 |
|---|---|---|---|
| single | eternal_altar | R01–04 | 辅材、觉醒石/券、萃取剂，召唤回调依赖原试炼门环境 |
| single | growth_vat | R05–09 | 3 插件槽、培养基、6 培养槽；管道用 Forge 储液罐，10000 mB，完工扣 250；保留培养基。培养槽按手动可取的输入槽接入，未开放底部自动抽取培养中物品 |
| source | mantle_energy_extractor | R10–12 | 聚焦水晶、目标物；产物槽依次提取物、烈焰产物；深度 `workData.depth_bar` |
| kinetic | organ_processing_table | R13–31 | 末输入槽为营养膏，1 刻转换可无动力，底轴运行，结构按配方，营养 `workData.nutrition_bar` |
| kinetic | stress_extract | R32–36 | 无料槽；真实放置者在线时读 `chestCavityInstance.getOrganScore('kubejs:stress')`，顶轴。无匹配条件撤供、切档重新选配方，系待评估候选行为，不替主控确定平衡 |
| kinetic | world_computer | R37–48 | 样本或令牌、异彩化合物、芯片或水晶；底轴；七种结构部件无需成型即可先制造；五种仅需结构的加工无转速条件 |

## 界面与查询

五套 `.panel` 按原像素配置，物品槽使用 16×16 内容区。LDLib2 容器先按 `.slots` 的输入、输出顺序注册机器槽，再注册玩家背包；`.slot` 只指定坐标。原教学已按 R20 改号，沿用主控整合件，不要重复改号。`.noMenu(true)` 用于原本没有菜单的应力精炼机。

加工台原齿轮按钮在面板右侧。单击切换背包与方向配置，I1–I3 对应输入，O1 对应输出。每行从左到右为下、上、前、后、左、右、自动；前是控制器朝向，左、右从面向控制器的玩家视角看。绿为开启。默认下面只出、其余面只进，主动传输关闭；点亮自动后，每 5 刻对已开面尝试从相邻库存取料或向相邻库存送货。配置保存为 `itemSides`，不改变玩家槽位权限。配置页沿用 LDLib2 按钮，不依赖旧模组的弹窗。

`.jeiTool(配方ID, 槽名, 物品ID, 是否消耗)` 只为脚本判断的额外物品加入查询入口，不参与结算。两份语言表的 `recipe.mbd2.*` 逐条标注脚本条件；调整回调时同步更新文案。R20 传送带配方中的 R20 是配方编号，不是验收轮次。

## 可编辑入口

`startup_scripts/mbd2_machines.js`：`.slots('a,b','result')` 分别命名输入、输出，可为空；`.filter('a',true,'#namespace:tag,namespace:item')` 为白名单，false 排除。`.stressImpact(16).bottomShaft()` 输入只接下方；省略 bottomShaft 保持横轴，发电用 `.generator(256)`。`.jei(true)` 仅打开分类，还要给需展示的配方写 `jei:true`。`.signal(true)` 输出脚本信号。改这些须双端重启。

`server_scripts/mbd2_pattern.js`：`mbd2Pattern(layers,keys)` 将旧图按从下到上、朝南、唯一 `m`、空格不限制转换为 MBD2 朝北相对坐标，X/Z 同时取反。原阵列仍可直接编辑，缺锚、重复锚和未映射字符会报错。不是可视化编辑器。

`ServerEvents.recipes` 内每条 `event.custom(...).id(...)` 可独立编辑。`inputs`、`outputs` 可用单对象或数组，slot 从 0 起分别索引；默认消耗，`consume:false` 保留，`tag` 与 `item` 二选一，`nbt` 是弱匹配的 SNBT，`anyNbt:true` 允许带附加数据。`minRPM` 按配方可省，`sourceStart`、`sourcePerTick` 分别为首刻额外和每有效刻费用；服务端 `/reload`。需要脚本的配方设 `scripted:true`，缺回调时不加工。`MBDWork.on(id, phase, ctx => ...)`：check 无副作用判定、start 首有效刻、tick 每有效刻、finish 最后一刻；回调返回 true 继续、false 暂停，`ctx.miss()` 用于概率未命中照常扣料但无静态产出。多项候选优先级越大越先选择。

回调 `ctx.getData()` 是随机器保存的数据，`getItemStored(name)` 和 `setItemStored(name, stack)` 操作暂存物品；tick 看不到本批预留的消耗量，只看额外供料。`getOwner()` 返回在线放置者或 null；`getLevel()`、`getPos()`、`getRemainingTime()` 读取世界及进度。check 所作修改不提交。固定产物、库存和机器数据一起预检，脚本主动造成的世界、玩家或外部统计副作用不能由库存回滚，必须放在必要检查之后。写入脚本后不要在有副作用的回调里抛异常或先生成外部奖励再返回 false。异常回调禁用至脚本重载。相同配方保进度；只改回调体不会改变配方标识。

## 增量实测建议

优先检查五套窗口原图、热区和提示，齿轮按钮分面存取，思索引导线以及 JEI 实际翻页和反查。六机的 owner 为放置者 UUID，命令放置不能替代生存手放。对照 `slots`、`workData`、`recipeLogic.progress/status/source`、`sourceFrom`（BlockPos 长整数）、`tank` 与罐端 `source`。支配之杖先罐后机，潜行点击机解绑。断供、结构、红石、输出满、动力不足时不扣费用，已付开工费由非零进度表示。主动取走必要材料或更改配方会取消该批，已消耗的魔源不返还。JEI 两类按机器用途查，动态项不声明固定产物。最终脚本切换、游戏内重载、联机、存档和正式视觉均未验收。
