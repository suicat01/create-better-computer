package com.mcl.cbtc.core.vm;

import com.mcl.cbtc.core.Value;

/**
 * 虚拟机对外部世界的接口。核心执行器只依赖这个抽象，因此与机械动力/航空学解耦。
 */
public interface MachineHost {
    /** 持续时间取该值表示永久保持（嵌入 ∞ 积木时）。 */
    int INFINITE_DURATION = Integer.MAX_VALUE;

    /** 写红石链接频道强度（0-15）。 */
    void setLinkStrength(int strength);

    /** 向频道广播一个值。 */
    void broadcast(String channel, Value value);

    /** 在聊天框输出一行，前缀是计算机名字。 */
    void chat(String text);

    /** 当前游戏内总天数（从世界创建算起）。 */
    long gameTotalDays();

    /** 当前游戏日内的时间，0 表示清晨 6 点，24000 为一整天。 */
    long gameTicksOfDay();

    /** 把文本送到显示链接输出行。 */
    int displayLine();

    void setDisplayText(int line, String text);

    /** 本机可读的状态，例如航空学姿态。 */
    Value query(String key);

    /**
     * 播放游戏内音效。
     *
     * @param soundId 声音事件 id
     * @param volume  音量
     * @param range   可听范围（格）
     * @param device  发声设备：NodeTypes.SOUND_DEVICE_SELF 表示本机，其余为外设 id
     */
    void playSound(String soundId, double volume, int range, String device);

    /** 本机当前允许的最大可听范围（格）：默认 12，装入扬声器升级模块后提升到 50。 */
    int maxSoundRange();

    /**
     * 指定设备允许的最大可听范围（格）。
     * <p>
     * 电脑看自己的扬声器模块，音响看它自己的升级槽，两者互不影响。
     */
    int maxSoundRange(String device);

    /** 默念：不发声，只在发声设备上方浮现一行小字。 */
    void murmur(String text, String device);

    /** 停止指定设备正在播放的声音；device 为本机或外设 id。 */
    void stopSounds(String device);

    int warehouseFreeSpace();

    int warehouseCapacity();

    int warehouseItemCount(String itemId);

    boolean sendPackage(String itemId, int count, String address);

    boolean writeWirelessDisplay(String id, int line, String text);

    /**
     * 向指定双物品频率写入信号并保持一段时间。
     * <p>
     * 强度 0 表示关闭频道；否则信号保持 {@code durationTicks} 刻后自动归 0。
     * 同一频道以最后一次写入为准，其他电脑之前的写入会被自动让出。
     */
    void sendWirelessRedstone(String first, String second, int strength, int durationTicks);

    /**
     * 通过线缆向拓展器的指定序列号（1~64）写入信号并保持一段时间。
     * <p>
     * 强度 0 表示关闭；否则信号保持 {@code durationTicks} 刻后自动归 0。
     */
    void sendCableSignal(int serial, int strength, int durationTicks);

    /**
     * 读取导航台的坐标或距离。key 取 x / z / target_x / target_z / distance。
     * 设备不存在、不是导航台或不在线时返回 0。
     */
    double readNavTable(String deviceId, String key);

    /**
     * 读取目标定位模块的坐标。axis 取 x / z。
     * 设备不存在、不是定位模块或模块不在导航台里时返回 0。
     */
    double readTargetLocator(String deviceId, String axis);

    /** 改写目标定位模块某一轴的坐标（axis 取 x / z）；模块不在导航台里时什么也不做。 */
    void writeTargetLocator(String deviceId, String axis, double value);

    /**
     * 读取信息转发器第 N 行的内容。
     *
     * @param lineParam 行号（从 1 起），由积木里的数字输入框写入
     */
    Value infoLine(String deviceId, String lineParam);

    /**
     * 基线方位角：A（前）是导航台，其目标点是"目标"；B（后）是辅助定位外设。
     * 返回目标相对 A→B 连线的夹角（前方=0°，左=+90°，右=-90°）。
     */
    double navBaselineBearing(String deviceA, String deviceB);

