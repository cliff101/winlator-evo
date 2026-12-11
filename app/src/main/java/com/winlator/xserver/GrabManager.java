package com.winlator.xserver;

import com.winlator.core.Bitmask;
import com.winlator.xserver.errors.BadAccess;
import com.winlator.xserver.events.Event;
import com.winlator.xserver.events.PointerWindowEvent;
import com.winlator.xserver.extensions.RecordExtension;

import java.util.ArrayDeque;
import java.util.ArrayList;

public class GrabManager implements WindowManager.OnWindowModificationListener, XResourceManager.OnResourceLifecycleListener {
    public static final byte ANY_BUTTON = 0;
    public static final byte ANY_KEY = 0;
    public static final int ANY_MODIFIER = 1<<15;
    public static final byte ALLOW_ASYNC_POINTER = 0;
    public static final byte ALLOW_SYNC_POINTER = 1;
    public static final byte ALLOW_REPLAY_POINTER = 2;
    public static final byte ALLOW_ASYNC_BOTH = 6;
    public static final byte ALLOW_SYNC_BOTH = 7;
    private Window window;
    private boolean ownerEvents;
    private boolean releaseWithButtons;
    private EventListener eventListener;
    private Window confineTo;
    private final XServer xServer;
    private final ArrayList<PassiveGrab> passiveGrabs = new ArrayList<>();
    // a synchronous grab holds pointer events back until its client allows them (window managers focus a window on a click this way)
    private boolean frozen;
    private Pointer.Button frozenButton;
    private final ArrayDeque<Runnable> heldEvents = new ArrayDeque<>();
    private Window keyboardGrabWindow;
    private XClient keyboardGrabClient;
    private boolean keyboardOwnerEvents;
    // the key whose release ends a grab started by a passive key grab
    private byte keyboardGrabKey;
    private final ArrayList<PassiveKeyGrab> passiveKeyGrabs = new ArrayList<>();

    public static class PassiveKeyGrab {
        public final XClient client;
        public final Window window;
        public final byte key;
        public final int modifiers;
        public final boolean ownerEvents;

        public PassiveKeyGrab(XClient client, Window window, byte key, int modifiers, boolean ownerEvents) {
            this.client = client;
            this.window = window;
            this.key = key;
            this.modifiers = modifiers;
            this.ownerEvents = ownerEvents;
        }

        private boolean matches(byte key, int modifiers) {
            return (this.key == ANY_KEY || this.key == key) && (this.modifiers == ANY_MODIFIER || this.modifiers == modifiers);
        }
    }

    public static class PassiveGrab {
        public final XClient client;
        public final Window window;
        public final byte button;
        public final int modifiers;
        public final boolean ownerEvents;
        public final Bitmask eventMask;
        public final boolean synchronous;

        public PassiveGrab(XClient client, Window window, byte button, int modifiers, boolean ownerEvents, Bitmask eventMask, boolean synchronous) {
            this.client = client;
            this.window = window;
            this.button = button;
            this.modifiers = modifiers;
            this.ownerEvents = ownerEvents;
            this.eventMask = eventMask;
            this.synchronous = synchronous;
        }

        private boolean matches(byte button, int modifiers) {
            return (this.button == ANY_BUTTON || this.button == button) && (this.modifiers == ANY_MODIFIER || this.modifiers == modifiers);
        }
    }

    public GrabManager(XServer xServer) {
        this.xServer = xServer;
        xServer.windowManager.addOnWindowModificationListener(this);
        xServer.windowManager.addOnResourceLifecycleListener(this);
    }

    @Override
    public void onUnmapWindow(Window window) {
        // a Linux desktop keeps a grab until its own windows stop being viewable, Windows containers drop it on any unmap as they always have
        boolean grabLost = !xServer.isLinuxDesktop() || (this.window != null && this.window.getMapState() != Window.MapState.VIEWABLE) ||
            (confineTo != null && confineTo.getMapState() != Window.MapState.VIEWABLE);
        if (window != null && window.getMapState() != Window.MapState.VIEWABLE && grabLost) {
            deactivatePointerGrab();
        }
        if (keyboardGrabWindow != null && keyboardGrabWindow.getMapState() != Window.MapState.VIEWABLE) {
            releaseKeyboardGrab();
        }
    }

