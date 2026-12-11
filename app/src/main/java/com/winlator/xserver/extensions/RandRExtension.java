package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Atom;
import com.winlator.xserver.IDGenerator;
import com.winlator.xserver.ScreenInfo;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadName;
import com.winlator.xserver.errors.XRequestError;

import java.io.IOException;

/* One output on one CRTC, showing the screen at its only mode.  */
public class RandRExtension extends Extension {
    public static final int MAJOR_VERSION = 1;
    public static final int MINOR_VERSION = 5;
    private static final String OUTPUT_NAME = "default";
    private static final short REFRESH_RATE = 60;
    private static final short GAMMA_SIZE = 256;
    private final int crtc = IDGenerator.generate();
    private final int output = IDGenerator.generate();
    private final int mode = IDGenerator.generate();
    private final int timestamp = (int)System.currentTimeMillis();

    private static abstract class ClientOpcodes {
        private static final byte QUERY_VERSION = 0;
        private static final byte SELECT_INPUT = 4;
        private static final byte GET_SCREEN_INFO = 5;
        private static final byte GET_SCREEN_SIZE_RANGE = 6;
        private static final byte GET_SCREEN_RESOURCES = 8;
        private static final byte GET_OUTPUT_INFO = 9;
        private static final byte LIST_OUTPUT_PROPERTIES = 10;
        private static final byte QUERY_OUTPUT_PROPERTY = 11;
        private static final byte GET_OUTPUT_PROPERTY = 15;
        private static final byte GET_CRTC_INFO = 20;
        private static final byte GET_CRTC_GAMMA_SIZE = 22;
        private static final byte GET_CRTC_GAMMA = 23;
        private static final byte SET_CRTC_GAMMA = 24;
        private static final byte GET_SCREEN_RESOURCES_CURRENT = 25;
        private static final byte GET_CRTC_TRANSFORM = 27;
        private static final byte GET_PANNING = 28;
        private static final byte SET_OUTPUT_PRIMARY = 30;
        private static final byte GET_OUTPUT_PRIMARY = 31;
        private static final byte GET_PROVIDERS = 32;
        private static final byte GET_MONITORS = 42;
    }

