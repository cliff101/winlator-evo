package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.XRequestError;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentHashMap;

/* Records device events and core requests of all clients, without element headers (global shortcut daemons watch modifier keys this way). */
public class RecordExtension extends Extension {
    public static final short MAJOR_VERSION = 1;
    public static final short MINOR_VERSION = 13;
    public static final byte KEY_PRESS = 2;
    public static final byte KEY_RELEASE = 3;
    public static final byte BUTTON_PRESS = 4;
    private static final byte CATEGORY_FROM_SERVER = 0;
    private static final byte CATEGORY_FROM_CLIENT = 1;
    private static final byte CATEGORY_START_OF_DATA = 4;
    private static final byte CATEGORY_END_OF_DATA = 5;
    private static final byte RANGE_SIZE = 24;
    private final ConcurrentHashMap<Integer, Context> contexts = new ConcurrentHashMap<>();

    private static abstract class ClientOpcodes {
        private static final byte QUERY_VERSION = 0;
        private static final byte CREATE_CONTEXT = 1;
        private static final byte REGISTER_CLIENTS = 2;
        private static final byte UNREGISTER_CLIENTS = 3;
        private static final byte GET_CONTEXT = 4;
        private static final byte ENABLE_CONTEXT = 5;
        private static final byte DISABLE_CONTEXT = 6;
        private static final byte FREE_CONTEXT = 7;
    }

    private static class Context {
        private final int[] coreRequests = {0, -1};
        private final int[] deviceEvents = {0, -1};
        private XClient client;
        private short sequenceNumber;

        private void addRanges(XInputStream inputStream, int numRanges) {
            for (int i = 0; i < numRanges; i++) {
                int firstRequest = inputStream.readUnsignedByte();
                int lastRequest = inputStream.readUnsignedByte();
                inputStream.skip(16);
                int firstDeviceEvent = inputStream.readUnsignedByte();
                int lastDeviceEvent = inputStream.readUnsignedByte();
                inputStream.skip(4);
                widen(coreRequests, firstRequest, lastRequest);
                widen(deviceEvents, firstDeviceEvent, lastDeviceEvent);
            }
        }

        private static void widen(int[] range, int first, int last) {
            if (first == 0 || last < first) return;
            if (range[1] < range[0]) {
                range[0] = first;
                range[1] = last;
            }
            else {
                range[0] = Math.min(range[0], first);
                range[1] = Math.max(range[1], last);
            }
        }
    }

    public RecordExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
    }

    @Override
    public String getName() {
        return "RECORD";
    }

    private void queryVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeShort(MAJOR_VERSION);
            outputStream.writeShort(MINOR_VERSION);
            outputStream.writePad(20);
        }
    }

    private void createContext(XClient client, XInputStream inputStream, boolean register) {
        int contextId = inputStream.readInt();
        inputStream.skip(4);
        int numClientSpecs = inputStream.readInt();
        int numRanges = inputStream.readInt();
        inputStream.skip(numClientSpecs * 4);

        Context context = register ? contexts.get(contextId) : new Context();
        if (context == null) {
            inputStream.skip(numRanges * RANGE_SIZE);
            return;
        }
        context.addRanges(inputStream, numRanges);
        if (!register) contexts.put(contextId, context);
    }

    private void enableContext(XClient client, XInputStream inputStream) {
        Context context = contexts.get(inputStream.readInt());
        if (context == null || context.client != null) return;
        context.client = client;
        context.sequenceNumber = client.getSequenceNumber();
        sendData(context, CATEGORY_START_OF_DATA, 0, null);
    }

    private void disableContext(XInputStream inputStream) {
        Context context = contexts.get(inputStream.readInt());
        if (context != null && context.client != null) {
            sendData(context, CATEGORY_END_OF_DATA, 0, null);
            context.client = null;
        }
    }

    private void sendData(Context context, byte category, int idBase, byte[] data) {
        XClient client = context.client;
        if (client == null) return;
        if (!xServer.clients.contains(client)) {
            context.client = null;
            return;
        }

        XOutputStream outputStream = client.getOutputStream();
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte(category);
            outputStream.writeShort(context.sequenceNumber);
            outputStream.writeInt(data != null ? data.length / 4 : 0);
            outputStream.writeByte((byte)0);
            outputStream.writeByte((byte)0);
            outputStream.writeShort((short)0);
            outputStream.writeInt(idBase);
            outputStream.writeInt((int)System.currentTimeMillis());
            outputStream.writeInt(0);
            outputStream.writePad(8);
            if (data != null) outputStream.write(data);
        }
        catch (IOException e) {
            context.client = null;
        }
    }

    public void recordDeviceEvent(byte type, byte detail, int root, int event, int child, short rootX, short rootY, short eventX, short eventY, short state) {
        if (contexts.isEmpty()) return;
        ByteBuffer data = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
        data.put(type).put(detail).putShort((short)0).putInt((int)System.currentTimeMillis());
        data.putInt(root).putInt(event).putInt(child);
        data.putShort(rootX).putShort(rootY).putShort(eventX).putShort(eventY).putShort(state).put((byte)1);

        for (Context context : contexts.values()) {
            int code = type & 0x7f;
            if (code >= context.deviceEvents[0] && code <= context.deviceEvents[1]) sendData(context, CATEGORY_FROM_SERVER, 0, data.array());
        }
    }

    public void recordRequest(XClient source, byte opcode, byte data, int... body) {
        if (contexts.isEmpty()) return;
        ByteBuffer request = ByteBuffer.allocate(4 + body.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        request.put(opcode).put(data).putShort((short)(1 + body.length));
        for (int value : body) request.putInt(value);

        for (Context context : contexts.values()) {
            int code = opcode & 0xff;
            if (code >= context.coreRequests[0] && code <= context.coreRequests[1]) sendData(context, CATEGORY_FROM_CLIENT, source.resourceIDBase, request.array());
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        switch (opcode) {
            case ClientOpcodes.QUERY_VERSION:
                queryVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.CREATE_CONTEXT:
                createContext(client, inputStream, false);
                break;
            case ClientOpcodes.REGISTER_CLIENTS:
                createContext(client, inputStream, true);
                break;
            case ClientOpcodes.ENABLE_CONTEXT:
                enableContext(client, inputStream);
                break;
            case ClientOpcodes.DISABLE_CONTEXT:
                disableContext(inputStream);
                break;
            case ClientOpcodes.FREE_CONTEXT: {
                Context context = contexts.remove(inputStream.readInt());
                if (context != null && context.client != null) sendData(context, CATEGORY_END_OF_DATA, 0, null);
                break;
            }
            case ClientOpcodes.UNREGISTER_CLIENTS:
                client.skipRequest();
                break;
            case ClientOpcodes.GET_CONTEXT:
            default:
                throw new BadImplementation();
        }
    }
}
