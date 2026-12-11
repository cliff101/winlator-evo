package com.winlator.xenvironment.components;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;

import com.winlator.inputcontrols.GamepadSlot;
import com.winlator.inputcontrols.GamepadState;
import com.winlator.linux.LinuxEnvironment;
import com.winlator.winhandler.GamepadHandler;
import com.winlator.xconnector.ConnectedClient;
import com.winlator.xconnector.ConnectionHandler;
import com.winlator.xconnector.RequestHandler;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xconnector.XConnectorEpoll;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xenvironment.EnvironmentComponent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;

// /dev/input/event<slot> sockets carry Xbox 360 evdev events; the Linux root's C library answers their ioctls
public class LinuxGamepadComponent extends EnvironmentComponent implements GamepadHandler.OnGamepadListener, InputManager.InputDeviceListener {
    private static final short EV_SYN = 0;
    private static final short EV_KEY = 1;
    private static final short EV_ABS = 3;
    private static final short EV_FF = 0x15;
    private static final short FF_UPLOAD = (short)0x8000;
    private static final int EVENT_SIZE = 24;
    private static final int UNTIL_STOPPED_MS = 60000;
    // BTN_A, B, X, Y, TL, TR, SELECT, START, THUMBL, THUMBR in the order of ExternalController.IDX_BUTTON_*
    private static final short[] BUTTON_CODES = {0x130, 0x131, 0x133, 0x134, 0x136, 0x137, 0x13a, 0x13b, 0x13d, 0x13e};
    private static final short ABS_X = 0x00;
    private static final short ABS_Y = 0x01;
    private static final short ABS_Z = 0x02;
    private static final short ABS_RX = 0x03;
    private static final short ABS_RY = 0x04;
    private static final short ABS_RZ = 0x05;
    private static final short ABS_HAT0X = 0x10;
    private static final short ABS_HAT0Y = 0x11;
    private final GamepadHandler gamepadHandler;
    private final Device[] devices = new Device[4];
    private InputManager inputManager;

    private class Device implements ConnectionHandler, RequestHandler {
        private final int slot;
        private final File socketFile;
        private final XConnectorEpoll connector;
        private final GamepadState state = new GamepadState();
        private final ArrayList<ConnectedClient> clients = new ArrayList<>();

        private Device(int slot) {
            this.slot = slot;
            File inputDir = new File(LinuxEnvironment.getRootDir(environment.getContext()), "dev/input");
            inputDir.mkdirs();
            socketFile = new File(inputDir, "event"+slot);
            connector = new XConnectorEpoll(UnixSocketConfig.create(inputDir.getPath(), "/"+socketFile.getName()), this, this);
            connector.start();
        }

        private void destroy() {
            connector.destroy();
            socketFile.delete();
        }

        @Override
        public void handleNewConnection(ConnectedClient client) {
            client.setTag(new int[16][3]);
            synchronized (clients) {
                writeChanges(client.getOutputStream(), new GamepadState(), state);
                clients.add(client);
            }
        }

        @Override
        public void handleConnectionShutdown(ConnectedClient client) {
            synchronized (clients) {
                clients.remove(client);
            }
        }

        private void update(GamepadState newState) {
            synchronized (clients) {
                for (ConnectedClient client : clients) writeChanges(client.getOutputStream(), state, newState);
                state.copy(newState);
            }
        }

        // effects uploaded by the C library: magnitudes and length in the time fields and the value
        @Override
        public boolean handleRequest(ConnectedClient client) {
            XInputStream inputStream = client.getInputStream();
            if (inputStream.available() < EVENT_SIZE) return false;
            long seconds = inputStream.readLong();
            long microseconds = inputStream.readLong();
            short type = inputStream.readShort();
            short code = inputStream.readShort();
            int value = inputStream.readInt();
            if (type != EV_FF) return true;

            int[][] effects = (int[][])client.getTag();
            if ((code & FF_UPLOAD) != 0) {
                int[] effect = effects[code & 15];
                effect[0] = (int)seconds;
                effect[1] = (int)microseconds;
                effect[2] = value;
            }
            else if (code >= 0 && code < effects.length) {
                int[] effect = effects[code];
                if (value > 0) {
                    gamepadHandler.vibrate(slot, effect[0], effect[1], effect[2] > 0 ? effect[2] : UNTIL_STOPPED_MS);
                }
                else gamepadHandler.vibrate(slot, 0, 0, 0);
            }
            return true;
        }
    }

