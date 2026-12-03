package com.winlator.xserver.extensions;

import android.util.SparseBooleanArray;
import android.util.SparseLongArray;

import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadAlloc;
import com.winlator.xserver.errors.BadFence;
import com.winlator.xserver.errors.BadIdChoice;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadMatch;
import com.winlator.xserver.errors.XRequestError;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

public class SyncExtension extends Extension {
    private final SparseBooleanArray fences = new SparseBooleanArray();
    private final SparseLongArray shmFences = new SparseLongArray();

    static {
        System.loadLibrary("winlator");
    }

    private static abstract class ClientOpcodes {
        private static final byte CREATE_FENCE = 14;
        private static final byte TRIGGER_FENCE = 15;
        private static final byte RESET_FENCE = 16;
        private static final byte DESTROY_FENCE = 17;
        private static final byte AWAIT_FENCE = 19;
    }

    public SyncExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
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

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();
        switch (opcode) {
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
