# Diversity Hunter Game

Minecraft Java 版猎人游戏。逃生者抢先完成目标，猎人负责拦截。管理员可以直接在游戏里配好两队、物资、状态效果和结算条件。

**[下载正式版](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/latest) · [专用服换图指南](server/README.md) · [实测范围](docs/testing.md)**

![按 H 打开的猎人游戏管理面板](docs/hud.png)

## 三步开局

1. 在服务器的 `mods` 文件夹放入与游戏版本、加载器匹配的 **一个** JAR。使用 Java 25，Fabric 版无需额外安装 Fabric API。单人存档或局域网世界由房主安装。
2. 客户端也装上对应 JAR 后，进入世界按 **H** 打开可点击 HUD。只装服务端时，玩家可以输入 **`/dhg`** 用原生对话框操作。`/dhg hud` 会请求 HUD，在未安装客户端模组时回退到原生界面。
3. 玩家选「猎人」「逃生者」或「观战」。两队各至少有一名在线玩家。管理员在大厅设定规则，点「开始比赛」并确认。

**权限**由服务端检查。具有 `COMMANDS_GAMEMASTER` 权限的玩家可以管理比赛，原版默认对应 OP 2 级及以上。普通玩家可选队、查看规则和名单、使用获准的追踪功能。比赛中锁定队伍与配置，管理员可以手动结束，回到大厅修改。

## 版本下载

下表链接指向 0.1.0 对应的单个模组文件。三个加载器各用自己的包，请勿混装。每个包限定一个正式游戏版本。

| Minecraft | Fabric | Forge | NeoForge |
| --- | --- | --- | --- |
| 26.4.1 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4.1-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4.1-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4.1-neoforge.jar) |
| 26.4 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4-neoforge.jar) |
| 26.3 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.3-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.3-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.3-neoforge.jar) |
| 26.2 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.2-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.2-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.2-neoforge.jar) |
| 26.1.2 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.2-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.2-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.2-neoforge.jar) |
| 26.1.1 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.1-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.1-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.1-neoforge.jar) |
| 26.1 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1-neoforge.jar) |

后续正式版需重新编译和验证。此版不声明对快照、预发布版和未来版本的兼容性。

## 配置比赛

| 设置 | 行为 |
| --- | --- |
| 穿过任意传送门 | 逃生者实际通过传送门跨越维度时计入。普通跨维度指令不计为穿门。 |
| 进入下界或末地 | 两个独立选项。开局后进入目标维度时计入，管理员跨维度传送也会生效。 |
| 击杀末影龙 | 默认目标。末影龙进入死亡流程时，只要有存活的逃生者在末地，逃生者获胜。允许用床等方式屠龙，不限定最后一击归属。 |
| 达标人数 | 非屠龙目标默认 1 人。每位逃生者只计一次，可设置 1 至 1000 人，开局时不可超过逃生者人数。 |
| 生命与重连 | 默认猎人无限生命，逃生者 1 条命。两队分别可设 0 至 100，0 为无限。离线默认保留 90 秒，可设 0 至 3600 秒，超时出局。 |
| 时限 | 默认不限时，可设 1 至 1440 分钟。超时猎人胜。 |
| 装备与效果 | 两队独立设置，支持常用选项、追加主手物品、手动输入、自定义是否在重生时再次发放。 |
| 追踪 | 可选双方追踪、仅猎人或关闭。附近提示的半径默认 64 格，可设 1 至 4096 格。 |
| 赛后换图 | 默认关闭。只在专用比赛世界中可开启，倒计时可设 5 至 300 秒。 |

逃生者全部出局或已无法凑齐达标人数时猎人胜。猎人全部出局时逃生者胜。未选队者和中途加入者观战。开局时参赛者切换到生存模式，结算时恢复原游戏模式。顶部进度条展示计时、目标和剩余人数。

### 物资与效果

![两队独立的开局配置](docs/kit.png)

可以直接点「常用物品」和「常用效果」，也可以手持物品点「追加手持物品」。手持物品按注册名和数量记录，不复制附魔、容器内容或其他数据组件。

- 物品示例为 `stone_sword*1,bread*8`。每一项的数量不能超过该物品的单组上限，最多 24 项。
- 效果示例为 `speed*1*30,haste*2*60`，数字依次为等级和秒数。每队最多 12 项。省略等级和时间时默认 I 级、60 秒。
- 两栏都支持完整命名空间、中文逗号和留空。仅在点击「保存配置」后生效。每栏上限为 400 字符。

**建议使用独立比赛世界。** 开局保留原背包并追加物资。结算会清理在线玩家背包中的追踪指南针，不回滚物品、药水或地形变化。反复在同一张地图开局时，请留意物品累积。关闭重生补给可减少与死亡掉落规则叠加的影响。

### 指南针

持有追踪指南针时，指针默认指向同维度最近的存活对手。手持时可见名字、距离、附近人数，右键空处可以打开按距离排序的分页名单。点击名字锁定，或切换为自动追踪。锁定对象离开当前维度时暂时追踪最近对手，同维度无对手时停止指向。丢失指南针后会在有背包空位时补发。

<details>
<summary>查看原生对话框实机截图</summary>

![输入 /dhg 打开的原生对话框](docs/dialog.png)

</details>

## 服务端与开发

- 独立服设置保存在 `config/diversityhunter.properties`，单人和局域网设置保存在世界目录内。重新开服保留设置，正在进行的比赛不会续局。
- 自动重启需要使用 [arena.py](server/arena.py) 管理 Java 进程。普通地图不会被自动清理。请先阅读 [换图指南](server/README.md)。
- 构建需要 JDK 25 和 Python 3.12+。设置 `JAVA_HOME` 后在仓库根目录执行下面的命令。第一次构建需要联网下载官方游戏文件与编译依赖。

```sh
python build.py
python tests/check.py
```

单版本构建可用 `python build.py 26.4.1`。完整包校验需先构建全部版本。输出目录为 `dist/`。构建器根据 `versions.json` 校验下载文件，按游戏版本选择 API 分支。分发包仅包含本模组的类和元数据。

本项目为非官方 Minecraft 模组，与 Mojang 或 Microsoft 无隶属、授权或认可关系。
