package com.winlator.xserver.events;

import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;

import java.io.IOException;

public class RawEvent extends Event {
    private final byte[] data;

    public RawEvent(byte[] data) {
        super(data[0]);
        this.data = data;
    }

    public byte[] getData() {
        return data;
    }

    // as sent with SendEvent: marked as such and numbered for the receiving client
    @Override
    public void send(short sequenceNumber, XOutputStream outputStream) throws IOException {
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte((byte)(data[0] | 0x80));
            outputStream.writeByte(data[1]);
            outputStream.writeShort(sequenceNumber);
            outputStream.write(data, 4, data.length - 4);
        }
    }
}
