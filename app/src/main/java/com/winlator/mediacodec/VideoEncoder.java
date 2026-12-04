package com.winlator.mediacodec;

import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Bundle;

import com.winlator.sysvshm.SysVSharedMemory;
import com.winlator.xconnector.XConnectorEpoll;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;

public class VideoEncoder {
    public static final int FLAG_KEYFRAME = 1;
    private static final long TIMEOUT_US = 100000;
    private static final int KEYFRAME_INTERVAL_SECONDS = 2;
    private final MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
    private final ArrayList<Packet> packets = new ArrayList<>();
    private ByteBuffer packetData = ByteBuffer.allocateDirect(1 << 20);
    private MediaCodec codec;
    private ByteBuffer frameBuffer;
    private int frameSize;
    private int width;
    private int height;
    private long frameDurationUs;
    private byte[] codecConfig;

    public static class Packet {
        public final long frameNumber;
        public final int flags;
        public final int offset;
        public final int size;

        private Packet(long frameNumber, int flags, int offset, int size) {
            this.frameNumber = frameNumber;
            this.flags = flags;
            this.offset = offset;
            this.size = size;
        }
    }

    public int configure(int width, int height, int frameRateNum, int frameRateDen, int bitrate) {
        release();
        if (width <= 0 || height <= 0 || frameRateNum <= 0 || frameRateDen <= 0) return -1;

        this.width = width;
        this.height = height;
        frameSize = width * height * 3 / 2;
        frameDurationUs = 1000000L * frameRateDen / frameRateNum;

        try {
            MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            format.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, Math.max(1, frameRateNum / frameRateDen));
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, KEYFRAME_INTERVAL_SECONDS);
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);
            format.setInteger(MediaFormat.KEY_LATENCY, 1);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) format.setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1);

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
        }
        catch (IOException | RuntimeException e) {
            release();
            return -1;
        }

        int fd = SysVSharedMemory.createMemoryFd("mediacodec-frame", frameSize);
        if (fd >= 0) frameBuffer = SysVSharedMemory.mapSHMSegment(fd, frameSize, 0, false);
        if (frameBuffer == null) {
            if (fd >= 0) XConnectorEpoll.closeFd(fd);
            release();
            return -1;
        }
        return fd;
    }

    public void setBitrate(int bitrate) {
        if (codec == null) return;
        Bundle params = new Bundle();
        params.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bitrate);
        codec.setParameters(params);
    }

    public ArrayList<Packet> encode(long frameNumber, int flags) {
        packets.clear();
        packetData.clear();
        if (codec == null) return packets;

        try {
            if ((flags & FLAG_KEYFRAME) != 0) {
                Bundle params = new Bundle();
                params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
                codec.setParameters(params);
            }

            int index = codec.dequeueInputBuffer(TIMEOUT_US);
            if (index >= 0) {
                try {
                    Image image = codec.getInputImage(index);
                    if (image != null) copyFrame(image);
                }
                finally {
                    codec.queueInputBuffer(index, 0, frameSize, frameNumber * frameDurationUs, 0);
                }
            }
            receivePackets(frameNumber * frameDurationUs);
        }
        catch (RuntimeException e) {
            packets.clear();
        }
        packetData.flip();
        return packets;
    }

    public ByteBuffer getPacketData() {
        return packetData;
    }

    private void receivePackets(long presentationTimeUs) {
        long deadline = System.nanoTime() + TIMEOUT_US * 1000;
        while (System.nanoTime() < deadline) {
            int index = codec.dequeueOutputBuffer(bufferInfo, 10000);
            if (index < 0) continue;

            ByteBuffer data = codec.getOutputBuffer(index);
            boolean codecConfigData = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
            boolean keyframe = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
            long timeUs = bufferInfo.presentationTimeUs;

            if (data != null) {
                data.position(bufferInfo.offset).limit(bufferInfo.offset + bufferInfo.size);
                if (codecConfigData) {
                    codecConfig = new byte[bufferInfo.size];
                    data.get(codecConfig);
                }
                else {
                    int offset = packetData.position();
                    boolean addConfig = keyframe && codecConfig != null && !startsWithSPS(data);
                    reservePacketData((addConfig ? codecConfig.length : 0) + data.remaining());
                    if (addConfig) packetData.put(codecConfig);
                    packetData.put(data);
                    packets.add(new Packet(timeUs / frameDurationUs, keyframe ? FLAG_KEYFRAME : 0, offset, packetData.position() - offset));
                }
            }
            codec.releaseOutputBuffer(index, false);
            if (!codecConfigData && timeUs >= presentationTimeUs) break;
        }
    }

    private void reservePacketData(int size) {
        if (packetData.remaining() >= size) return;
        ByteBuffer newData = ByteBuffer.allocateDirect(Math.max(packetData.capacity() * 2, packetData.position() + size));
        packetData.flip();
        newData.put(packetData);
        packetData = newData;
    }

    private static boolean startsWithSPS(ByteBuffer data) {
        int position = data.position();
        int start = data.remaining() > 4 && data.get(position + 2) == 1 ? position + 3 : position + 4;
        return start < data.limit() && (data.get(start) & 0x1f) == 7;
    }

    private void copyFrame(Image image) {
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer lumaPlane = planes[0].getBuffer();
        int lumaStride = planes[0].getRowStride();

        for (int row = 0; row < height; row++) {
            frameBuffer.limit(row * width + width).position(row * width);
            lumaPlane.position(row * lumaStride);
            lumaPlane.put(frameBuffer);
        }
        frameBuffer.clear();

        ByteBuffer uPlane = planes[1].getBuffer();
        ByteBuffer vPlane = planes[2].getBuffer();
        int uStride = planes[1].getRowStride();
        int vStride = planes[2].getRowStride();
        int uPixelStride = planes[1].getPixelStride();
        int vPixelStride = planes[2].getPixelStride();
        int chromaOffset = width * height;

        if (isSemiPlanar(uPlane, vPlane, uPixelStride, vPixelStride)) {
            int lastRow = height / 2 - 1;
            for (int row = 0; row <= lastRow; row++) {
                int src = chromaOffset + row * width;
                int length = row < lastRow ? width : width - 1;
                frameBuffer.limit(src + length).position(src);
                uPlane.position(row * uStride);
                uPlane.put(frameBuffer);
            }
            frameBuffer.clear();
            vPlane.put(lastRow * vStride + (width / 2 - 1) * 2, frameBuffer.get(chromaOffset + lastRow * width + width - 1));
            return;
        }

        for (int row = 0; row < height / 2; row++) {
            int src = chromaOffset + row * width;
            for (int col = 0; col < width / 2; col++) {
                uPlane.put(row * uStride + col * uPixelStride, frameBuffer.get(src + col * 2));
                vPlane.put(row * vStride + col * vPixelStride, frameBuffer.get(src + col * 2 + 1));
            }
        }
    }

    private static boolean isSemiPlanar(ByteBuffer uPlane, ByteBuffer vPlane, int uPixelStride, int vPixelStride) {
        if (uPixelStride != 2 || vPixelStride != 2 || uPlane.capacity() < 2) return false;
        byte u1 = uPlane.get(1);
        byte v0 = vPlane.get(0);
        uPlane.put(1, (byte)~v0);
        boolean interleaved = vPlane.get(0) == (byte)~v0;
        uPlane.put(1, u1);
        return interleaved;
    }

    public void release() {
        if (codec != null) {
            try {
                codec.stop();
            }
            catch (RuntimeException e) {}
            codec.release();
            codec = null;
        }

        if (frameBuffer != null) {
            SysVSharedMemory.unmapSHMSegment(frameBuffer, frameSize);
            frameBuffer = null;
        }
        codecConfig = null;
    }
}
