# 赛后重启与换图

**可选功能，默认关闭。** 普通游玩无需 Python。需要连续举办比赛时，从独立服务器的根目录启动 `arena.py`。脚本需要 Python 3.12 或更高版本，Java 命令必须在前台持续运行，直到服务器停止。

## 第一次部署

1. 备份现有世界和配置。先按对应加载器的正常流程安装独立服，按需处理 Minecraft EULA，确认能正常启动，然后停服。
2. 把对应版本的模组 JAR 放到 `mods`，将 `arena.py` 放到服务器根目录。保持 `server.properties` 中的 `level-seed=` 为空，让每局使用新随机种子。百人活动还要将 `max-players` 设为至少 100，并按活动需要配置白名单和管理员。
3. 在服务器根目录按下方示例启动。参数中不要另外指定世界路径，不要与面板自带的自动重启或第二个看门程序同时使用。
4. 进入新建的比赛世界。管理员通过 H 或 `/dhg` 进入「赛后换图」，设定倒计时并点击「确认启用换图」。设置保存在 `config/diversityhunter.properties`，后续比赛继续生效。

### Fabric

```sh
python arena.py -- java -Xms2G -Xmx4G -jar fabric-server-launch.jar nogui
```

将 JAR 文件名换成实际的 Fabric 启动文件。内存参数仅演示写法，百人活动请按实际视距、地形和插件负载做压力测试。

### Forge / NeoForge

打开安装器生成的 `run.bat` 或 `run.sh`，找到里面以 `java` 开头的启动行。保留 Java 参数与参数文件路径，去掉末尾的 `%*` 或 `"$@"`，将 `python arena.py -- ` 放在 Java 命令前。直接运行这条命令，避免脚本末尾的 `pause` 阻止重启。

Windows PowerShell 示例使用明确的单引号传递参数文件。下面两条按加载器二选一，并替换为实际安装版本。

```powershell
python arena.py -- java '@user_jvm_args.txt' '@libraries/net/minecraftforge/forge/26.4.1-68.0.4/win_args.txt' nogui
python arena.py -- java '@user_jvm_args.txt' '@libraries/net/neoforged/neoforge/26.4.1.7-beta/win_args.txt' nogui
```

Linux 示例使用对应的 `unix_args.txt` 和 `python3`。

## 哪些数据会删除

脚本会新建 `dhg-arena-<随机标识>` 目录，通过 `--world` 指定它。已有的 `world` 和其他手工存档原地保留。游戏规则、服务器配置、白名单、管理员名单和模组都在比赛世界之外。

**自然结算后，当前比赛目录连同里面的建筑、地形、背包和玩家数据都会永久删除。** 默认倒计时为 15 秒。服务器先保存并退出，脚本检查退出码、目录归属标记和本局完成标记，拒绝带链接、目录联接或挂载点的目录树。清理成功后，脚本生成新目录并重新启动服务器，玩家需要重新连接。

- 管理员手动结束比赛不会触发换图。常规 `stop`、异常退出或缺少完成标记时会保留比赛目录。
- 同一目录下一次用脚本启动会继续使用尚未结算的比赛世界。重新启动不恢复半局进度。
- 如提示锁文件存在，先确认该目录下的 Java 和监督进程均已退出。只有确认无进程占用，才能将残留的 `.dhg-supervisor.lock` 改名归档。
- 如果出现未确认的完成标记或归属不一致，请停服，核对 `.dhg-current` 和对应的比赛目录，完整备份后将两者一同移出服务端目录再启动。不要伪造标记。
- 要停止使用自动换图，可在大厅关闭该选项并正常停服。重新用原启动命令运行即可回到原世界。
