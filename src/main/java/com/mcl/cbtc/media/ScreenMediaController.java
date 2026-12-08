package com.mcl.cbtc.media;

import com.mcl.cbtc.blockentity.CBScreenBlockEntity;
import com.mcl.cbtc.item.HardDriveItem;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/** 服务端统一操作屏幕组里的媒体。 */
public final class ScreenMediaController {
    private ScreenMediaController() {
    }

    @Nullable
    private static CBScreenBlockEntity master(ServerLevel level, ScreenInfo group) {
        if (group == null) {
            return null;
        }
        BlockEntity be = com.mcl.cbtc.device.Devices.blockEntityAt(level, group.master());
        return be instanceof CBScreenBlockEntity screen ? screen : null;
    }

    /**
     * 编号排序：纯数字按数值排在前面（1、2、10 保持自然顺序），文字编号按字典序排在后面。
     * <p>
     * 必须是一套完整、可传递的顺序，否则列表里同时有数字和 UUID 时排序会抛
     * "Comparison method violates its general contract"。
     */
    private static int compareRefs(String a, String b) {
        String first = a == null ? "" : a.trim();
        String second = b == null ? "" : b.trim();
        boolean firstNumber = isNumber(first);
        boolean secondNumber = isNumber(second);
        if (firstNumber != secondNumber) {
            return firstNumber ? -1 : 1;
        }
        if (firstNumber) {
            return Double.compare(Double.parseDouble(first), Double.parseDouble(second));
        }
        return first.compareTo(second);
    }

