package com.winlator.mediacodec;

import com.winlator.xconnector.ConnectedClient;
import com.winlator.xconnector.RequestHandler;
import com.winlator.xconnector.XConnectorEpoll;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;

public class MediaCodecRequestHandler implements RequestHandler {
    @Override
    public boolean handleRequest(ConnectedClient client) throws IOException {
        VideoEncoder encoder = (VideoEncoder)client.getTag();
        XInputStream inputStream = client.getInputStream();
        XOutputStream outputStream = client.getOutputStream();

        if (inputStream.available() < 5) return false;
        byte requestCode = inputStream.readByte();
        int requestLength = inputStream.readInt();
        if (inputStream.available() < requestLength) return false;

        switch (requestCode) {
            case RequestCodes.CONFIGURE: {
                int width = inputStream.readInt();
                int height = inputStream.readInt();
                int frameRateNum = inputStream.readInt();
                int frameRateDen = inputStream.readInt();
                int bitrate = inputStream.readInt();
                inputStream.skip(requestLength - 20);

                int fd = encoder.configure(width, height, frameRateNum, frameRateDen, bitrate);
                try (XStreamLock lock = outputStream.lock()) {
                    outputStream.writeByte((byte)(fd >= 0 ? 0 : 1));
                    if (fd >= 0) outputStream.setAncillaryFd(fd);
                }
                finally {
                    if (fd >= 0) XConnectorEpoll.closeFd(fd);
                }
                break;
            }
            case RequestCodes.ENCODE: {
                long frameNumber = inputStream.readLong();
                int flags = inputStream.readInt();
                ArrayList<VideoEncoder.Packet> packets = encoder.encode(frameNumber, flags);
                ByteBuffer packetData = encoder.getPacketData();

                try (XStreamLock lock = outputStream.lock()) {
                    outputStream.writeInt(packets.size());
                    for (VideoEncoder.Packet packet : packets) {
                        outputStream.writeLong(packet.frameNumber);
                        outputStream.writeInt(packet.flags);
                        outputStream.writeInt(packet.size);
                        packetData.limit(packet.offset + packet.size).position(packet.offset);
                        outputStream.write(packetData);
                    }
                }
                break;
            }
            case RequestCodes.SET_BITRATE:
                encoder.setBitrate(inputStream.readInt());
                break;
            default:
                inputStream.skip(requestLength);
                break;
        }
        return true;
    }
}