    /**
     * 绝对目标角：把指定齿轮箱转到这个角度，A（导航台）就正对目标。
     * 返回相对齿轮箱零点的绝对角，可直接接「旋转至」；取不到数据时返回 NaN。
     */
    double navBaselineAbsoluteTarget(String deviceA, String deviceB, String gearboxDevice);

    /** 指定打字机当前按下的 GLFW 键码。 */
    java.util.List<Integer> pressedKeys(String deviceId);

    /**
     * 控制指定齿轮箱的输出转速。
     *
     * @param speed  目标转速（RPM），正负表示方向
     * @param mode   steady（持续）/ timed（定时）/ angle（定角）/ jog（点动）
     * @param value  定时模式为秒数，定角模式为角度，其余忽略
     */
    void writeGearbox(String deviceId, float speed, String mode, double value);

    /** 立即停掉指定齿轮箱正在进行的旋转（任何模式都能被打断）；设备不存在时什么也不做。 */
    void stopGearbox(String deviceId);

    /**
     * 把雷达扫描到的实体映射到戴着指定瞄准组件的玩家屏幕上。
     * <p>
     * 每次执行只刷新一次目标列表，框在客户端保留 2 秒，所以要放进「重复执行」里持续调用。
     */
    default void mapRadarToSight(String radarDeviceId, String sightDeviceId) {
    }

    /**
     * 让哨戒动力臂瞄准指定瞄准组件佩戴者的准星。
     * <p>
     * 每次执行只刷新一次瞄准点，所以要放进「重复执行」里持续调用；
     * 绑定动力臂后它已进入接管状态，不会再自动索敌。
     */
    default void sentryAim(String sentryDeviceId, String sightDeviceId) {
    }

    /**
     * 让火控单位瞄准一个「瞄准目标」：准星处、水平垂直角度，或准星加角度偏移。
     * <p>
     * 同样每次执行只刷新一次，方向类目标以火控单位自身为原点换算成瞄准点。
     */
    default void sentryAimTarget(String sentryDeviceId, Value.Target target) {
    }

    /** 让哨戒动力臂扣动一次扳机：每执行一次模拟一次扳机，连发节奏交给枪械自身。 */
    default void sentryFire(String sentryDeviceId) {
    }

    /** 旧版「无线红石开关」（已并入发送频道信号，仅为旧存档保留）。 */
    default void setWirelessRedstoneSwitch(String first, String second, boolean on) {
    }

    /** 旧版「线缆开关」（已并入发送线缆信号，仅为旧存档保留）。 */
    default void setCableSignalSwitch(int serial, boolean on) {
    }

    /** 关机此电脑：本刻执行结束后关闭电源并停止程序。 */
    default void shutdownComputer() {
    }

    /** 重启此电脑：清空执行流与运行状态，从头重新运行程序。 */
    default void restartComputer() {
    }

    /** 读取拓展器指定序列号上当前的线缆信号强度；没有模块卡或没有信号时返回 0。 */
    default int readCableSignal(int serial) {
        return 0;
    }

    /** 让哨戒动力臂立即换弹；弹匣已满或没有匹配弹药时什么也不做。 */
    default void sentryReload(String sentryDeviceId) {
    }

    /** 清除瞄准组件锁定的全部目标。 */
    default void sightLockClearAll(String sightDeviceId) {
    }

    /** 清除瞄准组件最后一个锁定的目标。 */
    default void sightLockClearLast(String sightDeviceId) {
    }

    /** 让火控单位按锁定表逐个瞄准并击杀目标；order 为 lock / name / health。 */
    default void fireControlKillAll(String sentryDeviceId, String sightDeviceId, String order) {
    }

    /**
     * 预测指定火控单位当前炮弹的落点，并标记到戴着瞄准组件的玩家屏幕上。
     * <p>
     * 每次执行只刷新一次落点，标记在客户端保留 2 秒，所以要放进「重复执行」里持续调用。
     */
    default void predictImpact(String sentryDeviceId, String sightDeviceId) {
    }

    /**
     * 瞄准组件佩戴者的朝向角；axis 为 horizontal（水平方位角）/ vertical（上下俯仰角）。
     * 没选瞄准组件或没人佩戴时返回 NaN。
     */
    default double sightAngle(String sightDeviceId, String axis) {
        return Double.NaN;
    }

