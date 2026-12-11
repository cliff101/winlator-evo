package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.core.Callback;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.SelectionManager;
import com.winlator.xserver.Window;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XResource;
import com.winlator.xserver.XResourceManager;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadWindow;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.events.Event;

import java.io.IOException;
import java.util.ArrayList;

public class XFixesExtension extends Extension implements SelectionManager.OnSelectionChangeListener, XResourceManager.OnResourceLifecycleListener {
    public static final int MAJOR_VERSION = 5;
    public static final int MINOR_VERSION = 0;
    private final ArrayList<SelectionInput> selectionInputs = new ArrayList<>();
    private final Callback<XClient> onClientDestroy = this::removeSelectionInputs;

    private static abstract class ClientOpcodes {
        private static final byte QUERY_VERSION = 0;
        private static final byte CHANGE_SAVE_SET = 1;
        private static final byte SELECT_SELECTION_INPUT = 2;
        private static final byte SELECT_CURSOR_INPUT = 3;
        private static final byte SET_CURSOR_NAME = 23;
        private static final byte HIDE_CURSOR = 29;
        private static final byte SHOW_CURSOR = 30;
    }

    private static class SelectionInput {
        private final XClient client;
        private final Window window;
        private final int selection;
        private final int eventMask;

        private SelectionInput(XClient client, Window window, int selection, int eventMask) {
            this.client = client;
            this.window = window;
            this.selection = selection;
            this.eventMask = eventMask;
        }
    }

    private static class SelectionNotify extends Event {
        private final byte subtype;
        private final int window;
        private final int owner;
        private final int selection;
        private final int timestamp;

        private SelectionNotify(int code, int subtype, int window, int owner, int selection, int timestamp) {
            super(code);
            this.subtype = (byte)subtype;
            this.window = window;
            this.owner = owner;
            this.selection = selection;
            this.timestamp = timestamp;
        }

        @Override
        public void send(short sequenceNumber, XOutputStream outputStream) throws IOException {
            try (XStreamLock lock = outputStream.lock()) {
                outputStream.writeByte(code);
                outputStream.writeByte(subtype);
                outputStream.writeShort(sequenceNumber);
                outputStream.writeInt(window);
                outputStream.writeInt(owner);
                outputStream.writeInt(selection);
                outputStream.writeInt(timestamp);
                outputStream.writeInt(timestamp);
                outputStream.writePad(8);
            }
        }
    }

    public XFixesExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
        xServer.selectionManager.addOnSelectionChangeListener(this);
        xServer.windowManager.addOnResourceLifecycleListener(this);
    }

    @Override
    public void onFreeResource(XResource resource) {
        if (!(resource instanceof Window)) return;
        synchronized (selectionInputs) {
            selectionInputs.removeIf((input) -> input.window == resource);
        }
    }

    @Override
    public String getName() {
        return "XFIXES";
    }

    @Override
    public byte getEventCount() {
        return 2;
    }

    @Override
    public byte getErrorCount() {
        return 1;
    }

    @Override
    public void onSelectionChange(int atom, Window owner, int timestamp, SelectionManager.Change change) {
        synchronized (selectionInputs) {
            for (SelectionInput input : selectionInputs) {
                if (input.selection == atom && (input.eventMask & (1 << change.ordinal())) != 0) {
                    input.client.sendEvent(new SelectionNotify(getFirstEventId(), change.ordinal(), input.window.id, owner != null ? owner.id : 0, atom, timestamp));
                }
            }
        }
    }

    private void queryVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(8);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeInt(MAJOR_VERSION);
            outputStream.writeInt(MINOR_VERSION);
            outputStream.writePad(16);
        }
    }

    private void selectSelectionInput(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        int windowId = inputStream.readInt();
        int selection = inputStream.readInt();
        int eventMask = inputStream.readInt();

        Window window = xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        synchronized (selectionInputs) {
            for (int i = selectionInputs.size()-1; i >= 0; i--) {
                SelectionInput input = selectionInputs.get(i);
                if (input.client == client && input.window == window && input.selection == selection) selectionInputs.remove(i);
            }

            if (eventMask != 0) {
                client.addOnDestroyListener(onClientDestroy);
                selectionInputs.add(new SelectionInput(client, window, selection, eventMask));
            }
        }
    }

    private void removeSelectionInputs(XClient client) {
        synchronized (selectionInputs) {
            selectionInputs.removeIf((input) -> input.client == client);
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        switch (opcode) {
            case ClientOpcodes.QUERY_VERSION :
                queryVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.SELECT_SELECTION_INPUT:
                try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
                    selectSelectionInput(client, inputStream, outputStream);
                }
                break;
            case ClientOpcodes.CHANGE_SAVE_SET:
            case ClientOpcodes.SELECT_CURSOR_INPUT:
            case ClientOpcodes.SET_CURSOR_NAME:
            case ClientOpcodes.HIDE_CURSOR:
            case ClientOpcodes.SHOW_CURSOR:
                client.skipRequest();
                break;
            default:
                throw new BadImplementation();
        }
    }
}
