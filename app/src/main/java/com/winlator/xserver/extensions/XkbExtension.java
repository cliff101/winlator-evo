package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.core.Callback;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Atom;
import com.winlator.xserver.Keyboard;
import com.winlator.xserver.Property;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.events.Event;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;

/* The core keyboard as one XKB keyboard with a single group, so that programs needing XKB find a keymap.  */
public class XkbExtension extends Extension implements Keyboard.OnKeyboardListener {
    public static final short MAJOR_VERSION = 1;
    public static final short MINOR_VERSION = 0;
    private static final byte DEVICE_ID = 3;
    private static final int EVENT_MAP_NOTIFY = 1;
    private static final int EVENT_STATE_NOTIFY = 2;
    private static final int LOCK_MODS = 0x02 | 0x10;
    private static final String[] TYPE_NAMES = {"ONE_LEVEL", "TWO_LEVEL", "ALPHABETIC", "KEYPAD"};
    private static final String[][] LEVEL_NAMES = {{"Any"}, {"Base", "Shift"}, {"Base", "Caps"}, {"Base", "Number"}};
    private static final HashMap<Integer, String> KEY_NAMES = new HashMap<>();
    private final HashMap<XClient, Integer> selectedEvents = new HashMap<>();
    private final Callback<XClient> onClientDestroy = this::removeClient;
    private int lastMods = 0;

    static {
        String[] rows = {"AE01 AE02 AE03 AE04 AE05 AE06 AE07 AE08 AE09 AE10 AE11 AE12", "AD01 AD02 AD03 AD04 AD05 AD06 AD07 AD08 AD09 AD10 AD11 AD12",
                         "AC01 AC02 AC03 AC04 AC05 AC06 AC07 AC08 AC09 AC10 AC11", "AB01 AB02 AB03 AB04 AB05 AB06 AB07 AB08 AB09 AB10"};
        int[] firstKeycodes = {10, 24, 38, 52};
        for (int i = 0; i < rows.length; i++) {
            String[] names = rows[i].split(" ");
            for (int j = 0; j < names.length; j++) KEY_NAMES.put(firstKeycodes[i] + j, names[j]);
        }
        String[] others = {"9 ESC", "22 BKSP", "23 TAB", "36 RTRN", "37 LCTL", "49 TLDE", "50 LFSH", "51 BKSL", "62 RTSH", "63 KPMU", "64 LALT",
                           "65 SPCE", "66 CAPS", "67 FK01", "68 FK02", "69 FK03", "70 FK04", "71 FK05", "72 FK06", "73 FK07", "74 FK08", "75 FK09",
                           "76 FK10", "77 NMLK", "78 SCLK", "79 KP7", "80 KP8", "81 KP9", "82 KPSU", "83 KP4", "84 KP5", "85 KP6", "86 KPAD",
                           "87 KP1", "88 KP2", "89 KP3", "90 KP0", "91 KPDL", "92 LWIN", "94 LSGT", "95 FK11", "96 FK12", "104 KPEN", "105 RCTL", "106 KPDV",
                           "107 PRSC", "108 RALT", "110 HOME", "111 UP", "112 PGUP", "113 LEFT", "114 RGHT", "115 END", "116 DOWN", "117 PGDN",
                           "118 INS", "119 DELE"};
        for (String other : others) {
            String[] parts = other.split(" ");
            KEY_NAMES.put(Integer.parseInt(parts[0]), parts[1]);
        }
    }

    private static abstract class ClientOpcodes {
        private static final byte USE_EXTENSION = 0;
        private static final byte SELECT_EVENTS = 1;
        private static final byte BELL = 3;
        private static final byte GET_STATE = 4;
        private static final byte LATCH_LOCK_STATE = 5;
        private static final byte GET_CONTROLS = 6;
        private static final byte SET_CONTROLS = 7;
        private static final byte GET_MAP = 8;
        private static final byte SET_MAP = 9;
        private static final byte GET_COMPAT_MAP = 10;
        private static final byte SET_COMPAT_MAP = 11;
        private static final byte GET_INDICATOR_STATE = 12;
        private static final byte GET_INDICATOR_MAP = 13;
        private static final byte SET_INDICATOR_MAP = 14;
        private static final byte SET_NAMED_INDICATOR = 16;
        private static final byte GET_NAMES = 17;
        private static final byte SET_NAMES = 18;
        private static final byte PER_CLIENT_FLAGS = 21;
        private static final byte GET_DEVICE_INFO = 24;
        private static final byte SET_DEVICE_INFO = 25;
    }

