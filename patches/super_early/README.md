# DeceasedCraft 的 Super Early 启动页

适配 Forge 1.20.1-47.4.10 和本实例的 Super Early 1.1.0。构建时校验 StartupScreenRenderer 的 SHA-256，保留原包的背景图和服务声明。Forge 在发现 IDependencyLocator 前已创建窗口，因此需要离线应用一次补丁。

在仓库根目录执行以下命令。需要 JDK 17 或更高版本、Python 3、Pillow、NotoSansCJK-Regular.ttc、Forge 库和 ASM 9.7.1。

```sh
python build.py --java-home "$JAVA_HOME" --libraries "$HOME/.minecraft/libraries" \
  --super-early "$INSTANCE/mods/super_early-1.1.0+1.20.1-forge.jar" \
  --font /usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc
```

build 目录包含修改版 Super Early、内嵌补丁的 VMCT 入口及单独的 super-early.zip。ZIP 是离线安装器的数据，不能放入 mods 或常规补丁缓存。也可用带补丁的入口重新生成文件，输出路径必须尚不存在。

```sh
java -jar build/vmct-i18n-1.0.2-dev.4.jar original.jar localized.jar
```

备份并移出原 Super Early 后，将生成的修改版放入 mods。已有 VMCT 入口可以保留。还原时换回备份。启动时读取工作目录的 options.txt，zh_cn 使用简体中文，其余语言或未知进度文本使用原绘制逻辑。修改 zh_cn.properties 后需要重新构建字形。

Smoke.java 用隐藏的 GLFW 窗口调用修改后的 label 方法。编译和运行时将修改版 Super Early、Forge 早期显示和加载库、LWJGL 3.3.1 及其本机库加入类路径，在独立测试目录写入 lang:zh_cn 或 lang:en_us 的 options.txt，传入对应语言作为参数。输出仅包含测试文字。
