package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import android.util.SparseArray;
import android.util.SparseBooleanArray;
import android.util.SparseLongArray;

import com.winlator.core.Callback;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadAlloc;
import com.winlator.xserver.errors.BadFence;
import com.winlator.xserver.errors.BadIdChoice;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadMatch;
import com.winlator.xserver.errors.BadValue;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.events.Event;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

public class SyncExtension extends Extension {
    private final SparseBooleanArray fences = new SparseBooleanArray();
    private final SparseLongArray shmFences = new SparseLongArray();
    private final SparseLongArray counters = new SparseLongArray();
    private final SparseArray<XClient> counterOwners = new SparseArray<>();
    private final SparseArray<Alarm> alarms = new SparseArray<>();
    private final Callback<XClient> onClientDestroy = this::freeClientResources;

    static {
        System.loadLibrary("winlator");
    }

    private static abstract class ClientOpcodes {
        private static final byte INITIALIZE = 0;
        private static final byte LIST_SYSTEM_COUNTERS = 1;
        private static final byte CREATE_COUNTER = 2;
        private static final byte SET_COUNTER = 3;
        private static final byte CHANGE_COUNTER = 4;
        private static final byte QUERY_COUNTER = 5;
        private static final byte DESTROY_COUNTER = 6;
        private static final byte CREATE_ALARM = 8;
        private static final byte CHANGE_ALARM = 9;
        private static final byte DESTROY_ALARM = 11;
        private static final byte CREATE_FENCE = 14;
        private static final byte TRIGGER_FENCE = 15;
        private static final byte RESET_FENCE = 16;
        private static final byte DESTROY_FENCE = 17;
        private static final byte AWAIT_FENCE = 19;
    }

    private enum TestType {POSITIVE_TRANSITION, NEGATIVE_TRANSITION, POSITIVE_COMPARISON, NEGATIVE_COMPARISON}

    private static class Alarm {
        private final XClient client;
        private int counter;
        private boolean relative;
        private long value;
        private TestType testType = TestType.POSITIVE_COMPARISON;
        private long delta = 1;
        private boolean events = true;
        private boolean active = true;

        private Alarm(XClient client) {
            this.client = client;
        }

        private boolean test(long oldValue, long newValue) {
            switch (testType) {
                case POSITIVE_TRANSITION:
                    return oldValue < value && newValue >= value;
                case NEGATIVE_TRANSITION:
                    return oldValue > value && newValue <= value;
                case POSITIVE_COMPARISON:
                    return newValue >= value;
                default:
                    return newValue <= value;
            }
        }
    }

    private static class AlarmNotify extends Event {
        private final int alarm;
        private final long counterValue;
        private final long alarmValue;
        private final boolean active;

        private AlarmNotify(int code, int alarm, long counterValue, long alarmValue, boolean active) {
            super(code);
            this.alarm = alarm;
            this.counterValue = counterValue;
            this.alarmValue = alarmValue;
            this.active = active;
        }

        @Override
        public void send(short sequenceNumber, XOutputStream outputStream) throws IOException {
            try (XStreamLock lock = outputStream.lock()) {
                outputStream.writeByte(code);
                outputStream.writeByte((byte)1);
                outputStream.writeShort(sequenceNumber);
                outputStream.writeInt(alarm);
                outputStream.writeInt((int)(counterValue >> 32));
                outputStream.writeInt((int)counterValue);
                outputStream.writeInt((int)(alarmValue >> 32));
                outputStream.writeInt((int)alarmValue);
                outputStream.writeInt((int)System.currentTimeMillis());
                outputStream.writeByte((byte)(active ? 0 : 1));
                outputStream.writePad(3);
            }
        }
    }

