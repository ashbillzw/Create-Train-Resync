# Create Train Resync

## 从源码构建

使用 JDK 17，在仓库根目录执行以下命令。Linux 和 macOS 可将最后一行换成 `sh gradlew build`。

```powershell
cd TrainResync
.\gradlew.bat build
```

Gradle 在配置时按 [依赖清单](TrainResync/gradle/mods.lock) 校验 SHA-256。先查项目下的 `libs/`，再查环境变量 `NIIJIMA_MODS_DIR` 指定的目录，缺少的文件自动放入 `.gradle/locked-mods/`。JiuCore 从 Inbox 中提取。遇到同名但校验不符的文件会停止，请核对版本。首次配置需要联网，提前准备模组可运行 `.\gradlew.bat prepareMods`。Gradle、Forge 和其余依赖也已缓存时可用 `.\gradlew.bat --offline build`。

成品位于 `TrainResync/build/libs/`，使用以 `-all.jar` 结尾的文件。编译依赖清单不等于游戏安装清单。项目使用 [Mojang 官方映射](https://github.com/MinecraftForge/MCPConfig/blob/master/Mojang.md)，Forge 许可与致谢保留在 TrainResync 目录。

## Legacy（旧版指令）

/shuaxin：手动刷新客户端列车状态。  
/xuebaobizui：关闭列车刷新提示。  
/verbose：显示每次列车刷新提示。  
/trainresyncdebug：开启列车刷新调试信息。

## 铁路存档保护（1.6.0.j）

MC 1.20.1／Create 0.5.1.j：仅保护 `data/create_tracks.dat`，其他 SavedData 继续原流程。

- 保存先创建同目录 `create_tracks.dat.trainresync.tmp`，复用 Create 的 NBT 生成与 Minecraft 的 Gzip 写入。写完关闭、保留现有文件访问属性并同步文件后，执行原子替换。仅成功后清除 dirty 标记，不回退到非原子覆盖。
- 保存异常保留旧 DAT 和临时文件、请求正常停服；后续关服保存不会覆盖受保护的铁路文件。强制结束进程也可能留下临时文件。
- 启动发现临时文件，或已有世界缺少正式 DAT，直接阻止启动。不会自动删除临时文件、自动恢复或初始化空铁路数据。
- 读取正式 DAT 时验证完整 Gzip 流、必要 NBT 结构、列车／车厢身份及基本轨道引用；Create 解码异常向外传播，禁止原版“读取失败后创建空数据”的回退。
- 仅没有 `level.dat`、`level.dat_old`、世界数据或维度目录的新世界允许首次初始化。现有世界首次安装 Create 需要显式迁移初始化，不自动将缺失 DAT 当作新世界。

出现拒绝启动时，先检查日志所列路径及正式／临时文件，再人工决定恢复来源；未提交的临时文件即使完整，也不会被自动采用。人工确认恢复后才移走相应临时文件。若文件系统无法创建临时文件，保存会报错并请求停服，但无法承诺将故障标记持久化到已经不可写的磁盘。

保护范围是铁路文件的完整提交，不能修复内存压力，也不是整个世界的事务快照或无条件断电保证。原子替换不支持、权限处理或同步失败时会保留旧文件并报错。外部自动重启策略不由此模组修改；故障未恢复时，每次重试仍会被检查阻断。

### 本地验证

2026-10-30：纯测试源码及测试任务已移到仓库外独立工作区，不再由项目 build.gradle 注册。执行方法、迁移记录和受电弓优化说明见 [交接报告](agent/受电弓优化与测试迁移-20261030.md)。上面的运行时代码保护保持不变。

```text
powershell -File "D:\mydata\Agents\Minecraft相关\临时测试\TrainResync-铁路保护\run-tests.ps1"
# 可选：-TracksFixture <健康DAT路径> -DamagedTracksFixture <截断DAT路径>
```

测试在独立临时目录运行，不启动 Minecraft；故障测试只强制结束它创建的写入子进程。可选 DAT 样本仅只读访问。最终验证结果、实际 Forge 加载及 Linux 验证范围见本次交接；不将编译与辅助类测试视为生产服运行验收。

2026-10-30验证：Windows／Java17离线构建成功，28项隔离检查通过；27日健康DAT通过结构检查，29日截断DAT被拒绝。验证了实际Windows原子替换、写入／提交失败、强制结束测试写入子进程、临时文件阻断、新世界判定及Gzip校验。分发JAR的新增Mixin、生产refmap和MixinExtras 0.5.0内嵌依赖已检查。尚未启动Forge实例验证Mixin实际应用，也未在Linux运行该补丁；尚未部署，用户决定留待下次服务器更新。

## CTL／车门碰撞补丁（本地测试版）

保留 Create 0.5.1.j 原碰撞算法，合并车厢更新并严格串行计算；修正 CTL 1.0.0 重复状态同步和纯灯状态的碰撞失效。编译与独立调度检查通过，实际游戏验证及部署尚未完成。实现、边界及测试入口见 [技术记录](agent/CTL碰撞修复-20261031.md)。

## VVVF 兼容与许可（2026-12-06）

从 1.6.0.cs 起，安装官方 Create VVVF Simulator Forge 1.2.1 和 VVVF Simulator Library 1.0.6。兼容层仅针对主模组 1.2.1 启用，旧新岛版已含定制功能，不叠加注入。构建时 vvvfWeavingTest 同时加载官方和本项目的 Mixin 配置。

TrainResync 自有代码（含 VVVF 兼容层）沿用 [MIT 许可](LICENSE)。独立安装的 Create VVVF Simulator Forge 1.2.1 采用 GPL-3.0，VVVF Simulator Library 1.0.6 采用 MIT。详见 [VVVF-NOTICE](TrainResync/src/main/resources/META-INF/licenses/VVVF-NOTICE.txt)。JAR 内的 META-INF/sources/trainresync.zip 随附本次 TrainResync 构建源码。

轮轨录音 `Run_Ballast25m.wav` 来自 BVE Workshop 的[《阪急9300系　モータ音データ素材》](https://bvews.jpn.org/materials/sound-materials/)，原文件未修改，适用 [CC BY-NC 2.1 日本](https://creativecommons.org/licenses/by-nc/2.1/jp/)，限非商业使用。再分发时请随录音保留[作者的日文 Readme 原件（Shift_JIS）](TrainResync/src/main/resources/META-INF/licenses/BVE-Workshop.txt)。

## Create 6 列车地图回移（1.6.0.do）

在 Create 0.5.1.j 上为 FTB Chunks 和 Xaero 全屏地图显示轨道、车站与列车。客户端与服务端都装有支持该协议的 TrainResync 时才同步列车位置。旧存档没有地图车色，沿用上游默认色。图层开关和主题保存在 `config/trainresync-map-client.toml`。

构建从 Xaero 原包读取嵌套的 XaeroLib，不将地图模组打入成品。上游版本和许可见 [Create-trainmap-sources](TrainResync/src/main/resources/META-INF/licenses/Create-trainmap-sources.txt)。

## 时刻表途中执行与播放唱片（1.6.0.dp）

在「前往车站」和 Steam ’n’ Rails「前往路径点」底部编辑途中动作。发车后按游戏秒计时，距目的地按导航剩余距离判断。每组在本段行程中触发一次，可调整限速、修改时刻表标题、发送无线红石信号或播放唱片。动作按列表顺序执行，不等待音乐结束。

成品不内嵌 Net Music。安装 Net Music 后也可单独插入「播放唱片」。点击槽位复制曲目信息，不消耗唱片。联机播放需要两端都支持该指令，并能访问曲目对应的 HTTP(S) 音源。
