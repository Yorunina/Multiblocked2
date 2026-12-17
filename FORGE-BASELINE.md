# Multiblocked2 · Forge 1.20.1 编译基线

源码起点为官方 `21.0.11`（`9f2e650672e71a1c7cb64457d35c461a114c4c41`），不是旧 `1.20.1` 分支。`ribcage.baseline.r13.rc1` 是面向 RibCage 的 Forge 1.20.1 子集，默认不注册样机。六机的正式脚本与资源以整合包仓库 `ai-dev` 为准；`examples/` 用于开发验证，不能覆盖整合包。下文 R5 单机说明仅记录早期基线。

## 复建

用 JDK 17 运行仓库的 Gradle 8.12 wrapper，ForgeGradle 6.0.54 下载 Forge 47.4.29 和 Mojang 官方映射。将下列**原始发行件**放在仓库根目录 `libs/`（Git 忽略）。ForgeGradle 将它们映射到开发环境，不会打入模组。前三个脚本相关依赖可取自主包 `mods/`，LDLib2 取自 [Forge 2.3.5 发布页](https://github.com/ko-lja/LDLib2-1.20.1/releases/tag/1.20.1-v2.3.5)。

| 文件 | SHA-256 |
|---|---|
| `kubejs-forge-2001.6.5-build.26.jar` | `1769312192fbf9d72f45054ba61130523bfb471b5f480a4bff8c210ec09400bb` |
| `rhino-forge-2001.2.3-build.10.jar` | `fed2211429301bf043864183cab9ab8e92d4cc4dbb9e488ce6c75217c54584a6` |
| `architectury-9.2.14-forge.jar` | `218b471d0b8a1f6cda14cfc1beb9eeb0df54304500acc6c5613d9b88ec65d9af` |
| `ldlib2-forge-1.20.1-2.3.5.jar` | `d2a4d6c9166410a2810a0973fd6a1001ad7e115fa616986ae6ed16a6d8d0b1c7` |
| `ars_nouveau-1.20.1-4.12.7-all.jar` | `1f1debc282a0c379c1141f2840ea294eede6f6b544c589663f40bbe17b59a1af` |
| `create-1.20.1-6.0.8.jar` | `6fbb910c367dbce8e4fc7e5bf64b6edd4de980906ed00af8e47e4af843c0d9b0` |
| `jei-1.20.1-forge-15.20.0.134.jar` | `7cc9f12b02e5ab625933c67dac819ff873a7508728b66e6077b13704e98c478e` |

在 Windows 的命令提示符中，先确保 `JAVA_HOME` 指向 JDK 17：

```bat
set "GRADLE_USER_HOME=%CD%\.gradle-user-home"
gradlew.bat clean build --no-build-cache --console=plain
```

`build` 包含 Kotlin 编写的 `checkForgeBaseline` 和 Forge 重混淆 `reobfJar`，输出在 `build/libs/`。测试只在普通 JVM 中运行，不启动客户端或服务器。原版 LDLib2 仅用于编译和该测试，不可拿来做项目独立服联调；双端联调使用主控确认的同一 P0 修复候选件。

## 脚本和验收

在 `examples/p2/` 提供独立样例和主控验收步骤。默认 JAR 不含脚本、样机、测试贴图或配方。无脚本时没有测试注册。`-PmachineProbe=true` 单独构建带第三轮 SNBT 和资源的对照包，不能再加载同 ID 的脚本。两种定义最终都调用 `MBDMachineDefinition.onRegistry`，共用机器、库存、配方和存档路径。

KubeJS 6 插件绑定 `MBDRegistryEvents.machine`。Forge 先构造各模组，再在 `NewRegistryEvent` 读启动脚本定义，后续 `RegisterEvent` 注册方块、物品、方块实体、同 ID 配方类型和序列化器。每台脚本机器生成一张只掉自身的战利品表。内容物仅走服务端方块替换的 `onRemove`，清空两槽之后才生成物品实体。亮灭和换朝向不拆机。

服务端用 `ServerEvents.recipes` 的 `event.custom` 写单物品配方。每个有效服务端刻从当前配方管理器找匹配，不缓存旧管理器或脚本对象。配方 ID、类型、输入输出 ID、数量和工时共同决定进度能否延续。暂停时也做比较；配方消失或变化先清旧进度，没完成就不扣料。只改配方可 `/reload`，不能靠 `/reload` 增减方块注册。

`checkForgeBaseline` 在普通 JVM 验证：真实 KubeJS 6 启动事件和 Rhino 样例回调、KubeJS 生成的掉落 JSON 与旧样机表一致、服务端脚本经测试回调捕获的 JSON 可由生产解析器读取、配方网络缓冲区往返、配方切换、堵塞、暂停和压缩 NBT 往返。测试临时设置 KubeJS 启动脚本管理器并在 finally 恢复；不在生产代码做反射。未启动 Forge 游戏，服务端事件、注册表中的实物、方块实体完整存档、漏斗、物品实体和双人同步须在游戏内另验。`compileKotlin NO-SOURCE` 指生产 Kotlin 未纳入；工具链由 `compileTestKotlin` 验证。

## 玩家操作容器

1.20.1 的 `MBDMachineBlock.use` 由服务端调用 LDLib2 `BlockUIMenuType.openUI`。每次开窗独立创建 holder，校验玩家所在世界、交互距离和原方块实体身份，避免拆后同位置重放沿用旧窗口。`MBDMachine.createUI` 绑定左右两个 `ItemHandlerSlot` 和 `InventorySlots`，不另存一份物品。左侧沿用真实配方过滤，允许玩家取回；右侧禁止放入。漏斗仍只看到原有分面的 `ItemHandlerWrapper`。固定槽上限直接取物品和槽位上限的较小值，避免 LDLib2 查上限时临时清空库存并触发两次同步。

界面使用 LDLib2 内置 Minecraft 样式。进度和状态读取原方块实体快照，不新增数据包；工作中每 10 刻同步，切换状态、结算和库存变动即时通知。`src/forge/resources` 只含通用中英文状态，样机名称与模型仍由样例提供。`checkForgeBaseline` 另测菜单入口、状态翻译、服务端存储内容载入同一客户端逻辑对象后的进度绑定。必须用隔离双端冷启进行玩家点击和联机验证，不能用普通 JVM 代替。

## 向上游实现收敛

默认构建从 `src/main/java` 清单选择回迁类，另从 `src/forge/java` 选择九个与上游同名的精简实现。每个类名在一个构建里只编译一份。`-PfullPort` 不含精简树，只用于检查剩余平台差异：`gradlew.bat -PfullPort compileJava --console=plain`。当前编辑器、其他集成、完整能力与渲染没有接通。

1. 先以 `MBDMachineDefinition` 的 `id`、状态树、`onRegistry` 作为边界，把脚本和工程定义归入上游 `MBDRegistries`；移除入口局部列表，战利品从同一注册表取脚本定义。`CommonProxy` 的旧 `BUILDERS` 和 `RECIPE_TYPE` 调用属于未纳入的源码，恢复完整注册时与 KubeJS 6 事件一起迁移，不另外派发第二次启动事件。
2. 按组替换 `MBDMachineBlock`、`MBDMachineItem`、`MachineBlockEntity` 和 `MBDMachine`、`ItemHandlerWrapper`。保留 Forge 方向能力的失效与重建、首包和增量包、拆机单一掉落路径。用原 `mbd2:p2_press` 存档检查 `input`、`output`、`recipeLogic` 和状态，不能以重置世界代替兼容验证。
3. 回迁 `MBDRecipe`、`MBDRecipeSerializer`、`RecipeLogic` 后把当前单物品 JSON 接到正式配方类型；保留结算前校验、内容相同才续进度和 `consumeInputsAfterWorking` 语义。用同一组回归测试约束上游逻辑，不保留旁路执行器。

每组在同一改动里把正式类加入清单、移除对应精简源，检查默认包没有同名重复项，再做存档、重载和联机回归。最后删除临时清单和 `src/forge/java`，仅保留必要平台差异。
