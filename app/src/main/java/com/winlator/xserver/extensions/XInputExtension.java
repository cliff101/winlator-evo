package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.core.Bitmask;
import com.winlator.core.Callback;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Cursor;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.Window;
import com.winlator.xserver.WindowAttributes;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XResource;
import com.winlator.xserver.XResourceManager;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadCursor;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadValue;
import com.winlator.xserver.errors.BadWindow;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.events.Event;
import com.winlator.xserver.events.PointerWindowEvent;
import com.winlator.xserver.events.XIEnterLeaveNotify;
import com.winlator.xserver.events.XIRawButtonPressNotify;
import com.winlator.xserver.events.XIRawButtonReleaseNotify;
import com.winlator.xserver.events.XIRawKeyNotify;
import com.winlator.xserver.events.XIRawMotionNotify;
import com.winlator.xserver.requests.WindowRequests;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class XInputExtension extends Extension implements XResourceManager.OnResourceLifecycleListener {
    public static final byte MAJOR_VERSION = 2;
    public static final byte MINOR_VERSION = 1;
    public enum DeviceClass {KEY_CLASS, BUTTON_CLASS, VALUATOR_CLASS}
    public enum DeviceID {ALL_DEVICES, ALL_MASTER_DEVICES, MASTER_POINTER, MASTER_KEYBOARD}
    private static final String MASTER_POINTER_NAME = "Virtual Core Pointer";
    private static final byte POINTER_BUTTON_COUNT = 3;
    private static final byte GRAB_STATUS_SUCCESS = 0;
    private static final byte GRAB_STATUS_ALREADY_GRABBED = 1;
    private static final byte GRAB_STATUS_NOT_VIEWABLE = 3;
    private final List<XIEvent> events = new CopyOnWriteArrayList<>();
    private final Callback<XClient> onDestroyClientListener = (client) -> {
        for (int i = events.size()-1; i >= 0; i--) {
            XIEvent event = events.get(i);
            if (event.client == client) events.remove(i);
        }
    };

    public XInputExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
        xServer.windowManager.addOnResourceLifecycleListener(this);
    }

    private static abstract class ClientOpcodes {
        private static final byte GET_EXTENSION_VERSION = 1;
        private static final byte WARP_POINTER = 41;
        private static final byte CHANGE_CURSOR = 42;
        private static final byte GET_CLIENT_POINTER = 45;
        private static final byte SELECT_EVENTS = 46;
        private static final byte QUERY_VERSION = 47;
        private static final byte QUERY_DEVICE = 48;
        private static final byte GRAB_DEVICE = 51;
        private static final byte UNGRAB_DEVICE = 52;
    }

    private static class XIEvent {
        private int deviceId;
        private Window window;
        private XClient client;
        private Bitmask mask;
    }

    @Override
    public String getName() {
        return "XInputExtension";
    }

    // libXi takes all 17 XI 1 event codes from the first one, also when only XI 2 events are sent
    @Override
    public byte getEventCount() {
        return 17;
    }

    @Override
    public byte getErrorCount() {
        return 5;
    }

    // from XI 2.1 on Qt ignores wheel buttons and waits for smooth scrolling events, which are not sent here
    private short getMinorVersion() {
        return xServer.isLinuxDesktop() ? 0 : MINOR_VERSION;
    }

    private void getExtensionVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        client.skipRequest();

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeShort(MAJOR_VERSION);
            outputStream.writeShort(getMinorVersion());
            outputStream.writeByte((byte)1);
            outputStream.writePad(19);
        }
    }

    private void getClientPointer(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        inputStream.skip(4);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeByte((byte)1);
            outputStream.writeByte((byte)0);
            outputStream.writeShort((short)DeviceID.MASTER_POINTER.ordinal());
            outputStream.writePad(20);
        }
    }

    private void selectEvents(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int windowId = inputStream.readInt();
        short numMasks = inputStream.readShort();
        inputStream.skip(2);

        Window window = xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        if (numMasks == 0) throw new BadValue(numMasks);

        for (int i = 0, j; i < numMasks; i++) {
            short deviceId = inputStream.readShort();
            short maskLen = inputStream.readShort();

            Bitmask mask = new Bitmask();
            for (j = 0; j < maskLen; j++) {
                int value = inputStream.readInt();
                mask.set(value << j);
            }

            for (j = events.size()-1; j >= 0; j--) {
                XIEvent event = events.get(j);
                if (event.client == client && event.window == window && event.deviceId == deviceId) {
                    events.remove(j);
                    break;
                }
            }

            XIEvent event = new XIEvent();
            event.deviceId = deviceId;
            event.window = window;
            event.client = client;
            event.mask = mask;

            client.addOnDestroyListener(onDestroyClientListener);
            events.add(event);
        }

        inputStream.skip(client.getRemainingRequestLength());
    }

    private void queryVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        inputStream.skip(4);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeShort(MAJOR_VERSION);
            outputStream.writeShort(getMinorVersion());
            outputStream.writePad(20);
        }
    }

    private void queryDevice(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        inputStream.skip(4);

        final short numDevices = 1;
        final short numClasses = 3;

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeShort(numDevices);
            outputStream.writePad(22);

            outputStream.writeShort((short)DeviceID.MASTER_POINTER.ordinal());
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)0);
            outputStream.writeShort(numClasses);
            outputStream.writeShort((short)MASTER_POINTER_NAME.length());
            outputStream.writeByte((byte)1);
            outputStream.writeByte((byte)0);
            outputStream.writeString8(MASTER_POINTER_NAME);

            int start = outputStream.length();
            outputStream.writeShort((short)DeviceClass.BUTTON_CLASS.ordinal());
            outputStream.writeShort((short)0);
            outputStream.writeShort((short)DeviceID.MASTER_POINTER.ordinal());
            outputStream.writeShort(POINTER_BUTTON_COUNT);
            outputStream.writeInt(0);
            for (int i = 0; i < POINTER_BUTTON_COUNT; i++) outputStream.writeInt(0);
            int deviceClassLength = (outputStream.length() - start) / 4;
            outputStream.writeIntAt(start + 2, deviceClassLength);

            for (int i = 0; i < 2; i++) {
                outputStream.writeShort((short)DeviceClass.VALUATOR_CLASS.ordinal());
                outputStream.writeShort((short)11);
                outputStream.writeShort((short)DeviceID.MASTER_POINTER.ordinal());
                outputStream.writeShort((short)i);
                outputStream.writeInt(0);
                outputStream.writeFP3232(0);
                outputStream.writeFP3232(0);
                outputStream.writeFP3232(0);
                outputStream.writeInt(0);
                outputStream.writeByte((byte)0);
                outputStream.writePad(3);
            }

            short deviceInfoLength = (short)((outputStream.length() - 32) / 4);
            outputStream.writeIntAt(4, deviceInfoLength);
        }
    }

    // the grabbing client gets the core pointer events, which XI2 clients handle as well
    private void grabDevice(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int windowId = inputStream.readInt();
        inputStream.skip(12);
        boolean ownerEvents = inputStream.readByte() == 1;
        inputStream.skip(1);
        short maskLen = inputStream.readShort();
        int mask = maskLen > 0 ? inputStream.readInt() : 0;
        inputStream.skip(client.getRemainingRequestLength());

        Window window = xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        Bitmask eventMask = new Bitmask();
        if ((mask & (1<<4)) != 0) eventMask.set(Event.BUTTON_PRESS);
        if ((mask & (1<<5)) != 0) eventMask.set(Event.BUTTON_RELEASE);
        if ((mask & (1<<6)) != 0) eventMask.set(Event.POINTER_MOTION);
        if ((mask & (1<<XIEnterLeaveNotify.ENTER)) != 0) eventMask.set(Event.ENTER_WINDOW);
        if ((mask & (1<<XIEnterLeaveNotify.LEAVE)) != 0) eventMask.set(Event.LEAVE_WINDOW);

        byte status;
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.INPUT_DEVICE)) {
            if (xServer.grabManager.getWindow() != null && xServer.grabManager.getClient() != client) {
                status = GRAB_STATUS_ALREADY_GRABBED;
            }
            else if (window.getMapState() != Window.MapState.VIEWABLE) {
                status = GRAB_STATUS_NOT_VIEWABLE;
            }
            else {
                status = GRAB_STATUS_SUCCESS;
                xServer.grabManager.activatePointerGrab(window, ownerEvents, eventMask, client);
            }
        }

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeByte(status);
            outputStream.writePad(23);
        }
    }

    private void warpPointer(XClient client, XInputStream inputStream, XOutputStream outputStream) {
        int srcWindowId = inputStream.readInt();
        int dstWindowId = inputStream.readInt();
        short srcX = (short)(inputStream.readInt() >> 16);
        short srcY = (short)(inputStream.readInt() >> 16);
        short srcWidth = inputStream.readShort();
        short srcHeight = inputStream.readShort();
        short dstX = (short)(inputStream.readInt() >> 16);
        short dstY = (short)(inputStream.readInt() >> 16);
        inputStream.skip(4);
        if (xServer.isRelativeMouseMovementThroughWine()) return;

        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.INPUT_DEVICE)) {
            Window srcWindow = xServer.windowManager.getWindow(srcWindowId);
            Window dstWindow = xServer.windowManager.getWindow(dstWindowId);
            WindowRequests.warpPointer(xServer, srcWindow, dstWindow, srcX, srcY, srcWidth, srcHeight, dstX, dstY);
        }
    }

    private void changeCursor(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        int windowId = inputStream.readInt();
        int cursorId = inputStream.readInt();
        inputStream.skip(4);

        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.CURSOR_MANAGER)) {
            Window window = xServer.windowManager.getWindow(windowId);
            if (window == null) throw new BadWindow(windowId);
            Cursor cursor = null;
            if (cursorId != 0 && (cursor = xServer.cursorManager.getCursor(cursorId)) == null) throw new BadCursor(cursorId);
            window.attributes.setCursor(cursor);
            xServer.windowManager.triggerOnUpdateWindowAttributes(window, new Bitmask(WindowAttributes.FLAG_CURSOR));
        }
    }

    private void ungrabDevice(XClient client, XInputStream inputStream, XOutputStream outputStream) {
        inputStream.skip(8);
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.INPUT_DEVICE)) {
            if (xServer.grabManager.getWindow() != null && xServer.grabManager.getClient() == client) {
                xServer.grabManager.deactivatePointerGrab();
            }
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        switch (opcode) {
            case ClientOpcodes.GET_EXTENSION_VERSION:
                getExtensionVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_CLIENT_POINTER:
                getClientPointer(client, inputStream, outputStream);
                break;
            case ClientOpcodes.WARP_POINTER:
                warpPointer(client, inputStream, outputStream);
                break;
            case ClientOpcodes.CHANGE_CURSOR:
                changeCursor(client, inputStream, outputStream);
                break;
            case ClientOpcodes.SELECT_EVENTS:
                selectEvents(client, inputStream, outputStream);
                break;
            case ClientOpcodes.QUERY_VERSION:
                queryVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.QUERY_DEVICE:
                queryDevice(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GRAB_DEVICE:
                grabDevice(client, inputStream, outputStream);
                break;
            case ClientOpcodes.UNGRAB_DEVICE:
                ungrabDevice(client, inputStream, outputStream);
                break;
            default:
                throw new BadImplementation();
        }
    }

    private boolean isValidDeviceId(int deviceId) {
        return deviceId == DeviceID.MASTER_POINTER.ordinal() ||
               deviceId == DeviceID.ALL_DEVICES.ordinal() ||
               deviceId == DeviceID.ALL_MASTER_DEVICES.ordinal();
    }

    public void sendRawButtonState(int buttonCode, boolean pressed) {
        int mask = pressed ? (1<<XIRawButtonPressNotify.RAW_BUTTON_PRESS) : (1<<XIRawButtonReleaseNotify.RAW_BUTTON_RELEASE);

        for (XIEvent event : events) {
            if (isValidDeviceId(event.deviceId) && event.mask.isSet(mask)) {
                if (pressed) {
                    event.client.sendEvent(new XIRawButtonPressNotify(this, (short)DeviceID.MASTER_POINTER.ordinal(), buttonCode));
                }
                else event.client.sendEvent(new XIRawButtonReleaseNotify(this, (short)DeviceID.MASTER_POINTER.ordinal(), buttonCode));
            }
        }
    }

    public void sendRawKeyState(int keycode, boolean pressed) {
        int mask = 1<<(pressed ? XIRawKeyNotify.RAW_KEY_PRESS : XIRawKeyNotify.RAW_KEY_RELEASE);

        for (XIEvent event : events) {
            boolean keyboardDevice = event.deviceId == DeviceID.MASTER_KEYBOARD.ordinal() || event.deviceId == DeviceID.ALL_DEVICES.ordinal() ||
                                     event.deviceId == DeviceID.ALL_MASTER_DEVICES.ordinal();
            if (keyboardDevice && event.mask.isSet(mask)) {
                event.client.sendEvent(new XIRawKeyNotify(this, (short)DeviceID.MASTER_KEYBOARD.ordinal(), keycode, pressed));
            }
        }
    }

    public void sendRawMotion(float dx, float dy) {
        final int mask = 1<<XIRawMotionNotify.RAW_MOTION;
        final int valuatorMask = 1 | 2;

        for (XIEvent event : events) {
            if (isValidDeviceId(event.deviceId) && event.mask.isSet(mask)) {
                event.client.sendEvent(new XIRawMotionNotify(this, (short)DeviceID.MASTER_POINTER.ordinal(), new float[]{dx, dy}, valuatorMask));
            }
        }
    }

    public void sendEnterLeave(boolean enter, PointerWindowEvent.Detail detail, PointerWindowEvent.Mode mode, Window window, Window child, short rootX, short rootY, short eventX, short eventY, boolean focus, XClient grabClient) {
        byte type = enter ? XIEnterLeaveNotify.ENTER : XIEnterLeaveNotify.LEAVE;
        ArrayList<XClient> clients = new ArrayList<>();

        for (XIEvent event : events) {
            if (event.window == window && isValidDeviceId(event.deviceId) && event.mask.isSet(1<<type) &&
                (grabClient == null || event.client == grabClient) && !clients.contains(event.client)) {
                clients.add(event.client);
            }
        }
        if (clients.isEmpty()) return;

        int buttons = 0;
        for (Pointer.Button button : Pointer.Button.values()) {
            if (xServer.pointer.isButtonPressed(button)) buttons |= 1<<button.code();
        }
        int modifiers = xServer.keyboard.getModifiersMask().getBits() & 0xff;

        for (XClient client : clients) {
            client.sendEvent(new XIEnterLeaveNotify(this, type, (short)DeviceID.MASTER_POINTER.ordinal(), mode, detail, xServer.windowManager.rootWindow, window, child, rootX, rootY, eventX, eventY, focus, modifiers, buttons));
        }
    }

    @Override
    public void onFreeResource(XResource resource) {
        if (resource instanceof Window) {
            for (int i = events.size()-1; i >= 0; i--) {
                XIEvent event = events.get(i);
                if (event.window == resource) events.remove(i);
            }
        }
    }
}
