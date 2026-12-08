package com.mcl.cbtc.media;

/** 同步给客户端的媒体快照；客户端渲染与判断播放进度都只用这份数据。 */
public record ScreenMediaView(String number, String videoId, String diskId, String name, String format,
                             String sha1, int width, int height, int fps, int frames,
                             double centerX, double centerY, double rotation, double scale, int layer,
                             boolean forceFill,
                             String audioDevice, double audioX, double audioY, double audioZ, int audioRange,
                             double audioVolume, double playbackSpeed,
                             boolean playing, double position, boolean finished, boolean hidden,
                             String sourceNumber) {

    public static ScreenMediaView of(ScreenMedia media) {
        return new ScreenMediaView(media.number, media.videoId, media.diskId, media.name,
                media.format, media.sha1, media.width, media.height, media.fps, media.frames,
                media.centerX, media.centerY, media.rotation, media.scale, media.layer, media.forceFill,
                media.audioDevice, media.audioX, media.audioY, media.audioZ, media.audioRange,
                media.audioVolume, media.playbackSpeed,
                media.playing, media.position, media.finished, media.hidden, media.sourceNumber);
    }

    public double duration() {
        return fps <= 0 ? 0.0D : frames / (double) fps;
    }

    public ScreenMediaView withPosition(double newPosition) {
        return new ScreenMediaView(number, videoId, diskId, name, format, sha1, width, height, fps, frames,
                centerX, centerY, rotation, scale, layer, forceFill,
                audioDevice, audioX, audioY, audioZ, audioRange, audioVolume, playbackSpeed,
                playing, newPosition, finished, hidden, sourceNumber);
    }
}