    private static boolean isNumber(String value) {
        try {
            Double.parseDouble(value);
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    /** 编号会写进网络包（上限 64），过长时直接截断。 */
    private static String clampRef(String value) {
        String text = value == null ? "" : value.trim();
        return text.length() > 64 ? text.substring(0, 64) : text;
    }

    private static void sortMedia(List<ScreenMedia> list) {
        list.sort((a, b) -> compareRefs(a.number, b.number));
    }

    private static void sortTexts(List<ScreenText> list) {
        list.sort((a, b) -> compareRefs(a.number, b.number));
    }

    /** 放置 / 覆盖编号 number 的媒体。 */
    public static boolean place(ServerLevel level, ScreenInfo group, ScreenMedia media) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        media.number = clampRef(media.number);
        if (media.number.isEmpty()) {
            return false;
        }
        ScreenMedia existing = null;
        for (ScreenMedia item : screen.media()) {
            if (item.number.equals(media.number)) {
                existing = item;
                break;
            }
        }
        if (existing != null && existing.videoId.equals(media.videoId)) {
            // 同一段视频重复放置（例如放在重复执行里）只更新位置与音频，不打断播放
            existing.name = media.name;
            existing.diskId = media.diskId;
            existing.format = media.format;
            existing.sha1 = media.sha1;
            existing.width = media.width;
            existing.height = media.height;
            existing.fps = media.fps;
            existing.frames = media.frames;
            existing.centerX = media.centerX;
            existing.centerY = media.centerY;
            existing.rotation = media.rotation;
            existing.scale = media.scale;
            existing.layer = media.layer;
            existing.forceFill = media.forceFill;
            existing.audioDevice = media.audioDevice;
            existing.audioX = media.audioX;
            existing.audioY = media.audioY;
            existing.audioZ = media.audioZ;
            existing.audioRange = media.audioRange;
            existing.audioVolume = media.audioVolume;
            existing.playbackSpeed = media.playbackSpeed;
            // 兼容旧存档：老逻辑放置的视频 playing=false，会一直停在第一帧。
            // 重新放置时若它还停在 0 秒且未播完，就补上播放；已暂停/已播完的保持原状。
            if (!existing.playing && !existing.finished && existing.position <= 1.0E-4D) {
                existing.playing = true;
            }
        } else {
            screen.media().removeIf(item -> item.number.equals(media.number));
            screen.media().add(media.copy());
        }
        sortMedia(screen.media());
        screen.commitAndSync(group);
        return true;
    }

    /** 清空整组屏幕上的媒体；电脑关机时调用，画面和声音一起消失。 */
    public static void clearAll(ServerLevel level, ScreenInfo group) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return;
        }
        // 即使 master 的列表已经是空的，也要 commit 一次：
        // 拆掉 master 后其它成员可能还留着旧的媒体副本，必须一起清掉。
        screen.media().clear();
        screen.texts().clear();
        screen.commitAndSync(group);
    }

    /** 用新素材替换编号媒体的内容：保留位置等，只换源；编号不存在时不做任何事。 */
    public static boolean replaceVideo(ServerLevel level, ScreenInfo group, ScreenMedia media) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        boolean changed = false;
        ScreenMedia target = null;
        for (ScreenMedia item : screen.media()) {
            if (item.number.equals(media.number)) {
                target = item;
                break;
            }
        }
        if (target != null) {
            target.videoId = media.videoId;
            target.diskId = media.diskId;
            target.name = media.name;
            target.format = media.format;
            target.sha1 = media.sha1;
            target.width = media.width;
            target.height = media.height;
            target.fps = media.fps;
            target.frames = media.frames;
            target.position = 0.0D;
            target.finished = false;
            changed = true;
        } else {
            ScreenText text = null;
            for (ScreenText item : screen.texts()) {
                if (item.number.equals(media.number)) {
                    text = item;
                    break;
                }
            }
            if (text != null) {
                screen.texts().remove(text);
                ScreenMedia entry = media.copy();
                entry.centerX = text.centerX;
                entry.centerY = text.centerY;
                entry.rotation = text.rotation;
                entry.scale = text.scale;
                entry.layer = text.layer;
                entry.forceFill = false;
                entry.playing = true;
                entry.position = 0.0D;
                entry.finished = false;
                screen.media().add(entry);
                sortMedia(screen.media());
                changed = true;
            }
        }
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    /** 用新文字替换编号媒体的内容：保留位置等，只换文本；编号不存在时不做任何事。 */
    public static boolean replaceText(ServerLevel level, ScreenInfo group, String text, String number) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        String value = text == null ? "" : text;
        // 网络包用 writeUtf 限制长度，这里先截断，避免超长文本导致同步失败
        if (value.length() > 1024) {
            value = value.substring(0, 1024);
        }
        boolean changed = false;
        ScreenText target = null;
        for (ScreenText item : screen.texts()) {
            if (item.number.equals(number)) {
                target = item;
                break;
            }
        }
        if (target != null) {
            if (!value.equals(target.text)) {
                target.text = value;
                changed = true;
            }
        } else {
            ScreenMedia media = null;
            for (ScreenMedia item : screen.media()) {
                if (item.number.equals(number)) {
                    media = item;
                    break;
                }
            }
            if (media != null) {
                screen.media().remove(media);
                ScreenText entry = new ScreenText();
                entry.number = number;
                entry.text = value;
                entry.centerX = media.centerX;
                entry.centerY = media.centerY;
                entry.rotation = media.rotation;
                entry.scale = media.scale;
                entry.layer = media.layer;
                screen.texts().add(entry);
                changed = true;
            }
        }
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    /** 使编号媒体在当前角度基础上旋转指定角度（归一化到 -180~180）。 */
    public static boolean rotate(ServerLevel level, ScreenInfo group, String number, double degrees) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        boolean changed = false;
        for (ScreenMedia item : screen.media()) {
            if (!item.number.equals(number)) {
                continue;
            }
            item.rotation = normalizeRotation(item.rotation + degrees);
            changed = true;
        }
        for (ScreenText item : screen.texts()) {
            if (!item.number.equals(number)) {
                continue;
            }
            item.rotation = normalizeRotation(item.rotation + degrees);
            changed = true;
        }
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    private static double normalizeRotation(double degrees) {
        double value = degrees % 360.0D;
        if (value >= 180.0D) {
            value -= 360.0D;
        } else if (value < -180.0D) {
            value += 360.0D;
        }
        return value;
    }

    /** 按角度把编号媒体移动若干坐标单位（1 单位 = 1 屏幕像素）；0° 向右，90° 向下。 */
    public static boolean nudge(ServerLevel level, ScreenInfo group, String number,
                                double angleDegrees, double distanceUnits, boolean mediaFrame) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        double distancePixels = distanceUnits;
        double widthPixels = Math.max(16.0D, group.width() * 16.0D);
        double heightPixels = Math.max(16.0D, group.height() * 16.0D);
        boolean changed = false;
        for (ScreenMedia item : screen.media()) {
            if (!item.number.equals(number)) {
                continue;
            }
            double[] moved = offset(item.centerX, item.centerY, item.rotation,
                    angleDegrees, distancePixels, mediaFrame, widthPixels, heightPixels);
            item.centerX = moved[0];
            item.centerY = moved[1];
            changed = true;
        }
        for (ScreenText item : screen.texts()) {
            if (!item.number.equals(number)) {
                continue;
            }
            double[] moved = offset(item.centerX, item.centerY, item.rotation,
                    angleDegrees, distancePixels, mediaFrame, widthPixels, heightPixels);
            item.centerX = moved[0];
            item.centerY = moved[1];
            changed = true;
        }
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    private static double[] offset(double centerX, double centerY, double rotation,
                                   double angleDegrees, double distancePixels, boolean mediaFrame,
                                   double widthPixels, double heightPixels) {
        double angle = Math.toRadians(angleDegrees + (mediaFrame ? rotation : 0.0D));
        return new double[]{
                centerX + Math.cos(angle) * distancePixels / widthPixels,
                centerY + Math.sin(angle) * distancePixels / heightPixels};
    }

    /** 把编号对应的视频 / 文本移动到新位置（同编号一起移动）。 */
    /** 把编号对应的视频 / 文本移动到新位置：只改中心坐标，旋转 / 缩放 / 图层 / 锚点等保持不变。 */
    public static boolean moveTo(ServerLevel level, ScreenInfo group, String number, String transform) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        double[] values = ScreenMedia.parseTransform(transform);
        boolean changed = false;
        for (ScreenMedia item : screen.media()) {
            if (!item.number.equals(number)) {
                continue;
            }
            item.centerX = values[0];
            item.centerY = values[1];
            changed = true;
        }
        for (ScreenText item : screen.texts()) {
            if (!item.number.equals(number)) {
                continue;
            }
            item.centerX = values[0];
            item.centerY = values[1];
            changed = true;
        }
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    /** 位置编辑器"完成"：把新的位置 / 图层 / 颜色直接套到已显示的元素上。 */
    public static boolean applyPreview(ServerLevel level, ScreenInfo group, boolean text, String number,
                                       String transform, String color, boolean outline,
                                       String outlineColor, int size) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        double[] values = ScreenMedia.parseTransform(transform);
        if (text) {
            for (ScreenText item : screen.texts()) {
                if (!item.number.equals(number)) {
                    continue;
                }
                item.centerX = values[0];
                item.centerY = values[1];
                item.rotation = values[2];
                item.scale = values[3];
                item.layer = (int) values[4];
                item.pivotX = values[5];
                item.pivotY = values[6];
                item.color = ScreenText.parseColor(color, item.color);
                item.outline = outline;
                item.outlineColor = ScreenText.parseColor(outlineColor, item.outlineColor);
                item.fontSize = Math.max(1.0D, Math.min(256.0D, size));
                screen.commitAndSync(group);
                return true;
            }
            return false;
        }
        for (ScreenMedia item : screen.media()) {
            if (!item.number.equals(number)) {
                continue;
            }
            item.centerX = values[0];
            item.centerY = values[1];
            item.rotation = values[2];
            item.scale = values[3];
            item.layer = (int) values[4];
            item.forceFill = values[7] >= 0.5D;
            screen.commitAndSync(group);
            return true;
        }
        return false;
    }

    /** 暂停 / 继续。 */
    public static boolean setPlaying(ServerLevel level, ScreenInfo group, String number, boolean playing) {
        return setPlaying(level, group, number, playing, 1.0D, 0, 1.0D);
    }

    /** 暂停 / 继续，并更新音量、传播范围和播放倍速。 */
    public static boolean setPlaying(ServerLevel level, ScreenInfo group, String number, boolean playing,
                                     double volume, int range, double speed) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        boolean changed = false;
        for (ScreenMedia item : screen.media()) {
            if (item.number.equals(number)) {
                if (playing && item.finished) {
                    item.position = 0.0D;
                    item.finished = false;
                }
                item.playing = playing;
                item.audioVolume = Math.max(0.0D, Math.min(2.0D, volume));
                if (range > 0) {
                    item.audioRange = Math.max(1, Math.min(128, range));
                }
                item.playbackSpeed = Math.max(0.05D, Math.min(4.0D, speed));
                changed = true;
            }
        }
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    /** 创建编号 source 的分身：复制全部属性状态并分配一个新编号；返回新编号，失败返回 0。 */
    public static String clone(ServerLevel level, ScreenInfo group, String source) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null || source == null || source.isEmpty()) {
            return "";
        }
        String next = java.util.UUID.randomUUID().toString();
        for (ScreenMedia media : screen.media()) {
            if (media.number.equals(source)) {
                ScreenMedia copy = media.copy();
                copy.number = next;
                copy.sourceNumber = source;
                screen.media().add(copy);
                sortMedia(screen.media());
                screen.commitAndSync(group);
                return next;
            }
        }
        for (ScreenText text : screen.texts()) {
            if (text.number.equals(source)) {
                ScreenText copy = text.copy();
                copy.number = next;
                copy.sourceNumber = source;
                screen.texts().add(copy);
                sortTexts(screen.texts());
                screen.commitAndSync(group);
                return next;
            }
        }
        return "";
    }

    /** 编号 source 当前存在的所有分身编号（按编号排序）。 */
    public static java.util.List<String> cloneIds(ServerLevel level, ScreenInfo group, String source) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null || source == null || source.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (ScreenMedia media : screen.media()) {
            if (media.sourceNumber.equals(source) && !ids.contains(media.number)) {
                ids.add(media.number);
            }
        }
        for (ScreenText text : screen.texts()) {
            if (text.sourceNumber.equals(source) && !ids.contains(text.number)) {
                ids.add(text.number);
            }
        }
        ids.sort(ScreenMediaController::compareRefs);
        return ids;
    }

    /** 读取编号元素的 transform 字符串；找不到返回 null。视频锚点固定为画面中心。 */
    public static String transformOf(ServerLevel level, ScreenInfo group, String number) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return null;
        }
        for (ScreenMedia media : screen.media()) {
            if (media.number.equals(number)) {
                return ScreenMedia.formatTransform(media.centerX, media.centerY, media.rotation,
                        media.scale, media.layer, 0.5D, 0.5D, media.forceFill);
            }
        }
        for (ScreenText text : screen.texts()) {
            if (text.number.equals(number)) {
                return ScreenMedia.formatTransform(text.centerX, text.centerY, text.rotation,
                        text.scale, text.layer, text.pivotX, text.pivotY, false);
            }
        }
        return null;
    }

    /** 两个编号元素按边框 / 锚定点判定是否接触。 */
    public static boolean touching(ServerLevel level, ScreenInfo group, String first, boolean firstAnchor,
                                   String second, boolean secondAnchor) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        Obb a = boxOf(screen, group, first);
        Obb b = boxOf(screen, group, second);
        if (a == null || b == null) {
            return false;
        }
        double[] pointA = firstAnchor ? anchorOf(screen, group, first) : null;
        double[] pointB = secondAnchor ? anchorOf(screen, group, second) : null;
        if (pointA != null && pointB != null) {
            // 两个点：位置重合（半像素容差）算接触
            double dx = pointA[0] - pointB[0];
            double dy = pointA[1] - pointB[1];
            return dx * dx + dy * dy <= 0.25D;
        }
        if (pointA != null) {
            return contains(b, pointA[0], pointA[1]);
        }
        if (pointB != null) {
            return contains(a, pointB[0], pointB[1]);
        }
        return overlaps(a, b);
    }

    /** 编号元素的边框 / 锚定点是否触碰到屏幕边缘（到达或越过边界）。 */
    public static boolean touchingEdge(ServerLevel level, ScreenInfo group, String number, boolean anchor) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        double widthPixels = Math.max(16.0D, group.width() * 16.0D);
        double heightPixels = Math.max(16.0D, group.height() * 16.0D);
        if (anchor) {
            double[] point = anchorOf(screen, group, number);
            if (point == null) {
                return false;
            }
            return point[0] <= 0.0D || point[0] >= widthPixels
                    || point[1] <= 0.0D || point[1] >= heightPixels;
        }
        Obb box = boxOf(screen, group, number);
        if (box == null) {
            return false;
        }
        // 四个角只要有一个到达或越过屏幕边界，就认为边框碰到屏幕边缘
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                double localX = box.halfWidth * sx;
                double localY = box.halfHeight * sy;
                double x = box.centerX + localX * box.cos - localY * box.sin;
                double y = box.centerY + localX * box.sin + localY * box.cos;
                if (x <= 0.0D || x >= widthPixels || y <= 0.0D || y >= heightPixels) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 锚定点在屏幕像素坐标里的位置；视频取画面中心，文本按百分比锚点在框内偏移。 */
    private static double[] anchorOf(CBScreenBlockEntity screen, ScreenInfo group, String number) {
        double widthPixels = Math.max(16.0D, group.width() * 16.0D);
        double heightPixels = Math.max(16.0D, group.height() * 16.0D);
        for (ScreenMedia media : screen.media()) {
            if (media.number.equals(number)) {
                return new double[]{media.centerX * widthPixels, media.centerY * heightPixels};
            }
        }
        for (ScreenText text : screen.texts()) {
            if (!text.number.equals(number)) {
                continue;
            }
            double[] size = textBox(text);
            double scale = Math.max(0.01D, text.scale);
            double dx = (text.pivotX - 0.5D) * size[0] * scale;
            double dy = (text.pivotY - 0.5D) * size[1] * scale;
            double radians = Math.toRadians(text.rotation);
            double cos = Math.cos(radians);
            double sin = Math.sin(radians);
            return new double[]{
                    text.centerX * widthPixels + dx * cos - dy * sin,
                    text.centerY * heightPixels + dx * sin + dy * cos};
        }
        return null;
    }

    /** 点是否落在旋转矩形内（贴边也算）。 */
    private static boolean contains(Obb box, double x, double y) {
        double dx = x - box.centerX;
        double dy = y - box.centerY;
        double localX = dx * box.cos + dy * box.sin;
        double localY = -dx * box.sin + dy * box.cos;
        return Math.abs(localX) <= box.halfWidth && Math.abs(localY) <= box.halfHeight;
    }

    /** 编号元素在屏幕像素坐标里的旋转选框；找不到返回 null。 */
    private static Obb boxOf(CBScreenBlockEntity screen, ScreenInfo group, String number) {
        double widthPixels = Math.max(16.0D, group.width() * 16.0D);
        double heightPixels = Math.max(16.0D, group.height() * 16.0D);
        for (ScreenMedia media : screen.media()) {
            if (!media.number.equals(number)) {
                continue;
            }
            double scale = Math.max(0.01D, media.scale);
            double halfWidth;
            double halfHeight;
            if (media.forceFill) {
                halfWidth = widthPixels * scale / 2.0D;
                halfHeight = heightPixels * scale / 2.0D;
            } else {
                double fit = Math.min(widthPixels / Math.max(1, media.width),
                        heightPixels / Math.max(1, media.height));
                halfWidth = media.width * fit * scale / 2.0D;
                halfHeight = media.height * fit * scale / 2.0D;
            }
            return new Obb(media.centerX * widthPixels, media.centerY * heightPixels,
                    halfWidth, halfHeight, media.rotation);
        }
        for (ScreenText text : screen.texts()) {
            if (!text.number.equals(number) || text.text == null || text.text.isEmpty()) {
                continue;
            }
            double[] size = textBox(text);
            double scale = Math.max(0.01D, text.scale);
            return new Obb(text.centerX * widthPixels, text.centerY * heightPixels,
                    size[0] * scale / 2.0D, size[1] * scale / 2.0D, text.rotation);
        }
        return null;
    }

    /**
     * 文本白框尺寸（屏幕像素，未乘缩放）。
     * <p>
     * 服务端拿不到字体度量，这里按字符估算：ASCII 约 6 个字体单位，中日韩等全角字符 9 个单位；
     * 高度按行数 × 行高（字号）。
     */
    private static double[] textBox(ScreenText text) {
        String value = text.text == null ? "" : text.text;
        String[] lines = value.split("\n", -1);
        int units = 0;
        for (String line : lines) {
            units = Math.max(units, textUnits(line));
        }
        double pixelsPerUnit = Math.max(0.01D, Math.min(256.0D, text.fontSize)) / 9.0D;
        return new double[]{units * pixelsPerUnit, lines.length * 9.0D * pixelsPerUnit};
    }

    private static int textUnits(String line) {
        int units = 0;
        for (int i = 0; i < line.length(); ) {
            int codePoint = line.codePointAt(i);
            i += Character.charCount(codePoint);
            units += codePoint < 0x80 ? 6 : 9;
        }
        return units;
    }

    /** 两个旋转矩形做分离轴检测；边刚好贴住也算接触。 */
    private static boolean overlaps(Obb a, Obb b) {
        double dx = b.centerX - a.centerX;
        double dy = b.centerY - a.centerY;
        return checkAxis(a, b, dx, dy, a.cos, a.sin)
                && checkAxis(a, b, dx, dy, -a.sin, a.cos)
                && checkAxis(a, b, dx, dy, b.cos, b.sin)
                && checkAxis(a, b, dx, dy, -b.sin, b.cos);
    }

    private static boolean checkAxis(Obb a, Obb b, double dx, double dy, double axisX, double axisY) {
        double distance = Math.abs(dx * axisX + dy * axisY);
        double extentA = a.halfWidth * Math.abs(axisX * a.cos + axisY * a.sin)
                + a.halfHeight * Math.abs(-axisX * a.sin + axisY * a.cos);
        double extentB = b.halfWidth * Math.abs(axisX * b.cos + axisY * b.sin)
                + b.halfHeight * Math.abs(-axisX * b.sin + axisY * b.cos);
        return distance <= extentA + extentB;
    }

    /** 屏幕像素坐标系里的旋转矩形（中心 + 半宽高 + 旋转）。 */
    private static final class Obb {
        final double centerX;
        final double centerY;
        final double halfWidth;
        final double halfHeight;
        final double cos;
        final double sin;

        Obb(double centerX, double centerY, double halfWidth, double halfHeight, double rotationDegrees) {
            double radians = Math.toRadians(rotationDegrees);
            this.centerX = centerX;
            this.centerY = centerY;
            this.halfWidth = Math.abs(halfWidth);
            this.halfHeight = Math.abs(halfHeight);
            this.cos = Math.cos(radians);
            this.sin = Math.sin(radians);
        }
    }

    /** 设置编号媒体的音量与播放范围；范围 0 表示静音。 */
    public static boolean setAudio(ServerLevel level, ScreenInfo group, String number, double volume, int range) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        double safeVolume = Math.max(0.0D, Math.min(2.0D, volume));
        int safeRange = Math.max(0, Math.min(128, range));
        boolean changed = false;
        for (ScreenMedia item : screen.media()) {
            if (!item.number.equals(number)) {
                continue;
            }
            if (Double.compare(item.audioVolume, safeVolume) != 0 || item.audioRange != safeRange) {
                item.audioVolume = safeVolume;
                item.audioRange = safeRange;
                changed = true;
            }
        }
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    /** 隐藏 / 显示编号媒体：只影响画面，声音照常播放；视频与文字一起处理。 */
    public static boolean setHidden(ServerLevel level, ScreenInfo group, String number, boolean hidden) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        boolean changed = false;
        for (ScreenMedia item : screen.media()) {
            if (item.number.equals(number) && item.hidden != hidden) {
                item.hidden = hidden;
                changed = true;
            }
        }
        for (ScreenText item : screen.texts()) {
            if (item.number.equals(number) && item.hidden != hidden) {
                item.hidden = hidden;
                changed = true;
            }
        }
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    /** 从屏幕上移除（不删除硬盘里的视频文件）。 */
    public static boolean remove(ServerLevel level, ScreenInfo group, String number) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        boolean changed = screen.media().removeIf(item -> item.number.equals(number));
        changed |= screen.texts().removeIf(item -> item.number.equals(number));
        if (changed) {
            screen.commitAndSync(group);
        }
        return changed;
    }

    /** 在屏幕上显示一段文本；同编号会被覆盖。 */
    public static boolean displayText(ServerLevel level, ScreenInfo group, String text, String transform,
                                      String color, boolean outline, String outlineColor,
                                      int size, String number) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        String mediaNumber = clampRef(number);
        if (mediaNumber.isEmpty()) {
            return false;
        }
        ScreenText entry = new ScreenText();
        entry.number = mediaNumber;
        String value = text == null ? "" : text;
        // 网络包用 writeUtf 限制长度，这里先截断，避免超长文本导致同步失败
        entry.text = value.length() > 1024 ? value.substring(0, 1024) : value;
        double[] values = ScreenMedia.parseTransform(transform);
        entry.centerX = values[0];
        entry.centerY = values[1];
        entry.rotation = values[2];
        entry.scale = values[3];
        entry.layer = (int) values[4];
        entry.pivotX = values[5];
        entry.pivotY = values[6];
        entry.color = ScreenText.parseColor(color, 0xFFFFFFFF);
        entry.outline = outline;
        entry.outlineColor = ScreenText.parseColor(outlineColor, 0xFF000000);
        entry.fontSize = Math.max(1.0D, Math.min(256.0D, size));
        for (ScreenText existing : screen.texts()) {
            if (existing.number.equals(mediaNumber)) {
                if (existing.sameContent(entry)) {
                    return true;
                }
                break;
            }
        }
        screen.texts().removeIf(item -> item.number.equals(mediaNumber));
        screen.texts().add(entry);
        sortTexts(screen.texts());
        screen.commitAndSync(group);
        return true;
    }

    /** 跳转到指定秒数。 */
    public static boolean seek(ServerLevel level, ScreenInfo group, String number, double seconds) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return false;
        }
        for (ScreenMedia item : screen.media()) {
            if (item.number.equals(number)) {
                double duration = item.duration();
                item.position = Math.max(0.0D, duration > 0 ? Math.min(duration, seconds) : seconds);
                item.finished = false;
                screen.commitAndSync(group);
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static ScreenMedia find(ServerLevel level, ScreenInfo group, String number) {
        CBScreenBlockEntity screen = master(level, group);
        if (screen == null) {
            return null;
        }
        for (ScreenMedia item : screen.media()) {
            if (item.number.equals(number)) {
                return item;
            }
        }
        return null;
    }

    /**
     * 组装一条「旅行者实时摄像头」媒体。
     * <p>
     * {@code videoId} 里烘焙摄像头的维度与坐标（{@code traveler:<dim>|<x>|<y>|<z>}），
     * 客户端据此每帧渲染实时画面，不需要硬盘视频文件。
     */
    public static ScreenMedia fromCamera(String name, net.minecraft.resources.ResourceLocation dimension,
                                         net.minecraft.core.BlockPos pos, String transform, String number) {
        ScreenMedia media = new ScreenMedia();
        media.number = number;
        media.videoId = "traveler:" + dimension + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
        media.name = name == null ? "" : name;
        media.format = "traveler";
        // 16:9 实时画面，客户端按这个比例摆放
        media.width = 320;
        media.height = 180;
        media.fps = 30;
        media.frames = 1;
        double[] values = ScreenMedia.parseTransform(transform);
        media.centerX = values[0];
        media.centerY = values[1];
        media.rotation = values[2];
        media.scale = values[3];
        media.layer = (int) values[4];
        media.forceFill = values[7] >= 0.5D;
        media.playing = true;
        return media;
    }

    /**
     * 用当前硬盘里的视频元数据组装一条媒体。返回 null 表示视频不存在。
     */
    @Nullable
    public static ScreenMedia fromVideo(ServerLevel level, List<ItemStack> disks, String videoId,
                                        String transform, String audioDevice, String number) {
        ScreenVideoEntry entry = null;
        String diskId = "";
        for (ItemStack disk : disks) {
            if (disk == null || !(disk.getItem() instanceof HardDriveItem)) {
                continue;
            }
            for (ScreenVideoEntry candidate : HardDriveItem.videos(disk)) {
                if (candidate.id().equals(videoId)) {
                    entry = candidate;
                    diskId = HardDriveItem.diskId(disk);
                    break;
                }
            }
            if (entry != null) {
                break;
            }
        }
        if (entry == null || diskId.isBlank()) {
            return null;
        }
        // 元数据在硬盘 NBT 里，但文件可能已经被清理掉，落盘校验一次
        if (!java.nio.file.Files.isRegularFile(HardDriveVideoStore.file(level, diskId, entry))) {
            return null;
        }
        ScreenMedia media = new ScreenMedia();
        media.number = number;
        media.videoId = entry.id();
        media.diskId = diskId;
        media.name = entry.name();
        media.format = entry.normalizedFormat();
        media.sha1 = entry.sha1();
        media.width = entry.width();
        media.height = entry.height();
        media.fps = entry.fps();
        media.frames = entry.frames();
        double[] values = ScreenMedia.parseTransform(transform);
        media.centerX = values[0];
        media.centerY = values[1];
        media.rotation = values[2];
        media.scale = values[3];
        media.layer = (int) values[4];
        media.forceFill = values[7] >= 0.5D;
        media.audioDevice = audioDevice == null ? "" : audioDevice;
        // 新放置的视频默认从 0 秒开始播放；否则 playing=false 会让服务端进度不推进，
        // 屏幕会一直停在第一帧（重复放置同一段视频时 place() 会保留原播放状态，不会重头播）。
        media.playing = true;
        media.position = 0.0D;
        return media;
    }
}
