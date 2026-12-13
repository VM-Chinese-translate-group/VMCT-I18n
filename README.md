# VMCT Localization Patches

部分 Minecraft 模组对国际化（i18n）的支持有限，界面、提示和仪表上仍有文字写死在代码或贴图里。VM汉化组维护这个模组，为这些文字补上语言支持，让它们能随游戏语言切换。

## 安装

从 [GitHub Releases](https://github.com/VM-Chinese-translate-group/VMCT-I18n/releases) 下载同一个入口 JAR，放进实例的 `mods` 文件夹，按原有方式启动。进入游戏后，补丁随 Minecraft 的语言设置生效。

| Minecraft | 加载器 | 版本 |
| --- | --- | --- |
| 1.20.1 | Forge | 47.4.10 |
| 1.21.8 | NeoForge | 21.8.2-beta |
| 1.21.11 | Fabric Loader | 0.18.4 |

入口会根据已安装模组及版本选择补丁。首次下载或安装更新时，客户端会显示下载进度，常规补丁在当次启动生效。已有可用补丁时，当前实例每天只在首次启动检查更新，复用本地文件时静默启动。下载优先使用 VM汉化组的 ESA 镜像，失败时使用 GitHub。离线时仍可使用已经下载并校验通过的兼容补丁。

**Super Early 1.1.0 启动页会修改 mods 中的目标 JAR。** 仅限 Forge 47.4.10 客户端和签名目录中 SHA-256 完全匹配的 DeceasedCraft 原版。窗口在入口加载前就已出现，因此入口先下载补丁、备份原件并暂存修改版，正常退出时启动短时 Java 进程，等待游戏进程结束后复核文件摘要并原子替换。下次启动显示中文。后续更新基于备份重新构建。手动改动过的目标不会被覆盖。强制结束进程可能推迟安装。

备份和日志位于实例的 `vmct-i18n/early/super_early/`。在该目录创建空文件 `disable`，保留入口和补丁缓存，启动并正常退出一次即可还原原版。删除该文件可重新启用。也可在游戏关闭时手动用 `*.original.jar` 备份替换目标，保留 `disable` 防止重新安装。卸载入口前建议先还原。此前手动安装的离线版请先换回原版。

各补丁以入口专用 ZIP 独立发布和下载。在支持模组详情的菜单里选择 **VMCT Localization Patches**，可查看本次加载的补丁、对应的目标模组版本及补丁版本。

Fabric 实例可直接使用该入口，无需为它额外安装 Fabric API。

## 已发布的补丁

下列补丁对应 Forge 1.20.1。入口按加载器及版本选择专用 ZIP。

| 模组 | 版本 | 本地化范围 |
| --- | --- | --- |
| Super Early | 1.1.0 | 启动窗口及性能信息，退出后安装 |
| Custom NPCs | 1.20.1.20260711 | 玩家阵营名 |
| 沉浸载具（Immersive Vehicles） | 25.0.0 | 设置与载具面板、摄像机读数、瞄具和仪表 |
| The One Probe | 10.0.5 | 设置界面和探针提示 |
| Open Parties and Claims | 0.33.0 | 领地切换提示、部分界面和命令反馈 |

专用服务器安装同一个入口 JAR，只下载适用于服务端的补丁，下载进度写入启动日志。补丁清单标明每个补丁适用客户端、服务端或双端。由服务器生成的消息在服务端安装补丁后，可向客户端发送语言键。

## 参与维护

请在反馈中附上 Minecraft、加载器和目标模组版本，以及重现步骤。各补丁的英文来源和译文在 [补丁仓库](https://github.com/VM-Chinese-translate-group/VMCT-I18n-Patches) 对应目录维护。兼容版本和制品信息在 [元数据仓库](https://github.com/VM-Chinese-translate-group/VMCT-I18n-Metadata) 维护。

作者 Maxing、VM汉化组