    @Override
    public void onFreeResource(XResource resource) {
        if (resource instanceof Window) {
            passiveGrabs.removeIf((grab) -> grab.window == resource);
            passiveKeyGrabs.removeIf((grab) -> grab.window == resource);
            if (keyboardGrabWindow == resource) releaseKeyboardGrab();
        }
    }

    public Window getKeyboardGrabWindow() {
        return keyboardGrabWindow;
    }

    public XClient getKeyboardGrabClient() {
        return keyboardGrabClient;
    }

    public boolean isKeyboardOwnerEvents() {
        return keyboardOwnerEvents;
    }

    public void activateKeyboardGrab(Window window, XClient client, boolean ownerEvents, byte key) {
        keyboardGrabWindow = window;
        keyboardGrabClient = client;
        keyboardOwnerEvents = ownerEvents;
        keyboardGrabKey = key;
    }

    public void deactivateKeyboardGrab() {
        keyboardGrabWindow = null;
        keyboardGrabClient = null;
        keyboardGrabKey = 0;
    }

    // a grab ending without UngrabKeyboard still has to reach the clients that follow grabs through RECORD
    private void releaseKeyboardGrab() {
        XClient client = keyboardGrabClient;
        deactivateKeyboardGrab();
        RecordExtension recordExtension = xServer.getExtension(RecordExtension.class);
        if (client != null && recordExtension != null) recordExtension.recordRequest(client, ClientOpcodes.UNGRAB_KEYBOARD, (byte)0, 0);
    }

    public void onKeyRelease(byte key) {
        if (keyboardGrabKey != 0 && keyboardGrabKey == key) deactivateKeyboardGrab();
    }

    public void addPassiveKeyGrab(PassiveKeyGrab grab) throws BadAccess {
        for (int i = passiveKeyGrabs.size()-1; i >= 0; i--) {
            PassiveKeyGrab other = passiveKeyGrabs.get(i);
            if (other.window == grab.window && other.key == grab.key && other.modifiers == grab.modifiers) {
                if (other.client != grab.client) throw new BadAccess();
                passiveKeyGrabs.remove(i);
            }
        }
        passiveKeyGrabs.add(grab);
    }

    public void removePassiveKeyGrabs(XClient client, Window window, byte key, int modifiers) {
        passiveKeyGrabs.removeIf((grab) -> grab.client == client && grab.window == window &&
            (key == ANY_KEY || grab.key == key) && (modifiers == ANY_MODIFIER || grab.modifiers == modifiers));
    }

    // the outermost matching grab from the root to the focus window
    public PassiveKeyGrab findPassiveKeyGrab(Window focusWindow, byte key, int modifiers) {
        PassiveKeyGrab found = null;
        for (Window window = focusWindow; window != null; window = window.getParent()) {
            for (PassiveKeyGrab grab : passiveKeyGrabs) {
                if (grab.window == window && grab.matches(key, modifiers)) {
                    found = grab;
                    break;
                }
            }
        }
        return found;
    }

    public Window getWindow() {
        return window;
    }

    public Window getConfineTo() {
        return confineTo;
    }

    public void setConfineTo(Window confineTo) {
        if (this.confineTo == confineTo) return;
        this.confineTo = confineTo;
        xServer.onPointerCaptureChanged();
    }

    public boolean isOwnerEvents() {
        return ownerEvents;
    }

    public boolean isReleaseWithButtons() {
        return releaseWithButtons;
    }

    public EventListener getEventListener() {
        return eventListener;
    }

    public XClient getClient() {
        return eventListener != null ? eventListener.client : null;
    }

    public void deactivatePointerGrab() {
        if (window != null) {
            Window grabWindow = window;
            window = null;
            eventListener = null;
            setConfineTo(null);
            xServer.inputDeviceManager.sendEnterLeaveNotify(grabWindow, xServer.inputDeviceManager.getPointWindow(), PointerWindowEvent.Mode.UNGRAB);
        }
        if (frozen) {
            frozen = false;
            frozenButton = null;
            releaseHeldEvents();
        }
    }

