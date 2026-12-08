# libs 说明

本仓库不包含任何第三方模组文件。构建前请按下表把依赖按**完全一致的文件名**放入 `libs/`（`aeronautics/` 为其子目录）。

| 文件 | 必需 | 来源 |
| --- | --- | --- |
| `create-1.21.1-6.0.10.jar` | 是 | Create 官方发布页 https://modrinth.com/mod/create |
| `ponder-neoforge-1.0.82+mc1.21.1.jar` | 是 | Create 官方 Maven https://maven.createmod.net |
| `flywheel-neoforge-1.21.1-1.0.6.jar` | 是 | Flywheel 官方发布页 https://modrinth.com/mod/flywheel |
| `flywheel-neoforge-api-1.21.1-1.0.6.jar` | 是 | Flywheel 官方发布页 https://modrinth.com/mod/flywheel （发行包内的 api jar） |
| `Registrate-MC1.21-1.3.0+67.jar` | 是 | Registrate 官方仓库 https://github.com/tterrag1098/Registrate |
| `jna-5.14.0.jar` | 是 | JNA 官方仓库 https://github.com/java-native-access/jna |
| `jna-platform-5.14.0.jar` | 是 | JNA 官方仓库 https://github.com/java-native-access/jna |
| `jei-1.21.1-neoforge-19.39.0.372.jar` | 是（编译） | JEI 官方发布页 https://modrinth.com/mod/jei |
| `curios-neoforge-9.5.1+1.21.1.jar` | 是（编译） | Curios 官方发布页 https://modrinth.com/mod/curios |
| `sable-neoforge-1.21.1-2.0.6.jar` | 是 | Sable 官方发布页 https://modrinth.com/mod/sable |
| `sable-companion-common-1.21.1-1.6.0.jar` | 是 | 从 Sable 的 jar 内解出（内嵌依赖） |
| `netmusic-1.4.0-neoforge+mc1.21.1.jar` | 否（软依赖） | 网络音乐机的作者发布页 |
| `drivebywire-0.3.0.jar` | 是（编译，运行期软依赖） | Drive-By-Wire with Sable 官方发布页 https://modrinth.com/mod/drive-by-wire-sable |
| `create_radar-5.1.0-1.21.1.jar` | 是（编译，运行期软依赖） | Create: Radars 官方发布页 https://modrinth.com/mod/create-radars |
| `createbigcannons-5.11.7+mc.1.21.1.jar` | 是（编译，运行期软依赖） | Create Big Cannons 官方发布页 https://modrinth.com/mod/create-big-cannons |
| `ritchiesprojectilelib-2.1.2+mc.1.21.1-neoforge.jar` | 是（运行期，CBC 的前置） | Ritchie's Projectile Library https://modrinth.com/mod/rpl |
| `sentrymechanicalarm-neoforge-1.21.1-1.4.0-alpha.42.jar` | 是（编译，运行期软依赖） | Create: Sentry Mechanical Arm 上游只有源码，需自行 `gradlew build`：https://github.com/qwer854645/Create-SentryMechanicalArm1.21.1 |
| `tacz-neoforge-1.21.1-1.2.0.jar` | 是（编译，运行期软依赖） | TaCZ 官方发布页 https://modrinth.com/mod/timeless-and-classics-zero （哨戒机械臂的前置） |
| `jcodec-0.2.5.jar` | 是 | JCodec 官方仓库 https://github.com/jcodec/jcodec （CB屏幕视频解码） |
| `jcodec-javase-0.2.5.jar` | 是 | JCodec 官方仓库（AWT 辅助） |
| `javacv/javacv-1.5.14.jar` | 是 | JavaCV 官方发布 https://github.com/bytedeco/javacv （原生 FFmpeg 解码） |
| `javacv/ffmpeg-8.1.2-1.5.14.jar` | 是 | JavaCV 官方发布，FFmpeg 的 Java 绑定 |
| `javacv/ffmpeg-8.1.2-1.5.14-windows-x86_64.jar` | 是 | JavaCV 官方发布，Windows x64 原生库 |
| `javacv/javacpp-1.5.14.jar` | 是 | JavaCV 官方发布，JavaCPP 运行时 |
| `javacv/javacpp-1.5.14-windows-x86_64.jar` | 是 | JavaCV 官方发布，JavaCPP Windows x64 原生库 |

`javacv/` 是 `libs/` 下的子目录，放入上表列出的五个文件即可。

`aeronautics/` 子目录需要下列三个文件，均来自 Create Aeronautics 官方发布页 https://modrinth.com/mod/create-aeronautics （该整合包以嵌套 jar 形式分发，解开后取出）：

```
aeronautics/dev.eriksonn.aeronautics.aeronautics-neoforge-1.21.1-1.3.2.jar
aeronautics/dev.ryanhcode.offroad.offroad-neoforge-1.21.1-1.3.2.jar
aeronautics/dev.simulated_team.simulated.simulated-neoforge-1.21.1-1.3.2.jar
```

