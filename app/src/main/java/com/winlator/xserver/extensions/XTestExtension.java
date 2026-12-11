package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Cursor;
import com.winlator.xserver.Keyboard;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.Window;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadValue;
import com.winlator.xserver.errors.BadWindow;
import com.winlator.xserver.errors.XRequestError;

import java.io.IOException;

public class XTestExtension extends Extension {
    public static final byte MAJOR_VERSION = 2;
    public static final short MINOR_VERSION = 2;
    private static final byte KEY_PRESS = 2;
    private static final byte KEY_RELEASE = 3;
    private static final byte BUTTON_PRESS = 4;
    private static final byte BUTTON_RELEASE = 5;
    private static final byte MOTION_NOTIFY = 6;

    private static abstract class ClientOpcodes {
        private static final byte GET_VERSION = 0;
        private static final byte COMPARE_CURSOR = 1;
        private static final byte FAKE_INPUT = 2;
        private static final byte GRAB_CONTROL = 3;
    }

    public XTestExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
    }

    @Override
    public String getName() {
        return "XTEST";
    }

    @Override
    public byte getEventCount() {
        return 0;
    }

    @Override
    public byte getErrorCount() {
        return 0;
    }

    private void getVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte(MAJOR_VERSION);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeShort(MINOR_VERSION);
            outputStream.writePad(22);
        }
    }

    private void compareCursor(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int windowId = inputStream.readInt();
        int cursorId = inputStream.readInt();
        boolean same;

        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.CURSOR_MANAGER)) {
            Window window = xServer.windowManager.getWindow(windowId);
            if (window == null) throw new BadWindow(windowId);
            Cursor cursor = window.attributes.getCursor();
            same = cursorId == 0 ? cursor == null : cursor != null && cursor.id == cursorId;
        }

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)(same ? 1 : 0));
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writePad(24);
        }
    }

    private void fakeInput(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        byte type = inputStream.readByte();
        int detail = inputStream.readByte() & 0xff;
        inputStream.skip(18);
        short rootX = inputStream.readShort();
        short rootY = inputStream.readShort();
        inputStream.skip(8);

        switch (type) {
            case KEY_PRESS:
            case KEY_RELEASE:
                if (detail < Keyboard.MIN_KEYCODE || detail > Byte.MAX_VALUE) throw new BadValue(detail);
                try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.INPUT_DEVICE)) {
                    if (type == KEY_PRESS) xServer.keyboard.setKeyPress((byte)detail, 0);
                    else xServer.keyboard.setKeyRelease((byte)detail);
                }
                break;
            case BUTTON_PRESS:
            case BUTTON_RELEASE:
                if (detail < 1 || detail > Pointer.MAX_BUTTONS) throw new BadValue(detail);
                Pointer.Button button = Pointer.Button.values()[detail - 1];
                if (type == BUTTON_PRESS) xServer.injectPointerButtonPress(button);
                else xServer.injectPointerButtonRelease(button);
                break;
            case MOTION_NOTIFY:
                if (detail != 0) xServer.injectPointerMoveDelta(rootX, rootY);
                else xServer.injectPointerMove(rootX, rootY);
                break;
            default:
                throw new BadValue(type);
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        switch (opcode) {
            case ClientOpcodes.GET_VERSION:
                getVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.COMPARE_CURSOR:
                compareCursor(client, inputStream, outputStream);
                break;
            case ClientOpcodes.FAKE_INPUT:
                fakeInput(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GRAB_CONTROL:
                client.skipRequest();
                break;
            default:
                throw new BadImplementation();
        }
    }
}