    private void activatePointerGrab(Window window, EventListener eventListener, boolean ownerEvents, boolean releaseWithButtons) {
        if (this.window == null) {
            xServer.inputDeviceManager.sendEnterLeaveNotify(xServer.inputDeviceManager.getPointWindow(), window, PointerWindowEvent.Mode.GRAB);
        }
        this.window = window;
        this.releaseWithButtons = releaseWithButtons;
        this.ownerEvents = ownerEvents;
        this.eventListener = eventListener;
    }

    public void activatePointerGrab(Window window, boolean ownerEvents, Bitmask eventMask, XClient client) {
        activatePointerGrab(window, new EventListener(client, eventMask), ownerEvents, false);
    }

    public void activatePointerGrab(Window window) {
        EventListener eventListener = window.getButtonPressListener();
        activatePointerGrab(window, eventListener, eventListener.isInterestedIn(Event.OWNER_GRAB_BUTTON), true);
    }

    public void activatePassiveGrab(PassiveGrab grab, Pointer.Button button) {
        Bitmask eventMask = new Bitmask(grab.eventMask.getBits() | Event.BUTTON_PRESS | Event.BUTTON_RELEASE);
        activatePointerGrab(grab.window, new EventListener(grab.client, eventMask), grab.ownerEvents, true);
        if (grab.synchronous) {
            frozen = true;
            frozenButton = button;
        }
    }

    public void addPassiveGrab(PassiveGrab grab) throws BadAccess {
        for (int i = passiveGrabs.size()-1; i >= 0; i--) {
            PassiveGrab other = passiveGrabs.get(i);
            if (other.window == grab.window && other.button == grab.button && other.modifiers == grab.modifiers) {
                if (other.client != grab.client) throw new BadAccess();
                passiveGrabs.remove(i);
            }
        }
        passiveGrabs.add(grab);
    }

    public void removePassiveGrabs(XClient client, Window window, byte button, int modifiers) {
        passiveGrabs.removeIf((grab) -> grab.client == client && grab.window == window &&
            (button == ANY_BUTTON || grab.button == button) && (modifiers == ANY_MODIFIER || grab.modifiers == modifiers));
    }

    public void removeClient(XClient client) {
        passiveGrabs.removeIf((grab) -> grab.client == client);
        passiveKeyGrabs.removeIf((grab) -> grab.client == client);
        if (getClient() == client) deactivatePointerGrab();
        if (keyboardGrabClient == client) releaseKeyboardGrab();
    }

    // the outermost matching grab from the root to the window under the pointer, only below the window of a replayed grab
    public PassiveGrab findPassiveGrab(Window pointWindow, byte button, int modifiers, Window replayedGrabWindow) {
        PassiveGrab found = null;
        for (Window window = pointWindow; window != null && window != replayedGrabWindow; window = window.getParent()) {
            for (PassiveGrab grab : passiveGrabs) {
                if (grab.window == window && grab.matches(button, modifiers)) {
                    found = grab;
                    break;
                }
            }
        }
        return found;
    }

    public boolean isFrozen() {
        return frozen;
    }

    public void holdBack(Runnable event) {
        heldEvents.add(event);
    }

    public void allowEvents(XClient client, byte mode) {
        if (!frozen || getClient() != client) return;
        switch (mode) {
            case ALLOW_REPLAY_POINTER: {
                Window grabWindow = window;
                Pointer.Button button = frozenButton;
                frozen = false;
                frozenButton = null;
                deactivatePointerGrab();
                xServer.inputDeviceManager.replayButtonPress(button, grabWindow);
                releaseHeldEvents();
                break;
            }
            case ALLOW_ASYNC_POINTER:
            case ALLOW_SYNC_POINTER:
            case ALLOW_ASYNC_BOTH:
            case ALLOW_SYNC_BOTH:
                frozen = false;
                frozenButton = null;
                releaseHeldEvents();
                break;
        }
    }

    private void releaseHeldEvents() {
        while (!frozen && !heldEvents.isEmpty()) heldEvents.poll().run();
    }
}