    /** 准星相对"前→后"连线的偏差角（0° = 与连线同向）；没有佩戴者或外设缺失时返回 NaN。 */
    default double sightLineBearing(String sightDeviceId, String deviceA, String deviceB) {
        return Double.NaN;
    }

    /** 把准星连线角换算成指定齿轮箱的绝对目标角，可直接接「旋转至」。 */
    default double sightLineAbsoluteTarget(String sightDeviceId, String deviceA, String deviceB,
                                           String gearboxDevice) {
        return Double.NaN;
    }

    /** 动力臂内可用弹药：弹药箱里与当前武器匹配的备用弹药总数（不含弹匣内已有的）。 */
    default double sentryReserveAmmo(String sentryDeviceId) {
        return 0;
    }

    /** 动力臂武器弹匣内弹量：当前武器弹匣里剩余的子弹数。 */
    default double sentryMagazineAmmo(String sentryDeviceId) {
        return 0;
    }

    /** 指定齿轮箱相对零点的当前角度（-180~180）；设备不存在时返回 0。 */
    double gearboxAngle(String deviceId);

    /** 设置智能转速控制器的目标转速（RPM，正负表示方向）；设备不存在时什么也不做。 */
    void setSpeedController(String deviceId, float rpm);

    /** 读取智能转速控制器的输出转速（RPM，带符号）；设备不存在时返回 0。 */
    double speedControllerSpeed(String deviceId);

    /** 读取硬盘里保存的变量；没装硬盘或没存过该变量时返回空值。 */
    Value driveVariable(String name);

    /** 把值写进硬盘的指定变量；没装硬盘时什么也不做。 */
    void setDriveVariable(String name, Value value);

    /**
     * 点动续期：本刻仍在执行这条点动积木。
     * 齿轮箱收到后刷新时间戳，一旦几个刻内没有续期就自行停转。
     */
    void keepJogging(int nodeId);

    /** 向指定局域网发送一次广播；network 为空或未加入该网时什么也不做。 */
    void sendLanBroadcast(String network, String channel);

    /** 读取指定局域网的共享广播变量；network 为空或未加入该网时返回空值。 */
    Value lanVariable(String network, String name);

    /** 写入指定局域网的共享广播变量；network 为空或未加入该网时什么也不做。 */
    void setLanVariable(String network, String name, Value value);

    /** 向互联网发送一次广播；未装互联网模块时什么也不做。 */
    void sendInternetBroadcast(String channel);

    /** 读取互联网共享广播变量；未装互联网模块时返回空值。 */
    Value internetVariable(String name);

    /** 写入互联网共享广播变量；未装互联网模块时什么也不做。 */
    void setInternetVariable(String name, Value value);

    /**
     * 按作用域读取一个变量，供数列里的"变量引用项"取值。
     *
     * @param scope   drive / lan / net
     * @param network 局域网 ID；其它作用域忽略
     */
    Value scopedVariable(String scope, String network, String name);

    /** 把文本发到聊天框；target 是积木里填的发信目标。 */
    void sendChat(String text, String target);

    /**
     * 播放网络歌曲。
     *
     * @param song    歌曲名称或歌单采样标识
     * @param volume  音量
     * @param range   可听范围（格）
     * @param device  发声设备
     * @return 是否找到了这首歌
     */
    boolean playMusic(String song, double volume, int range, String device);

    /** 拓展器里所有音乐模块卡组成的歌单（值为 0 时为全部模块的第一首）。 */
    boolean playMusicFromPlaylist(String playlist, int index, double volume, int range, String device);

    /**
     * 指定设备当前正在播放的歌曲信息。
     * <p>
     * key 取 song（歌名）/ artist（作曲家）/ total（总时长秒）/ time（已播放秒数）/ lyric（当前歌词行）/
     * lyric_original（原文歌词）。设备没有在播歌时返回空文本或 0。
     */
    Value musicState(String device, String key);

    // ---------------------------------------------------------------- 高级显示控制

    /** 在选中的 CB 屏幕上放置一段视频；screenId 为空表示全部已绑定屏幕。 */
    default void placeScreenMedia(String screenId, String videoId, String transform, String audioDevice,
                                  String number) {
        placeScreenMedia(screenId, videoId, transform, audioDevice, number, 1.0D, 0, 1.0D);
    }