    public SyncExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
    }

    @Override
    public byte getEventCount() {
        return 2;
    }

    @Override
    public String getName() {
        return "SYNC";
    }

    @Override
    public byte getErrorCount() {
        return 1;
    }

    public void setTriggered(int id) {
        synchronized (fences) {
            if (fences.indexOfKey(id) >= 0) trigger(id);
        }
    }

    public void createShmFence(int id, int fd, boolean initiallyTriggered) throws XRequestError {
        synchronized (fences) {
            if (fences.indexOfKey(id) >= 0) throw new BadIdChoice(id);

            long shmFence = mapShmFence(fd);
            if (shmFence == 0) throw new BadAlloc();

            fences.put(id, false);
            shmFences.put(id, shmFence);
            if (initiallyTriggered) trigger(id);
        }
    }

    private void trigger(int id) {
        fences.put(id, true);
        long shmFence = shmFences.get(id);
        if (shmFence != 0) triggerShmFence(shmFence);
    }

    private boolean isTriggered(int id) {
        long shmFence = shmFences.get(id);
        return shmFence != 0 ? isShmFenceTriggered(shmFence) : fences.get(id);
    }

    private boolean isAnyTriggered(int[] ids) throws XRequestError {
        synchronized (fences) {
            for (int id : ids) {
                if (fences.indexOfKey(id) < 0) throw new BadFence(id);
                if (isTriggered(id)) return true;
            }
            return false;
        }
    }

    private void createFence(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        synchronized (fences) {
            inputStream.skip(4);
            int id = inputStream.readInt();

            if (fences.indexOfKey(id) >= 0) throw new BadIdChoice(id);

            boolean initiallyTriggered = inputStream.readByte() == 1;
            inputStream.skip(3);

            fences.put(id, initiallyTriggered);
        }
    }

    private void triggerFence(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        synchronized (fences) {
            int id = inputStream.readInt();
            if (fences.indexOfKey(id) < 0) throw new BadFence(id);
            trigger(id);
        }
    }

    private void resetFence(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        synchronized (fences) {
            int id = inputStream.readInt();
            if (fences.indexOfKey(id) < 0) throw new BadFence(id);

            if (!isTriggered(id)) throw new BadMatch();

            fences.put(id, false);
            long shmFence = shmFences.get(id);
            if (shmFence != 0) resetShmFence(shmFence);
        }
    }

    private void destroyFence(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        synchronized (fences) {
            int id = inputStream.readInt();
            if (fences.indexOfKey(id) < 0) throw new BadFence(id);
            fences.delete(id);

            long shmFence = shmFences.get(id);
            if (shmFence != 0) {
                unmapShmFence(shmFence);
                shmFences.delete(id);
            }
        }
    }

    private void awaitFence(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int length = client.getRemainingRequestLength();
        int[] ids = new int[length / 4];
        int i = 0;

        while (length != 0) {
            ids[i++] = inputStream.readInt();
            length -= 4;
        }

        int busyWaitIter = 0;
        while (!isAnyTriggered(ids)) {
            try {
                if (busyWaitIter++ < 500) {
                    Thread.yield();
                }
                else TimeUnit.MICROSECONDS.sleep(100);
            }
            catch (InterruptedException e) {
                break;
            }
        }
    }

    private static long readInt64(XInputStream inputStream) {
        long high = inputStream.readInt();
        return (high << 32) | (inputStream.readInt() & 0xffffffffL);
    }

    private void initialize(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(4);
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeByte((byte)3);
            outputStream.writeByte((byte)1);
            outputStream.writePad(22);
        }
    }

    private void listSystemCounters(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeInt(0);
            outputStream.writePad(20);
        }
    }

    private void setCounterValue(int id, long value) {
        long oldValue = counters.get(id);
        counters.put(id, value);
        for (int i = 0; i < alarms.size(); i++) {
            Alarm alarm = alarms.valueAt(i);
            if (alarm.counter == id) checkAlarm(alarms.keyAt(i), alarm, oldValue, value);
        }
    }

    private void checkAlarm(int id, Alarm alarm, long oldValue, long value) {
        if (!alarm.active || !alarm.test(oldValue, value)) return;
        boolean comparison = alarm.testType == TestType.POSITIVE_COMPARISON || alarm.testType == TestType.NEGATIVE_COMPARISON;
        if (comparison && alarm.delta == 0) alarm.active = false;
        // a comparison alarm moves its value on by delta until the test fails again, a transition alarm once
        if (!comparison) alarm.value += alarm.delta;
        for (int i = 0; alarm.active && comparison && alarm.test(oldValue, value) && i < 1000; i++) alarm.value += alarm.delta;
        if (alarm.events) alarm.client.sendEvent(new AlarmNotify(getFirstEventId() + 1, id, value, alarm.value, alarm.active));
    }

    private void createCounter(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        int id = inputStream.readInt();
        long value = readInt64(inputStream);
        if (!client.isValidResourceId(id)) throw new BadIdChoice(id);
        synchronized (fences) {
            if (counters.indexOfKey(id) >= 0) throw new BadIdChoice(id);
            counters.put(id, value);
            counterOwners.put(id, client);
        }
        client.addOnDestroyListener(onClientDestroy);
    }

    private void setCounter(XClient client, XInputStream inputStream, XOutputStream outputStream, boolean change) throws XRequestError {
        int id = inputStream.readInt();
        long value = readInt64(inputStream);
        synchronized (fences) {
            if (counters.indexOfKey(id) < 0) throw new BadValue(id);
            setCounterValue(id, change ? counters.get(id) + value : value);
        }
    }

    private void queryCounter(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int id = inputStream.readInt();
        long value;
        synchronized (fences) {
            if (counters.indexOfKey(id) < 0) throw new BadValue(id);
            value = counters.get(id);
        }

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeInt((int)(value >> 32));
            outputStream.writeInt((int)value);
            outputStream.writePad(16);
        }
    }

    private void destroyCounter(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        int id = inputStream.readInt();
        synchronized (fences) {
            if (counters.indexOfKey(id) < 0) throw new BadValue(id);
            counters.delete(id);
            counterOwners.delete(id);
        }
    }

    private void changeAlarm(XClient client, XInputStream inputStream, XOutputStream outputStream, boolean create) throws XRequestError {
        int id = inputStream.readInt();
        int valueMask = inputStream.readInt();

        synchronized (fences) {
            Alarm alarm;
            if (create) {
                if (alarms.indexOfKey(id) >= 0) throw new BadIdChoice(id);
                alarm = new Alarm(client);
            }
            else {
                alarm = alarms.get(id);
                if (alarm == null) throw new BadValue(id);
            }

            if ((valueMask & 1) != 0) alarm.counter = inputStream.readInt();
            if ((valueMask & 2) != 0) alarm.relative = inputStream.readInt() == 1;
            if ((valueMask & 4) != 0) alarm.value = readInt64(inputStream);
            if ((valueMask & 8) != 0) alarm.testType = TestType.values()[inputStream.readInt() & 3];
            if ((valueMask & 16) != 0) alarm.delta = readInt64(inputStream);
            if ((valueMask & 32) != 0) alarm.events = inputStream.readInt() != 0;
            client.skipRequest();

            if (alarm.counter != 0 && counters.indexOfKey(alarm.counter) < 0) throw new BadValue(alarm.counter);
            long counterValue = counters.get(alarm.counter);
            if (alarm.relative && (valueMask & 4) != 0) alarm.value += counterValue;
            alarm.active = true;
            if (create) {
                client.addOnDestroyListener(onClientDestroy);
                alarms.put(id, alarm);
            }
            if (alarm.counter != 0) checkAlarm(id, alarm, counterValue, counterValue);
        }
    }

    private void destroyAlarm(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        int id = inputStream.readInt();
        synchronized (fences) {
            if (alarms.indexOfKey(id) < 0) throw new BadValue(id);
            alarms.delete(id);
        }
    }

    private void freeClientResources(XClient client) {
        synchronized (fences) {
            for (int i = alarms.size()-1; i >= 0; i--) {
                if (alarms.valueAt(i).client == client) alarms.removeAt(i);
            }
            for (int i = counterOwners.size()-1; i >= 0; i--) {
                if (counterOwners.valueAt(i) == client) {
                    counters.delete(counterOwners.keyAt(i));
                    counterOwners.removeAt(i);
                }
            }
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();
        switch (opcode) {
            case ClientOpcodes.INITIALIZE:
                initialize(client, inputStream, outputStream);
                break;
            case ClientOpcodes.LIST_SYSTEM_COUNTERS:
                listSystemCounters(client, inputStream, outputStream);
                break;
            case ClientOpcodes.CREATE_COUNTER:
                createCounter(client, inputStream, outputStream);
                break;
            case ClientOpcodes.SET_COUNTER:
                setCounter(client, inputStream, outputStream, false);
                break;
            case ClientOpcodes.CHANGE_COUNTER:
                setCounter(client, inputStream, outputStream, true);
                break;
            case ClientOpcodes.QUERY_COUNTER:
                queryCounter(client, inputStream, outputStream);
                break;
            case ClientOpcodes.DESTROY_COUNTER:
                destroyCounter(client, inputStream, outputStream);
                break;
            case ClientOpcodes.CREATE_ALARM:
                changeAlarm(client, inputStream, outputStream, true);
                break;
            case ClientOpcodes.CHANGE_ALARM:
                changeAlarm(client, inputStream, outputStream, false);
                break;
            case ClientOpcodes.DESTROY_ALARM:
                destroyAlarm(client, inputStream, outputStream);
                break;
            case ClientOpcodes.CREATE_FENCE :
                createFence(client, inputStream, outputStream);
                break;
            case ClientOpcodes.TRIGGER_FENCE:
                triggerFence(client, inputStream, outputStream);
                break;
            case ClientOpcodes.RESET_FENCE:
                resetFence(client, inputStream, outputStream);
                break;
            case ClientOpcodes.DESTROY_FENCE:
                destroyFence(client, inputStream, outputStream);
                break;
            case ClientOpcodes.AWAIT_FENCE:
                awaitFence(client, inputStream, outputStream);
                break;
            default:
                throw new BadImplementation();
        }
    }

    private static native long mapShmFence(int fd);

    private static native void unmapShmFence(long shmFence);

    private static native void triggerShmFence(long shmFence);

    private static native void resetShmFence(long shmFence);

    private static native boolean isShmFenceTriggered(long shmFence);
}