    public RandRExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
    }

    @Override
    public String getName() {
        return "RANDR";
    }

    @Override
    public byte getEventCount() {
        return 2;
    }

    @Override
    public byte getErrorCount() {
        return 4;
    }

    private void writeReplyHeader(XClient client, XOutputStream outputStream, int data, int length) {
        outputStream.writeByte(RESPONSE_CODE_SUCCESS);
        outputStream.writeByte((byte)data);
        outputStream.writeShort(client.getSequenceNumber());
        outputStream.writeInt(length);
    }

    private void queryVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(8);
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 0);
            outputStream.writeInt(MAJOR_VERSION);
            outputStream.writeInt(MINOR_VERSION);
            outputStream.writePad(16);
        }
    }

    private void getScreenInfo(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        ScreenInfo screenInfo = xServer.screenInfo;
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 1, 4);
            outputStream.writeInt(xServer.windowManager.rootWindow.id);
            outputStream.writeInt(timestamp);
            outputStream.writeInt(timestamp);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)0);
            outputStream.writeShort((short)1);
            outputStream.writeShort(REFRESH_RATE);
            outputStream.writeShort((short)2);
            outputStream.writePad(2);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort(screenInfo.height);
            outputStream.writeShort(screenInfo.getWidthInMillimeters());
            outputStream.writeShort(screenInfo.getHeightInMillimeters());
            outputStream.writeShort((short)1);
            outputStream.writeShort(REFRESH_RATE);
            outputStream.writePad(4);
        }
    }

    private void getScreenSizeRange(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        ScreenInfo screenInfo = xServer.screenInfo;
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 0);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort(screenInfo.height);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort(screenInfo.height);
            outputStream.writePad(16);
        }
    }

    private void getScreenResources(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        ScreenInfo screenInfo = xServer.screenInfo;
        String modeName = screenInfo.toString();
        int namePad = -modeName.length() & 3;

        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 2 + 8 + (modeName.length() + namePad) / 4);
            outputStream.writeInt(timestamp);
            outputStream.writeInt(timestamp);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)modeName.length());
            outputStream.writePad(8);
            outputStream.writeInt(crtc);
            outputStream.writeInt(output);

            outputStream.writeInt(mode);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort(screenInfo.height);
            outputStream.writeInt(screenInfo.width * screenInfo.height * REFRESH_RATE);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort((short)0);
            outputStream.writeShort(screenInfo.height);
            outputStream.writeShort(screenInfo.height);
            outputStream.writeShort(screenInfo.height);
            outputStream.writeShort((short)modeName.length());
            outputStream.writeInt(0);

            outputStream.write(modeName.getBytes());
            outputStream.writePad(namePad);
        }
    }

    private void getOutputInfo(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(8);
        ScreenInfo screenInfo = xServer.screenInfo;
        int namePad = -OUTPUT_NAME.length() & 3;

        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 1 + 2 + (OUTPUT_NAME.length() + namePad) / 4);
            outputStream.writeInt(timestamp);
            outputStream.writeInt(crtc);
            outputStream.writeInt(screenInfo.getWidthInMillimeters());
            outputStream.writeInt(screenInfo.getHeightInMillimeters());
            outputStream.writeByte((byte)0);
            outputStream.writeByte((byte)0);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)0);
            outputStream.writeShort((short)OUTPUT_NAME.length());
            outputStream.writeInt(crtc);
            outputStream.writeInt(mode);
            outputStream.write(OUTPUT_NAME.getBytes());
            outputStream.writePad(namePad);
        }
    }

    private void listOutputProperties(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 0);
            outputStream.writeShort((short)0);
            outputStream.writePad(22);
        }
    }

    private void getOutputProperty(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        client.skipRequest();
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 0);
            outputStream.writeInt(0);
            outputStream.writeInt(0);
            outputStream.writeInt(0);
            outputStream.writePad(12);
        }
    }

    private void getCrtcInfo(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(8);
        ScreenInfo screenInfo = xServer.screenInfo;
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 2);
            outputStream.writeInt(timestamp);
            outputStream.writeShort((short)0);
            outputStream.writeShort((short)0);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort(screenInfo.height);
            outputStream.writeInt(mode);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)1);
            outputStream.writeInt(output);
            outputStream.writeInt(output);
        }
    }

    private void getCrtcGammaSize(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 0);
            outputStream.writeShort(GAMMA_SIZE);
            outputStream.writePad(22);
        }
    }

    private void getCrtcGamma(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, GAMMA_SIZE * 3 / 2);
            outputStream.writeShort(GAMMA_SIZE);
            outputStream.writePad(22);
            for (int channel = 0; channel < 3; channel++) {
                for (int i = 0; i < GAMMA_SIZE; i++) outputStream.writeShort((short)(i * 65535 / (GAMMA_SIZE - 1)));
            }
        }
    }

    private void writeIdentityTransform(XOutputStream outputStream) {
        for (int i = 0; i < 9; i++) outputStream.writeInt(i % 4 == 0 ? 0x10000 : 0);
    }

    private void getCrtcTransform(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 16);
            writeIdentityTransform(outputStream);
            outputStream.writeByte((byte)0);
            outputStream.writePad(3);
            writeIdentityTransform(outputStream);
            outputStream.writePad(4);
            outputStream.writeShort((short)0);
            outputStream.writeShort((short)0);
            outputStream.writeShort((short)0);
            outputStream.writeShort((short)0);
        }
    }

    private void getPanning(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 1);
            outputStream.writeInt(timestamp);
            outputStream.writePad(24);
        }
    }

    private void getOutputPrimary(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 0);
            outputStream.writeInt(output);
            outputStream.writePad(20);
        }
    }

    private void getProviders(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 0);
            outputStream.writeInt(timestamp);
            outputStream.writeShort((short)0);
            outputStream.writePad(18);
        }
    }

    private void getMonitors(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(8);
        ScreenInfo screenInfo = xServer.screenInfo;
        try (XStreamLock lock = outputStream.lock()) {
            writeReplyHeader(client, outputStream, 0, 7);
            outputStream.writeInt(timestamp);
            outputStream.writeInt(1);
            outputStream.writeInt(1);
            outputStream.writePad(12);
            outputStream.writeInt(Atom.internAtom(OUTPUT_NAME));
            outputStream.writeByte((byte)1);
            outputStream.writeByte((byte)1);
            outputStream.writeShort((short)1);
            outputStream.writeShort((short)0);
            outputStream.writeShort((short)0);
            outputStream.writeShort(screenInfo.width);
            outputStream.writeShort(screenInfo.height);
            outputStream.writeInt(screenInfo.getWidthInMillimeters());
            outputStream.writeInt(screenInfo.getHeightInMillimeters());
            outputStream.writeInt(output);
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        switch (opcode) {
            case ClientOpcodes.QUERY_VERSION:
                queryVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_SCREEN_INFO:
                getScreenInfo(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_SCREEN_SIZE_RANGE:
                getScreenSizeRange(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_SCREEN_RESOURCES:
            case ClientOpcodes.GET_SCREEN_RESOURCES_CURRENT:
                getScreenResources(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_OUTPUT_INFO:
                getOutputInfo(client, inputStream, outputStream);
                break;
            case ClientOpcodes.LIST_OUTPUT_PROPERTIES:
                listOutputProperties(client, inputStream, outputStream);
                break;
            case ClientOpcodes.QUERY_OUTPUT_PROPERTY:
                client.skipRequest();
                throw new BadName();
            case ClientOpcodes.GET_OUTPUT_PROPERTY:
                getOutputProperty(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_CRTC_INFO:
                getCrtcInfo(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_CRTC_GAMMA_SIZE:
                getCrtcGammaSize(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_CRTC_GAMMA:
                getCrtcGamma(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_CRTC_TRANSFORM:
                getCrtcTransform(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_PANNING:
                getPanning(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_OUTPUT_PRIMARY:
                getOutputPrimary(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_PROVIDERS:
                getProviders(client, inputStream, outputStream);
                break;
            case ClientOpcodes.GET_MONITORS:
                getMonitors(client, inputStream, outputStream);
                break;
            case ClientOpcodes.SELECT_INPUT:
            case ClientOpcodes.SET_CRTC_GAMMA:
            case ClientOpcodes.SET_OUTPUT_PRIMARY:
                client.skipRequest();
                break;
            default:
                throw new BadImplementation();
        }
    }
}
