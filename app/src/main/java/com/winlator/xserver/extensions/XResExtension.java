package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.xconnector.XConnectorEpoll;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.XRequestError;

import java.io.IOException;
import java.util.ArrayList;

/* Clients are identified by resource ID base and process ID; per-resource usage is not tracked. */
public class XResExtension extends Extension {
    public static final short MAJOR_VERSION = 1;
    public static final short MINOR_VERSION = 2;
    private static final int CLIENT_XID_MASK = 1;
    private static final int LOCAL_CLIENT_PID_MASK = 2;

    private static abstract class ClientOpcodes {
        private static final byte QUERY_VERSION = 0;
        private static final byte QUERY_CLIENTS = 1;
        private static final byte QUERY_CLIENT_RESOURCES = 2;
        private static final byte QUERY_CLIENT_PIXMAP_BYTES = 3;
        private static final byte QUERY_CLIENT_IDS = 4;
        private static final byte QUERY_RESOURCE_BYTES = 5;
    }

    public XResExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
    }

    @Override
    public String getName() {
        return "X-Resource";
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

    private void queryClients(XClient client, XOutputStream outputStream) throws IOException {
        ArrayList<XClient> clients = new ArrayList<>(xServer.clients);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(clients.size() * 2);
            outputStream.writeInt(clients.size());
            outputStream.writePad(20);

            for (XClient otherClient : clients) {
                outputStream.writeInt(otherClient.resourceIDBase);
                outputStream.writeInt(xServer.resourceIDs.idMask);
            }
        }
    }

    private void writeEmptyListReply(XClient client, XOutputStream outputStream) throws IOException {
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeInt(0);
            outputStream.writePad(20);
        }
    }

    private void queryClientPixmapBytes(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeInt(0);
            outputStream.writeInt(0);
            outputStream.writePad(16);
        }
    }

    private void addClientIds(ArrayList<int[]> clientIds, XClient client, int mask) {
        if (mask == 0 || (mask & CLIENT_XID_MASK) != 0) clientIds.add(new int[]{client.resourceIDBase, CLIENT_XID_MASK});
        if (mask == 0 || (mask & LOCAL_CLIENT_PID_MASK) != 0) {
            int pid = XConnectorEpoll.getPeerPid(client.fd);
            if (pid > 0) clientIds.add(new int[]{client.resourceIDBase, LOCAL_CLIENT_PID_MASK, pid});
        }
    }

    private void queryClientIds(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        int numSpecs = inputStream.readInt();
        ArrayList<XClient> clients = new ArrayList<>(xServer.clients);
        ArrayList<int[]> clientIds = new ArrayList<>();

        for (int i = 0; i < numSpecs; i++) {
            int id = inputStream.readInt();
            int mask = inputStream.readInt();

            for (XClient otherClient : clients) {
                if (id == 0 || otherClient.isValidResourceId(id)) addClientIds(clientIds, otherClient, mask);
            }
        }

        int length = 0;
        for (int[] clientId : clientIds) length += clientId.length + 1;

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(length);
            outputStream.writeInt(clientIds.size());
            outputStream.writePad(20);

            for (int[] clientId : clientIds) {
                outputStream.writeInt(clientId[0]);
                outputStream.writeInt(clientId[1]);
                outputStream.writeInt((clientId.length - 2) * 4);
                for (int j = 2; j < clientId.length; j++) outputStream.writeInt(clientId[j]);
            }
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        switch (opcode) {
            case ClientOpcodes.QUERY_VERSION:
                queryVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.QUERY_CLIENTS:
                queryClients(client, outputStream);
                break;
            case ClientOpcodes.QUERY_CLIENT_RESOURCES:
            case ClientOpcodes.QUERY_RESOURCE_BYTES:
                client.skipRequest();
                writeEmptyListReply(client, outputStream);
                break;
            case ClientOpcodes.QUERY_CLIENT_PIXMAP_BYTES:
                queryClientPixmapBytes(client, inputStream, outputStream);
                break;
            case ClientOpcodes.QUERY_CLIENT_IDS:
                queryClientIds(client, inputStream, outputStream);
                break;
            default:
                throw new BadImplementation();
        }
    }
}