    /** 放置媒体，同时指定音量、传播范围和播放倍速。 */
    default void placeScreenMedia(String screenId, String videoId, String transform, String audioDevice,
                                  String number, double volume, int range, double speed) {
        placeScreenMedia(screenId, videoId, transform, audioDevice, number);
    }

    /** 切换编号媒体的播放 / 暂停。 */
    default void setScreenMediaPlaying(String number, boolean playing) {
    }

    /** 切换播放状态，同时更新音量和传播范围、播放倍速。 */
    default void setScreenMediaPlaying(String number, boolean playing, double volume, int range, double speed) {
        setScreenMediaPlaying(number, playing);
    }

    /** 从屏幕上移除编号媒体（不删除硬盘里的文件）。 */
    default void removeScreenMedia(String number) {
    }

    /** 在屏幕上显示文本；screenId 为空表示全部已绑定屏幕，同编号会被覆盖。 */
    default void displayScreenText(String screenId, String text, String transform, String color,
                                   boolean outline, String outlineColor, int size, String number) {
    }

    /** 读取编号媒体当前的位置（transform 字符串）；不存在时返回屏幕中心默认值。 */
    default String screenMediaTransform(String number) {
        return "0.5,0.5,0,1,0,0.5,0.5,0";
    }

    /** 使编号媒体在当前角度基础上旋转指定角度。 */
    default void rotateScreenMedia(String number, double degrees) {
    }

    /** 创建编号媒体的分身：复制全部属性状态并分配一个 UUID 编号。 */
    default void cloneScreenMedia(String number) {
    }

    /** 编号 media 当前存在的所有分身编号（按编号排序）。 */
    default java.util.List<String> screenCloneIds(String source) {
        return java.util.List.of();
    }

    /** 两个编号元素按边框 / 锚定点判定是否接触。 */
    default boolean screenMediaTouching(String first, boolean firstAnchor, String second, boolean secondAnchor) {
        return false;
    }

    /** 编号元素的边框 / 锚定点是否触碰到屏幕边缘。 */
    default boolean screenMediaTouchingEdge(String number, boolean anchor) {
        return false;
    }

    /** 设置编号媒体的音量与播放范围。 */
    default void setScreenMediaAudio(String number, double volume, int range) {
    }

    /** 隐藏 / 显示编号媒体（视频与文字一起）。 */
    default void setScreenMediaHidden(String number, boolean hidden) {
    }

    /** 用指定素材替换编号媒体的内容（保留位置，视频从头播放）；编号不存在时不做任何事。 */
    default void replaceScreenMediaVideo(String videoId, String number) {
    }

    /** 用指定文字替换编号媒体的内容（保留位置）；编号不存在时不做任何事。 */
    default void replaceScreenMediaText(String text, String number) {
    }

    /** 把编号媒体按角度移动若干格（1 格 = 16 屏幕像素）；mediaFrame 为真时按媒体自身旋转后的方向移动。 */
    default void nudgeScreenMedia(String number, double angleDegrees, double distanceUnits, boolean mediaFrame) {
    }

    /** 把编号对应的视频 / 文本移动到指定位置（同编号一起移动）。 */
    default void moveScreenMedia(String number, String transform) {
    }

    /** 把中心坐标 / 角度 / 缩放 / 图层 / 铺满 / 锚点百分比转换成屏幕积木使用的位置字符串。 */
    default String screenPositionTransform(double x, double y, double rotation, double scale,
                                           int layer, boolean forceFill,
                                           double anchorXPercent, double anchorYPercent) {
        return "0.5,0.5,0,1";
    }

    /** 跳转编号媒体到指定秒数。 */
    default void seekScreenMedia(String number, double seconds) {
    }

    /** 编号媒体是否已经播放到末尾。 */
    default boolean screenMediaFinished(String number) {
        return false;
    }

    /** 编号媒体当前播放到的秒数；没有这段媒体时返回 0。 */
    default double screenMediaTime(String number) {
        return 0;
    }

    /** 编号媒体的总时长（秒）；没有这段媒体时返回 0。 */
    default double screenMediaTotal(String number) {
        return 0;
    }
}
