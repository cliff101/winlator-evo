package com.winlator.xserver.events;

import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.extensions.XInputExtension;

import java.io.IOException;

public class XIRawKeyNotify extends Event {
    public static final byte RAW_KEY_PRESS = 13;
    public static final byte RAW_KEY_RELEASE = 14;
    private final XInputExtension xInputExtension;
    private final short deviceId;
    private final int keycode;
    private final boolean pressed;

    public XIRawKeyNotify(XInputExtension xInputExtension, short deviceId, int keycode, boolean pressed) {
        super(GENERIC_EVENT_ID);
        this.xInputExtension = xInputExtension;
        this.deviceId = deviceId;
        this.keycode = keycode;
        this.pressed = pressed;
    }

    @Override
    public void send(short sequenceNumber, XOutputStream outputStream) throws IOException {
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(code);
            outputStream.writeByte(xInputExtension.getMajorOpcode());
            outputStream.writeShort(sequenceNumber);
            outputStream.writeInt(0);
            outputStream.writeShort(pressed ? RAW_KEY_PRESS : RAW_KEY_RELEASE);
            outputStream.writeShort(deviceId);
            outputStream.writeInt((int)System.currentTimeMillis());
            outputStream.writeInt(keycode);
            outputStream.writeShort(deviceId);
            outputStream.writeShort((short)0);
            outputStream.writeInt(0);
            outputStream.writePad(4);
        }
    }
}
