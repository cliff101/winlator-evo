package com.winlator.xserver.requests;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.core.Bitmask;
import com.winlator.xserver.ClientOpcodes;
import com.winlator.xserver.GrabManager;
import com.winlator.xserver.Window;
import com.winlator.xserver.XClient;
import com.winlator.xserver.errors.BadWindow;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.extensions.RecordExtension;

import java.io.IOException;

public abstract class GrabRequests {
    private enum Status {SUCCESS, ALREADY_GRABBED, INVALID_TIME, NOT_VIEWABLE, FROZEN}

    public static void grabPointer(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        if (client.xServer.isRelativeMouseMovementThroughWine()) {
            client.skipRequest();
            try (XStreamLock lock = outputStream.lock()) {
                outputStream.writeByte(RESPONSE_CODE_SUCCESS);
                outputStream.writeByte((byte)Status.ALREADY_GRABBED.ordinal());
                outputStream.writeShort(client.getSequenceNumber());
                outputStream.writeInt(0);
                outputStream.writePad(24);
            }
            return;
        }

        boolean ownerEvents = client.getRequestData() == 1;
        int windowId = inputStream.readInt();
        Window window = client.xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        Bitmask eventMask = new Bitmask(inputStream.readShort());
        inputStream.skip(2);
        // Wine confines the pointer to the window of ClipCursor, which Windows containers have never enforced
        Window confineTo = client.xServer.isLinuxDesktop() ? client.xServer.windowManager.getWindow(inputStream.readInt()) : null;
        inputStream.skip(client.getRemainingRequestLength());

        Status status;
        if (client.xServer.grabManager.getWindow() != null && client.xServer.grabManager.getClient() != client) {
            status = Status.ALREADY_GRABBED;
        }
        else if (window.getMapState() != Window.MapState.VIEWABLE || (confineTo != null && confineTo.getMapState() != Window.MapState.VIEWABLE)) {
            status = Status.NOT_VIEWABLE;
        }
        else {
            status = Status.SUCCESS;
            client.xServer.grabManager.activatePointerGrab(window, ownerEvents, eventMask, client);
            client.xServer.grabManager.setConfineTo(confineTo);
            if (confineTo != null) client.xServer.movePointer(client.xServer.pointer.getX(), client.xServer.pointer.getY());
        }

        RecordExtension recordExtension = client.xServer.getExtension(RecordExtension.class);
        if (recordExtension != null) recordExtension.recordRequest(client, ClientOpcodes.GRAB_POINTER, (byte)(ownerEvents ? 1 : 0), windowId, eventMask.getBits(), confineTo != null ? confineTo.id : 0, 0, 0);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)status.ordinal());
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writePad(24);
        }
    }

    public static void grabKeyboard(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        boolean ownerEvents = client.getRequestData() == 1;
        int windowId = inputStream.readInt();
        inputStream.skip(8);
        Window window = client.xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        // Windows containers keep the keyboard with the focus window as they always have
        GrabManager grabManager = client.xServer.grabManager;
        Status status = Status.SUCCESS;
        if (client.xServer.isLinuxDesktop()) {
            if (grabManager.getKeyboardGrabWindow() != null && grabManager.getKeyboardGrabClient() != client) {
                status = Status.ALREADY_GRABBED;
            }
            else if (window.getMapState() != Window.MapState.VIEWABLE) {
                status = Status.NOT_VIEWABLE;
            }
            else grabManager.activateKeyboardGrab(window, client, ownerEvents, (byte)0);
        }

        RecordExtension recordExtension = client.xServer.getExtension(RecordExtension.class);
        if (recordExtension != null) recordExtension.recordRequest(client, ClientOpcodes.GRAB_KEYBOARD, (byte)(ownerEvents ? 1 : 0), windowId, 0, 0);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)status.ordinal());
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writePad(24);
        }
    }

    public static void ungrabKeyboard(XClient client, XInputStream inputStream, XOutputStream outputStream) {
        inputStream.skip(4);
        if (client.xServer.grabManager.getKeyboardGrabClient() == client) client.xServer.grabManager.deactivateKeyboardGrab();
        RecordExtension recordExtension = client.xServer.getExtension(RecordExtension.class);
        if (recordExtension != null) recordExtension.recordRequest(client, ClientOpcodes.UNGRAB_KEYBOARD, (byte)0, 0);
    }

    public static void grabKey(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        boolean ownerEvents = client.getRequestData() == 1;
        int windowId = inputStream.readInt();
        int modifiers = inputStream.readShort() & 0xffff;
        byte key = inputStream.readByte();
        inputStream.skip(5);

        Window window = client.xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);
        if (client.xServer.isLinuxDesktop()) client.xServer.grabManager.addPassiveKeyGrab(new GrabManager.PassiveKeyGrab(client, window, key, modifiers, ownerEvents));
    }

    public static void ungrabKey(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        byte key = client.getRequestData();
        int windowId = inputStream.readInt();
        int modifiers = inputStream.readShort() & 0xffff;
        inputStream.skip(2);

        Window window = client.xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);
        client.xServer.grabManager.removePassiveKeyGrabs(client, window, key, modifiers);
    }

    public static void ungrabPointer(XClient client, XInputStream inputStream, XOutputStream outputStream) {
        inputStream.skip(4);
        GrabManager grabManager = client.xServer.grabManager;
        // a Linux desktop releases only the client's own grab, Windows containers release any as they always have
        if (!client.xServer.isLinuxDesktop() || grabManager.getClient() == client) grabManager.deactivatePointerGrab();
        RecordExtension recordExtension = client.xServer.getExtension(RecordExtension.class);
        if (recordExtension != null) recordExtension.recordRequest(client, ClientOpcodes.UNGRAB_POINTER, (byte)0, 0);
    }

    public static void grabButton(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        boolean ownerEvents = client.getRequestData() == 1;
        int windowId = inputStream.readInt();
        Bitmask eventMask = new Bitmask(inputStream.readShort());
        boolean synchronous = inputStream.readByte() == 0;
        inputStream.skip(9);
        byte button = inputStream.readByte();
        inputStream.skip(1);
        int modifiers = inputStream.readShort() & 0xffff;

        Window window = client.xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);
        client.xServer.grabManager.addPassiveGrab(new GrabManager.PassiveGrab(client, window, button, modifiers, ownerEvents, eventMask, synchronous));
    }

    public static void ungrabButton(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        byte button = client.getRequestData();
        int windowId = inputStream.readInt();
        int modifiers = inputStream.readShort() & 0xffff;
        inputStream.skip(2);

        Window window = client.xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);
        client.xServer.grabManager.removePassiveGrabs(client, window, button, modifiers);
    }

    public static void allowEvents(XClient client, XInputStream inputStream, XOutputStream outputStream) {
        byte mode = client.getRequestData();
        inputStream.skip(4);
        client.xServer.grabManager.allowEvents(client, mode);
    }
}