    public LinuxGamepadComponent(GamepadHandler gamepadHandler) {
        this.gamepadHandler = gamepadHandler;
    }

    @Override
    public void start() {
        Context context = environment.getContext();
        inputManager = (InputManager)context.getSystemService(Context.INPUT_SERVICE);
        inputManager.registerInputDeviceListener(this, new Handler(Looper.getMainLooper()));
        gamepadHandler.setOnGamepadListener(this);
        gamepadHandler.refreshGamepadSlots();
    }

    @Override
    public void stop() {
        if (inputManager != null) {
            inputManager.unregisterInputDeviceListener(this);
            inputManager = null;
        }
        gamepadHandler.setOnGamepadListener(null);

        synchronized (devices) {
            for (int i = 0; i < devices.length; i++) {
                if (devices[i] != null) {
                    devices[i].destroy();
                    devices[i] = null;
                }
            }
        }
    }

    @Override
    public void onGamepadSlotsChanged(GamepadSlot[] gamepadSlots) {
        synchronized (devices) {
            for (int i = 0; i < devices.length; i++) {
                boolean present = i < gamepadSlots.length && gamepadSlots[i] != null;
                if (present && devices[i] == null) {
                    devices[i] = new Device(i);
                }
                else if (!present && devices[i] != null) {
                    devices[i].destroy();
                    devices[i] = null;
                }
            }
        }
    }

    @Override
    public void onGamepadState(int slot, GamepadState state) {
        Device device = slot >= 0 && slot < devices.length ? devices[slot] : null;
        if (device != null) device.update(state);
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        gamepadHandler.refreshGamepadSlots();
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        gamepadHandler.refreshGamepadSlots();
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {}

    private static int toThumb(float value) {
        return Math.round(Math.max(-1.0f, Math.min(1.0f, value)) * Short.MAX_VALUE);
    }

    private static int toTrigger(float value) {
        return Math.round(Math.max(0.0f, Math.min(1.0f, value)) * 255);
    }

    private static boolean writeEvent(XOutputStream outputStream, short type, short code, int oldValue, int newValue) {
        if (oldValue == newValue) return false;
        long time = System.currentTimeMillis();
        outputStream.writeLong(time / 1000);
        outputStream.writeLong((time % 1000) * 1000);
        outputStream.writeShort(type);
        outputStream.writeShort(code);
        outputStream.writeInt(newValue);
        return true;
    }

    private static void writeChanges(XOutputStream outputStream, GamepadState oldState, GamepadState newState) {
        try (XStreamLock lock = outputStream.lock()) {
            boolean changed = false;
            for (int i = 0; i < BUTTON_CODES.length; i++) {
                changed |= writeEvent(outputStream, EV_KEY, BUTTON_CODES[i], oldState.isPressed(i) ? 1 : 0, newState.isPressed(i) ? 1 : 0);
            }
            changed |= writeEvent(outputStream, EV_ABS, ABS_X, toThumb(oldState.thumbLX), toThumb(newState.thumbLX));
            changed |= writeEvent(outputStream, EV_ABS, ABS_Y, toThumb(oldState.thumbLY), toThumb(newState.thumbLY));
            changed |= writeEvent(outputStream, EV_ABS, ABS_RX, toThumb(oldState.thumbRX), toThumb(newState.thumbRX));
            changed |= writeEvent(outputStream, EV_ABS, ABS_RY, toThumb(oldState.thumbRY), toThumb(newState.thumbRY));
            changed |= writeEvent(outputStream, EV_ABS, ABS_Z, toTrigger(oldState.triggerL), toTrigger(newState.triggerL));
            changed |= writeEvent(outputStream, EV_ABS, ABS_RZ, toTrigger(oldState.triggerR), toTrigger(newState.triggerR));
            changed |= writeEvent(outputStream, EV_ABS, ABS_HAT0X, oldState.getDPadX(), newState.getDPadX());
            changed |= writeEvent(outputStream, EV_ABS, ABS_HAT0Y, oldState.getDPadY(), newState.getDPadY());
            if (changed) writeEvent(outputStream, EV_SYN, (short)0, -1, 0);
        }
        catch (IOException e) {}
    }
}