    private static class Body extends ByteArrayOutputStream {
        private void putByte(int value) {
            write(value);
        }

        private void putShort(int value) {
            write(value);
            write(value >> 8);
        }

        private void putInt(int value) {
            putShort(value);
            putShort(value >> 16);
        }

        private void pad() {
            while ((size() & 3) != 0) write(0);
        }
    }

    private static class XkbEvent extends Event {
        private final byte[] data;

        private XkbEvent(int code, byte[] data) {
            super(code);
            this.data = data;
        }

        @Override
        public void send(short sequenceNumber, XOutputStream outputStream) throws IOException {
            try (XStreamLock lock = outputStream.lock()) {
                outputStream.writeByte(code);
                outputStream.writeByte(data[0]);
                outputStream.writeShort(sequenceNumber);
                outputStream.write(data, 1, data.length - 1);
            }
        }
    }

    public XkbExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
        xServer.keyboard.addOnKeyboardListener(this);
        // keyboard settings read the layout in use from here, as X servers with XKB publish it
        byte[] rulesNames = "evdev\0pc105\0us\0\0\0".getBytes(XServer.LATIN1_CHARSET);
        xServer.windowManager.rootWindow.modifyProperty(Atom.internAtom("_XKB_RULES_NAMES"), Atom.STRING, Property.Format.BYTE_ARRAY, Property.Mode.REPLACE, rulesNames);
    }

    @Override
    public String getName() {
        return "XKEYBOARD";
    }

    @Override
    public byte getEventCount() {
        return 1;
    }

    @Override
    public byte getErrorCount() {
        return 1;
    }

    private void removeClient(XClient client) {
        synchronized (selectedEvents) {
            selectedEvents.remove(client);
        }
    }

    private void sendEvent(int type, byte[] data) {
        synchronized (selectedEvents) {
            for (HashMap.Entry<XClient, Integer> entry : selectedEvents.entrySet()) {
                if ((entry.getValue() & (1 << type)) != 0) entry.getKey().sendEvent(new XkbEvent(getFirstEventId(), data));
            }
        }
    }

    private int getMods() {
        return xServer.keyboard.getModifiersMask().getBits() & 0xff;
    }

    private void sendStateNotify(byte keycode, boolean press) {
        int mods = getMods();
        if (mods == lastMods) return;
        int changed = (mods & ~LOCK_MODS) != (lastMods & ~LOCK_MODS) ? 0x3 : 0;
        if ((mods & LOCK_MODS) != (lastMods & LOCK_MODS)) changed |= 0x1 | 0x8;
        lastMods = mods;

        Body body = new Body();
        body.putByte(EVENT_STATE_NOTIFY);
        body.putInt((int)System.currentTimeMillis());
        body.putByte(DEVICE_ID);
        body.putByte(mods);
        body.putByte(mods & ~LOCK_MODS);
        body.putByte(0);
        body.putByte(mods & LOCK_MODS);
        body.putByte(0);
        body.putShort(0);
        body.putShort(0);
        body.putByte(0);
        body.putByte(mods);
        body.putByte(mods);
        body.putByte(mods);
        body.putByte(mods);
        body.putByte(mods);
        body.putShort(0);
        body.putShort(changed);
        body.putByte(keycode);
        body.putByte(press ? 2 : 3);
        body.putByte(0);
        body.putByte(0);
        sendEvent(EVENT_STATE_NOTIFY, body.toByteArray());
    }

    @Override
    public void onKeyPress(byte keycode, int keysym) {
        sendStateNotify(keycode, true);
    }

    @Override
    public void onKeyRelease(byte keycode) {
        sendStateNotify(keycode, false);
    }

    public void onKeysymsChanged(byte keycode) {
        Body body = new Body();
        body.putByte(EVENT_MAP_NOTIFY);
        body.putInt((int)System.currentTimeMillis());
        body.putByte(DEVICE_ID);
        body.putByte(0);
        body.putShort(0x2);
        body.putByte(Keyboard.MIN_KEYCODE);
        body.putByte(Keyboard.MAX_KEYCODE);
        body.putByte(0);
        body.putByte(0);
        body.putByte(keycode);
        body.putByte(1);
        for (int i = 0; i < 10; i++) body.putByte(0);
        body.putShort(0);
        body.putShort(0);
        sendEvent(EVENT_MAP_NOTIFY, body.toByteArray());
    }

    private int getKeysym(int keycode, int level) {
        int index = (keycode - Keyboard.MIN_KEYCODE) * Keyboard.KEYSYMS_PER_KEYCODE + level;
        return index < xServer.keyboard.keysyms.length ? xServer.keyboard.keysyms[index] : 0;
    }

    // 0 for no symbols, otherwise the key type index + 1
    private int getKeyType(int keycode) {
        int lower = getKeysym(keycode, 0), upper = getKeysym(keycode, 1);
        if (lower == 0) return 0;
        if (upper == 0 || upper == lower) return 1;
        if (lower >= 'a' && lower <= 'z') return 3;
        if (lower >= 0xff80 && lower <= 0xffbd) return 4;
        return 2;
    }

    private int getModifier(int keycode) {
        return Keyboard.isModifier((byte)keycode) ? Keyboard.getModifierFlag((byte)keycode) : 0;
    }

    private void writeReply(XClient client, XOutputStream outputStream, int data, Body body) throws IOException {
        body.pad();
        byte[] bytes = body.toByteArray();
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)data);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(Math.max(0, bytes.length - 24) / 4);
            outputStream.write(bytes);
            if (bytes.length < 24) outputStream.writePad(24 - bytes.length);
        }
    }

    private void useExtension(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        Body body = new Body();
        body.putShort(MAJOR_VERSION);
        body.putShort(MINOR_VERSION);
        writeReply(client, outputStream, 1, body);
    }

    private void selectEvents(XClient client, XInputStream inputStream, XOutputStream outputStream) {
        inputStream.skip(2);
        int affectWhich = inputStream.readUnsignedShort();
        int clear = inputStream.readUnsignedShort();
        client.skipRequest();

        synchronized (selectedEvents) {
            Integer selected = selectedEvents.get(client);
            int mask = ((selected != null ? selected : 0) & ~affectWhich) | (affectWhich & ~clear);
            selectedEvents.put(client, mask);
        }
        client.addOnDestroyListener(onClientDestroy);
    }

    private void getState(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        int mods = getMods();
        Body body = new Body();
        body.putByte(mods);
        body.putByte(mods & ~LOCK_MODS);
        body.putByte(0);
        body.putByte(mods & LOCK_MODS);
        body.putByte(0);
        body.putByte(0);
        body.putShort(0);
        body.putShort(0);
        for (int i = 0; i < 5; i++) body.putByte(mods);
        body.putByte(0);
        body.putShort(0);
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    private void getControls(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        Body body = new Body();
        body.putByte(1);
        body.putByte(1);
        for (int i = 0; i < 6; i++) body.putByte(0);
        body.putShort(0);
        body.putShort(0);
        body.putShort(600);
        body.putShort(25);
        for (int i = 0; i < 12; i++) body.putShort(0);
        body.putInt(0);
        body.putInt(0);
        // RepeatKeys
        body.putInt(0x1);
        for (int i = 0; i < 32; i++) body.putByte(0xff);
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    private void getMap(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        client.skipRequest();
        int minKeycode = Keyboard.MIN_KEYCODE, maxKeycode = Keyboard.MAX_KEYCODE;
        int numKeys = maxKeycode - minKeycode + 1;

        Body types = new Body();
        int[][] entries = {{}, {0x01}, {0x01, 0x02}, {0x01, 0x10}};
        int[] typeMasks = {0, 0x01, 0x03, 0x11};
        for (int i = 0; i < TYPE_NAMES.length; i++) {
            types.putByte(typeMasks[i]);
            types.putByte(typeMasks[i]);
            types.putShort(0);
            types.putByte(LEVEL_NAMES[i].length);
            types.putByte(entries[i].length);
            types.putByte(0);
            types.putByte(0);
            for (int mask : entries[i]) {
                types.putByte(1);
                types.putByte(mask);
                types.putByte(1);
                types.putByte(mask);
                types.putShort(0);
                types.putShort(0);
            }
        }

        Body syms = new Body();
        int totalSyms = 0;
        for (int keycode = minKeycode; keycode <= maxKeycode; keycode++) {
            int type = getKeyType(keycode);
            int width = type == 0 ? 0 : LEVEL_NAMES[type - 1].length;
            for (int i = 0; i < 4; i++) syms.putByte(type > 0 ? type - 1 : 0);
            syms.putByte(type > 0 ? 1 : 0);
            syms.putByte(width);
            syms.putShort(width);
            for (int level = 0; level < width; level++) syms.putInt(getKeysym(keycode, level));
            totalSyms += width;
        }

        Body modMap = new Body();
        int totalModMapKeys = 0;
        for (int keycode = minKeycode; keycode <= maxKeycode; keycode++) {
            int modifier = getModifier(keycode);
            if (modifier == 0 || getKeysym(keycode, 0) == 0) continue;
            modMap.putByte(keycode);
            modMap.putByte(modifier);
            totalModMapKeys++;
        }
        modMap.pad();

        Body body = new Body();
        body.putShort(0);
        body.putByte(minKeycode);
        body.putByte(maxKeycode);
        // key types, key syms, modifier map, explicit components, key actions, virtual mods, virtual mod map
        body.putShort(0x01 | 0x02 | 0x04 | 0x08 | 0x10 | 0x40 | 0x80);
        body.putByte(0);
        body.putByte(TYPE_NAMES.length);
        body.putByte(TYPE_NAMES.length);
        body.putByte(minKeycode);
        body.putShort(totalSyms);
        body.putByte(numKeys);
        body.putByte(minKeycode);
        body.putShort(0);
        body.putByte(numKeys);
        body.putByte(0);
        body.putByte(0);
        body.putByte(0);
        body.putByte(minKeycode);
        body.putByte(numKeys);
        body.putByte(0);
        body.putByte(minKeycode);
        body.putByte(numKeys);
        body.putByte(totalModMapKeys);
        body.putByte(minKeycode);
        body.putByte(numKeys);
        body.putByte(0);
        body.putByte(0);
        body.putShort(0);
        body.write(types.toByteArray(), 0, types.size());
        body.write(syms.toByteArray(), 0, syms.size());
        // no key has actions: the server tracks the modifier state and reports it
        for (int i = 0; i < numKeys; i++) body.putByte(0);
        body.pad();
        body.write(modMap.toByteArray(), 0, modMap.size());
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    private void getCompatMap(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        client.skipRequest();
        Body body = new Body();
        body.putByte(0);
        body.putByte(0);
        body.putShort(0);
        body.putShort(0);
        body.putShort(0);
        for (int i = 0; i < 16; i++) body.putByte(0);
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    private void getIndicatorState(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        client.skipRequest();
        Body body = new Body();
        body.putInt(0);
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    private void getIndicatorMap(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        client.skipRequest();
        Body body = new Body();
        body.putInt(0);
        body.putInt(0);
        body.putByte(0);
        for (int i = 0; i < 15; i++) body.putByte(0);
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    private void getNames(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        int requested = inputStream.readInt();
        int minKeycode = Keyboard.MIN_KEYCODE, maxKeycode = Keyboard.MAX_KEYCODE;
        int numKeys = maxKeycode - minKeycode + 1;
        // every kind of name, most of them empty lists
        int which = requested & 0x3fff;
        int levels = 0;
        for (String[] names : LEVEL_NAMES) levels += names.length;

        Body body = new Body();
        body.putInt(which);
        body.putByte(minKeycode);
        body.putByte(maxKeycode);
        body.putByte(TYPE_NAMES.length);
        body.putByte(0x1);
        body.putShort(0);
        body.putByte(minKeycode);
        body.putByte(numKeys);
        body.putInt(0);
        body.putByte(0);
        body.putByte(0);
        body.putShort(levels);
        body.putInt(0);

        String[] componentNames = {"evdev", "pc(pc105)", "pc+us", "pc+us", "complete", "complete"};
        for (int i = 0; i < componentNames.length; i++) {
            if ((which & (1 << i)) != 0) body.putInt(Atom.internAtom(componentNames[i]));
        }
        if ((which & 0x40) != 0) {
            for (String name : TYPE_NAMES) body.putInt(Atom.internAtom(name));
        }
        if ((which & 0x80) != 0) {
            for (String[] names : LEVEL_NAMES) body.putByte(names.length);
            body.pad();
            for (String[] names : LEVEL_NAMES) {
                for (String name : names) body.putInt(Atom.internAtom(name));
            }
        }
        if ((which & 0x1000) != 0) body.putInt(Atom.internAtom("English (US)"));
        if ((which & 0x200) != 0) {
            for (int keycode = minKeycode; keycode <= maxKeycode; keycode++) {
                String name = KEY_NAMES.get(keycode);
                if (name == null) name = (keycode >= XKeycode.KEY_CUSTOM_1.id && keycode <= XKeycode.KEY_CUSTOM_17.id) || keycode < 100 ? "I" + keycode : "";
                byte[] bytes = name.getBytes();
                for (int i = 0; i < 4; i++) body.putByte(i < bytes.length ? bytes[i] : 0);
            }
        }
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    private void perClientFlags(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        int change = inputStream.readInt();
        int value = inputStream.readInt();
        client.skipRequest();
        Body body = new Body();
        // DetectableAutoRepeat, GrabsUseXKBState, LookupStateWhenGrabbed
        body.putInt(0x1 | 0x2 | 0x8);
        body.putInt(change & value & 0xb);
        body.putInt(0);
        body.putInt(0);
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    private void getDeviceInfo(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        client.skipRequest();
        String name = "Virtual core keyboard";
        Body body = new Body();
        body.putShort(0);
        body.putShort(0);
        body.putShort(0);
        body.putShort(0);
        for (int i = 0; i < 6; i++) body.putByte(0);
        body.putShort(0);
        body.putShort(0);
        body.putShort(0);
        body.putInt(Atom.internAtom("KEYBOARD"));
        body.putShort(name.length());
        body.write(name.getBytes(), 0, name.length());
        writeReply(client, outputStream, DEVICE_ID, body);
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        try (XLock lock = xServer.lock(XServer.Lockable.INPUT_DEVICE)) {
            switch (opcode) {
                case ClientOpcodes.USE_EXTENSION:
                    useExtension(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.SELECT_EVENTS:
                    selectEvents(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_STATE:
                    getState(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_CONTROLS:
                    getControls(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_MAP:
                    getMap(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_COMPAT_MAP:
                    getCompatMap(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_INDICATOR_STATE:
                    getIndicatorState(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_INDICATOR_MAP:
                    getIndicatorMap(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_NAMES:
                    getNames(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.PER_CLIENT_FLAGS:
                    perClientFlags(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_DEVICE_INFO:
                    getDeviceInfo(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.BELL:
                case ClientOpcodes.LATCH_LOCK_STATE:
                case ClientOpcodes.SET_CONTROLS:
                case ClientOpcodes.SET_MAP:
                case ClientOpcodes.SET_COMPAT_MAP:
                case ClientOpcodes.SET_INDICATOR_MAP:
                case ClientOpcodes.SET_NAMED_INDICATOR:
                case ClientOpcodes.SET_NAMES:
                case ClientOpcodes.SET_DEVICE_INFO:
                    client.skipRequest();
                    break;
                default:
                    throw new BadImplementation();
            }
        }
    }
}