缺少可选的软依赖不会影响编译；缺少上表中标为“是”的文件会导致构建失败。

---

# libs (English)

This repository does not include any third-party mod files. Before building, place the dependencies listed below into `libs/` using the **exact same file names** (`aeronautics/` is a subdirectory).

| File | Required | Source |
| --- | --- | --- |
| `create-1.21.1-6.0.10.jar` | Yes | Create releases https://modrinth.com/mod/create |
| `ponder-neoforge-1.0.82+mc1.21.1.jar` | Yes | Create Maven https://maven.createmod.net |
| `flywheel-neoforge-1.21.1-1.0.6.jar` | Yes | Flywheel releases https://modrinth.com/mod/flywheel |
| `flywheel-neoforge-api-1.21.1-1.0.6.jar` | Yes | Flywheel releases https://modrinth.com/mod/flywheel (api jar inside the distribution) |
| `Registrate-MC1.21-1.3.0+67.jar` | Yes | Registrate https://github.com/tterrag1098/Registrate |
| `jna-5.14.0.jar` | Yes | JNA https://github.com/java-native-access/jna |
| `jna-platform-5.14.0.jar` | Yes | JNA https://github.com/java-native-access/jna |
| `jei-1.21.1-neoforge-19.39.0.372.jar` | Yes (compile) | JEI https://modrinth.com/mod/jei |
| `curios-neoforge-9.5.1+1.21.1.jar` | Yes (compile) | Curios https://modrinth.com/mod/curios |
| `sable-neoforge-1.21.1-2.0.6.jar` | Yes | Sable https://modrinth.com/mod/sable |
| `sable-companion-common-1.21.1-1.6.0.jar` | Yes | Extracted from the Sable jar (embedded dependency) |
| `netmusic-1.4.0-neoforge+mc1.21.1.jar` | No (soft dependency) | Net Music author's release page |
| `drivebywire-0.3.0.jar` | Yes (compile, soft at runtime) | Drive-By-Wire with Sable https://modrinth.com/mod/drive-by-wire-sable |
| `create_radar-5.1.0-1.21.1.jar` | Yes (compile, soft at runtime) | Create: Radars https://modrinth.com/mod/create-radars |
| `createbigcannons-5.11.7+mc.1.21.1.jar` | Yes (compile, soft at runtime) | Create Big Cannons https://modrinth.com/mod/create-big-cannons |
| `ritchiesprojectilelib-2.1.2+mc.1.21.1-neoforge.jar` | Yes (runtime, CBC dependency) | Ritchie's Projectile Library https://modrinth.com/mod/rpl |
| `sentrymechanicalarm-neoforge-1.21.1-1.4.0-alpha.42.jar` | Yes (compile, soft at runtime) | Create: Sentry Mechanical Arm is source-only; build it with `gradlew build`: https://github.com/qwer854645/Create-SentryMechanicalArm1.21.1 |
| `tacz-neoforge-1.21.1-1.2.0.jar` | Yes (compile, soft at runtime) | TaCZ https://modrinth.com/mod/timeless-and-classics-zero (dependency of the Sentry Mechanical Arm) |
| `jcodec-0.2.5.jar` | Yes | JCodec https://github.com/jcodec/jcodec (CB Screen video decoding) |
| `jcodec-javase-0.2.5.jar` | Yes | JCodec (AWT helpers) |
| `javacv/javacv-1.5.14.jar` | Yes | JavaCV https://github.com/bytedeco/javacv (native FFmpeg decoding) |
| `javacv/ffmpeg-8.1.2-1.5.14.jar` | Yes | JavaCV release, FFmpeg Java bindings |
| `javacv/ffmpeg-8.1.2-1.5.14-windows-x86_64.jar` | Yes | JavaCV release, Windows x64 natives |
| `javacv/javacpp-1.5.14.jar` | Yes | JavaCV release, JavaCPP runtime |
| `javacv/javacpp-1.5.14-windows-x86_64.jar` | Yes | JavaCV release, JavaCPP Windows x64 natives |

`javacv/` is a subdirectory of `libs/`; put the five files listed above into it.

The `aeronautics/` subdirectory needs the following three files, all from the Create Aeronautics release https://modrinth.com/mod/create-aeronautics (distributed as nested jars; extract them):

```
aeronautics/dev.eriksonn.aeronautics.aeronautics-neoforge-1.21.1-1.3.2.jar
aeronautics/dev.ryanhcode.offroad.offroad-neoforge-1.21.1-1.3.2.jar
aeronautics/dev.simulated_team.simulated.simulated-neoforge-1.21.1-1.3.2.jar
```

Missing optional soft dependencies do not affect compilation; missing any file marked "Yes" above will fail the build.
