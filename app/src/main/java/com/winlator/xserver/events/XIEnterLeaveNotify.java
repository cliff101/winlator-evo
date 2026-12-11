package com.winlator.xserver.events;

import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Window;
import com.winlator.xserver.extensions.XInputExtension;

import java.io.IOException;

public class XIEnterLeaveNotify extends Event {
    public static final byte ENTER = 7;
    public static final byte LEAVE = 8;
    private final XInputExtension xInputExtension;
    private final byte type;
    private final short deviceId;
    private final int timestamp;
    private final PointerWindowEvent.Mode mode;
    private final PointerWindowEvent.Detail detail;
    private final Window root;
    private final Window event;
    private final Window child;
    private final short rootX;
    private final short rootY;
    private final short eventX;
    private final short eventY;
    private final boolean focus;
    private final int modifiers;
    private final int buttons;

    public XIEnterLeaveNotify(XInputExtension xInputExtension, byte type, short deviceId, PointerWindowEvent.Mode mode, PointerWindowEvent.Detail detail, Window root, Window event, Window child, short rootX, short rootY, short eventX, short eventY, boolean focus, int modifiers, int buttons) {
        super(GENERIC_EVENT_ID);
        this.xInputExtension = xInputExtension;
        this.type = type;
        this.deviceId = deviceId;
        this.timestamp = (int)System.currentTimeMillis();
        this.mode = mode;
        this.detail = detail;
        this.root = root;
        this.event = event;
        this.child = child;
        this.rootX = rootX;
        this.rootY = rootY;
        this.eventX = eventX;
        this.eventY = eventY;
        this.focus = focus;
        this.modifiers = modifiers;
        this.buttons = buttons;
    }

    @Override
    public void send(short sequenceNumber, XOutputStream outputStream) throws IOException {
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(code);
            outputStream.writeByte(xInputExtension.getMajorOpcode());
            outputStream.writeShort(sequenceNumber);
            outputStream.writeInt(11);
            outputStream.writeShort(type);
            outputStream.writeShort(deviceId);
            outputStream.writeInt(timestamp);
            outputStream.writeShort(deviceId);
            outputStream.writeByte((byte)mode.ordinal());
            outputStream.writeByte((byte)detail.ordinal());
            outputStream.writeInt(root.id);
            outputStream.writeInt(event.id);
            outputStream.writeInt(child != null ? child.id : 0);
            outputStream.writeInt(rootX << 16);
            outputStream.writeInt(rootY << 16);
            outputStream.writeInt(eventX << 16);
            outputStream.writeInt(eventY << 16);
            outputStream.writeByte((byte)1);
            outputStream.writeByte((byte)(focus ? 1 : 0));
            outputStream.writeShort((short)1);
            outputStream.writeInt(modifiers);
            outputStream.writeInt(0);
            outputStream.writeInt(0);
            outputStream.writeInt(modifiers);
            outputStream.writeInt(0);
            outputStream.writeInt(buttons);
        }
    }
}
