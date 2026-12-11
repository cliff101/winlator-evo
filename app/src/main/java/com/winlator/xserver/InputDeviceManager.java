package com.winlator.xserver;

import com.winlator.core.Bitmask;
import com.winlator.renderer.FullscreenTransformation;
import com.winlator.winhandler.MouseEventFlags;
import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.events.ButtonPress;
import com.winlator.xserver.events.ButtonRelease;
import com.winlator.xserver.events.EnterNotify;
import com.winlator.xserver.events.Event;
import com.winlator.xserver.events.KeyPress;
import com.winlator.xserver.events.KeyRelease;
import com.winlator.xserver.events.LeaveNotify;
import com.winlator.xserver.events.MappingNotify;
import com.winlator.xserver.extensions.RecordExtension;
import com.winlator.xserver.extensions.XInputExtension;
import com.winlator.xserver.extensions.XkbExtension;
import com.winlator.xserver.events.MotionNotify;
import com.winlator.xserver.events.PointerWindowEvent;

public class InputDeviceManager implements Pointer.OnPointerMotionListener, Keyboard.OnKeyboardListener, WindowManager.OnWindowModificationListener, XResourceManager.OnResourceLifecycleListener {
    private static final byte MOUSE_WHEEL_DELTA = 120;
    private Window pointWindow;
    private final XServer xServer;

    public InputDeviceManager(XServer xServer) {
        this.xServer = xServer;
        pointWindow = xServer.windowManager.rootWindow;
        xServer.windowManager.addOnWindowModificationListener(this);
        xServer.windowManager.addOnResourceLifecycleListener(this);
        xServer.pointer.addOnPointerMotionListener(this);
        xServer.keyboard.addOnKeyboardListener(this);
    }

    @Override
    public void onMapWindow(Window window) {
        updatePointWindow();
    }

    @Override
    public void onUnmapWindow(Window window) {
        updatePointWindow();
    }

    @Override
    public void onChangeWindowZOrder(Window window) {
        updatePointWindow();
    }

    @Override
    public void onUpdateWindowGeometry(Window window, boolean resized) {
        updatePointWindow();
    }

    @Override
    public void onCreateResource(XResource resource) {
        updatePointWindow();
    }

    @Override
    public void onFreeResource(XResource resource) {
        updatePointWindow();
    }

    private void updatePointWindow() {
        Window pointWindow = xServer.windowManager.findPointWindow(xServer.pointer.getClampedX(), xServer.pointer.getClampedY(), true);
        if (pointWindow == null) pointWindow = xServer.windowManager.rootWindow;
        Window previous = this.pointWindow;
        this.pointWindow = pointWindow;
        sendEnterLeaveNotify(previous, pointWindow, PointerWindowEvent.Mode.NORMAL);
    }

    public Window getPointWindow() {
        return pointWindow;
    }

    private void sendEvent(Window window, Bitmask eventMask, Event event) {
        Window grabWindow = xServer.grabManager.getWindow();
        if (grabWindow != null && grabWindow.attributes.isEnabled()) {
            EventListener eventListener = xServer.grabManager.getEventListener();
            if (xServer.grabManager.isOwnerEvents() && window != null) {
                window.sendEvent(eventMask, event, eventListener.client);
            }
            else if (eventListener.isInterestedIn(eventMask)) {
                eventListener.sendEvent(event);
            }
        }
        else if (window != null && window.attributes.isEnabled()) {
            window.sendEvent(eventMask, event);
        }
    }

    // LeaveNotify and EnterNotify as the protocol orders them for the pointer moving from one window to another
    public void sendEnterLeaveNotify(Window from, Window to, PointerWindowEvent.Mode mode) {
        while (from != null && xServer.windowManager.getWindow(from.id) != from) from = from.getParent();
        if (from == null || from == to) return;

        if (to.isAncestorOf(from)) {
            sendPointerWindowEvent(false, PointerWindowEvent.Detail.ANCESTOR, mode, from, null);
            for (Window child = from, window = from.getParent(); window != to; child = window, window = window.getParent()) {
                sendPointerWindowEvent(false, PointerWindowEvent.Detail.VIRTUAL, mode, window, child);
            }
            sendPointerWindowEvent(true, PointerWindowEvent.Detail.INFERIOR, mode, to, null);
        }
        else if (from.isAncestorOf(to)) {
            sendPointerWindowEvent(false, PointerWindowEvent.Detail.INFERIOR, mode, from, null);
            sendEnterNotifies(from, to, PointerWindowEvent.Detail.VIRTUAL, mode);
            sendPointerWindowEvent(true, PointerWindowEvent.Detail.ANCESTOR, mode, to, null);
        }
        else {
            Window common = from.getParent();
            while (common != null && !common.isAncestorOf(to)) common = common.getParent();
            sendPointerWindowEvent(false, PointerWindowEvent.Detail.NONLINEAR, mode, from, null);
            for (Window child = from, window = from.getParent(); window != null && window != common; child = window, window = window.getParent()) {
                sendPointerWindowEvent(false, PointerWindowEvent.Detail.NONLINEAR_VIRTUAL, mode, window, child);
            }
            sendEnterNotifies(common, to, PointerWindowEvent.Detail.NONLINEAR_VIRTUAL, mode);
            sendPointerWindowEvent(true, PointerWindowEvent.Detail.NONLINEAR, mode, to, null);
        }
    }

    private void sendEnterNotifies(Window ancestor, Window window, PointerWindowEvent.Detail detail, PointerWindowEvent.Mode mode) {
        Window parent = window.getParent();
        if (parent == null || parent == ancestor) return;
        sendEnterNotifies(ancestor, parent, detail, mode);
        sendPointerWindowEvent(true, detail, mode, parent, window);
    }

    private void sendPointerWindowEvent(boolean enter, PointerWindowEvent.Detail detail, PointerWindowEvent.Mode mode, Window window, Window child) {
        if (!window.attributes.isEnabled()) return;
        short x = xServer.pointer.getX();
        short y = xServer.pointer.getY();

        FullscreenTransformation fullscreenTransformation = window.getFullscreenTransformation();
        if (fullscreenTransformation != null) {
            short[] transformedPoint = fullscreenTransformation.transformPointerCoords(x, y);
            x = transformedPoint[0];
            y = transformedPoint[1];
        }

        short[] localPoint = window.rootPointToLocal(x, y);
        Window focusedWindow = xServer.windowManager.getFocusedWindow();
        boolean focus = focusedWindow != null && (focusedWindow == window || focusedWindow.isAncestorOf(window));
        Window root = xServer.windowManager.rootWindow;
        int eventId = enter ? Event.ENTER_WINDOW : Event.LEAVE_WINDOW;
        Event event = enter ? new EnterNotify(detail, root, window, child, x, y, localPoint[0], localPoint[1], getKeyButMask(), mode, focus) :
                              new LeaveNotify(detail, root, window, child, x, y, localPoint[0], localPoint[1], getKeyButMask(), mode, focus);

        Window grabWindow = xServer.grabManager.getWindow();
        if (grabWindow != null) {
            EventListener eventListener = xServer.grabManager.getEventListener();
            if (window == grabWindow && eventListener.isInterestedIn(eventId)) {
                eventListener.sendEvent(event);
            }
            else if (xServer.grabManager.isOwnerEvents()) window.sendEvent(eventId, event, eventListener.client);
        }
        else window.sendEvent(eventId, event);

        XInputExtension xInputExtension = xServer.getExtension(XInputExtension.class);
        if (xInputExtension != null) {
            XClient grabClient = grabWindow != null ? xServer.grabManager.getClient() : null;
            xInputExtension.sendEnterLeave(enter, detail, mode, window, child, x, y, localPoint[0], localPoint[1], focus, grabClient);
        }
    }

    @Override
    public void onPointerButtonPress(Pointer.Button button) {
        if (xServer.isRelativeMouseMovementThroughWine()) {
            WinHandler winHandler = xServer.getWinHandler();
            int wheelDelta = button == Pointer.Button.BUTTON_SCROLL_UP ? MOUSE_WHEEL_DELTA : (button == Pointer.Button.BUTTON_SCROLL_DOWN ? -MOUSE_WHEEL_DELTA : 0);
            winHandler.mouseEvent(MouseEventFlags.getFlagFor(button, true), 0, 0, wheelDelta);
        }
        else if (xServer.grabManager.isFrozen()) {
            xServer.grabManager.holdBack(() -> onPointerButtonPress(button));
        }
        else pressButton(button, null);
    }

    public void replayButtonPress(Pointer.Button button, Window replayedGrabWindow) {
        pressButton(button, replayedGrabWindow);
    }

    private void pressButton(Pointer.Button button, Window replayedGrabWindow) {
        Bitmask state = getKeyButMask();
        state.unset(button.flag());
        if (replayedGrabWindow == null) recordInputEvent(RecordExtension.BUTTON_PRESS, button.code(), state);
        Window grabWindow = xServer.grabManager.getWindow();
        XClient passiveGrabClient = null;
        if (grabWindow == null) {
            GrabManager.PassiveGrab passiveGrab = null;
            if (xServer.pointer.getButtonMask().getBits() == button.flag()) {
                int modifiers = xServer.keyboard.getModifiersMask().getBits() & 0xff;
                passiveGrab = xServer.grabManager.findPassiveGrab(pointWindow, button.code(), modifiers, replayedGrabWindow);
            }

            if (passiveGrab != null) {
                xServer.grabManager.activatePassiveGrab(passiveGrab, button);
                passiveGrabClient = passiveGrab.client;
                grabWindow = passiveGrab.window;
                if (passiveGrab.ownerEvents) {
                    for (Window window = pointWindow; window != null && window != passiveGrab.window; window = window.getParent()) {
                        if (passiveGrabClient.isInterestedIn(Event.BUTTON_PRESS, window)) {
                            grabWindow = window;
                            break;
                        }
                    }
                }
            }
            else {
                grabWindow = pointWindow.getAncestorWithEventId(Event.BUTTON_PRESS);
                if (grabWindow != null) xServer.grabManager.activatePointerGrab(grabWindow);
            }
        }

        if (grabWindow != null && grabWindow.attributes.isEnabled()) {
            short x = xServer.pointer.getX();
            short y = xServer.pointer.getY();

            FullscreenTransformation fullscreenTransformation = grabWindow.getFullscreenTransformation();
            if (fullscreenTransformation != null) {
                short[] transformedPoint = fullscreenTransformation.transformPointerCoords(x, y);
                x = transformedPoint[0];
                y = transformedPoint[1];
            }

            short[] localPoint = grabWindow.rootPointToLocal(x, y);
            Window child = grabWindow.isAncestorOf(pointWindow) ? pointWindow : null;
            ButtonPress buttonPress = new ButtonPress(button.code(), xServer.windowManager.rootWindow, grabWindow, child, x, y, localPoint[0], localPoint[1], state);
            if (passiveGrabClient != null) {
                passiveGrabClient.sendEvent(buttonPress);
            }
            else grabWindow.sendEvent(Event.BUTTON_PRESS, buttonPress);
        }
    }

    @Override
    public void onPointerButtonRelease(Pointer.Button button) {
        if (xServer.isRelativeMouseMovementThroughWine()) {
            WinHandler winHandler = xServer.getWinHandler();
            winHandler.mouseEvent(MouseEventFlags.getFlagFor(button, false), 0, 0, 0);
        }
        else if (xServer.grabManager.isFrozen()) {
            xServer.grabManager.holdBack(() -> onPointerButtonRelease(button));
        }
        else {
            Bitmask eventMask = createPointerEventMask();
            Bitmask state = getKeyButMask();
            state.set(button.flag());
            Window grabWindow = xServer.grabManager.getWindow();
            Window window = grabWindow == null || xServer.grabManager.isOwnerEvents() ? pointWindow.getAncestorWithEventMask(eventMask) : null;

            if (grabWindow != null || window != null) {
                Window eventWindow = window != null ? window : grabWindow;

                short x = xServer.pointer.getX();
                short y = xServer.pointer.getY();

                FullscreenTransformation fullscreenTransformation = eventWindow.getFullscreenTransformation();
                if (fullscreenTransformation != null) {
                    short[] transformedPoint = fullscreenTransformation.transformPointerCoords(x, y);
                    x = transformedPoint[0];
                    y = transformedPoint[1];
                }

                short[] localPoint = eventWindow.rootPointToLocal(x, y);
                Window child = eventWindow.isAncestorOf(pointWindow) ? pointWindow : null;
                ButtonRelease buttonRelease = new ButtonRelease(button.code(), xServer.windowManager.rootWindow, eventWindow, child, x, y, localPoint[0], localPoint[1], state);
                sendEvent(window, eventMask, buttonRelease);
            }

            if (xServer.pointer.getButtonMask().isEmpty() && xServer.grabManager.isReleaseWithButtons()) {
                xServer.grabManager.deactivatePointerGrab();
            }
        }
    }

    @Override
    public void onPointerMove(short x, short y) {
        if (xServer.grabManager.isFrozen()) {
            final short heldX = x, heldY = y;
            xServer.grabManager.holdBack(() -> onPointerMove(heldX, heldY));
            return;
        }
        updatePointWindow();
        Bitmask eventMask = createPointerEventMask();
        Window grabWindow = xServer.grabManager.getWindow();
        Window window = grabWindow == null || xServer.grabManager.isOwnerEvents() ? pointWindow.getAncestorWithEventMask(eventMask) : null;

        if (grabWindow != null || window != null) {
            Window eventWindow = window != null ? window : grabWindow;

            FullscreenTransformation fullscreenTransformation = eventWindow.getFullscreenTransformation();
            if (fullscreenTransformation != null) {
                short[] transformedPoint = fullscreenTransformation.transformPointerCoords(x, y);
                x = transformedPoint[0];
                y = transformedPoint[1];
            }

            short[] localPoint = eventWindow.rootPointToLocal(x, y);
            Window child = eventWindow.isAncestorOf(pointWindow) ? pointWindow : null;
            sendEvent(window, eventMask, new MotionNotify(false, xServer.windowManager.rootWindow, eventWindow, child, x, y, localPoint[0], localPoint[1], getKeyButMask()));
        }
    }

    // the window a key event is reported to: a window of the grabbing client or its grab window while the keyboard is grabbed
    private Window getKeyEventWindow(Window focusedWindow, int eventId) {
        Window eventWindow = null;
        if (focusedWindow.isAncestorOf(pointWindow)) eventWindow = pointWindow.getAncestorWithEventId(eventId, focusedWindow);
        if (eventWindow == null && focusedWindow.hasEventListenerFor(eventId)) eventWindow = focusedWindow;

        GrabManager grabManager = xServer.grabManager;
        Window grabWindow = grabManager.getKeyboardGrabWindow();
        if (grabWindow != null && (!grabManager.isKeyboardOwnerEvents() || eventWindow == null ||
                                   !eventWindow.hasClientEventListenerFor(eventId, grabManager.getKeyboardGrabClient()))) {
            eventWindow = grabWindow;
        }
        return eventWindow;
    }

    private void sendKeyEvent(Window eventWindow, int eventId, Event event) {
        XClient grabClient = xServer.grabManager.getKeyboardGrabClient();
        if (grabClient != null) grabClient.sendEvent(event);
        else eventWindow.sendEvent(eventId, event);
    }

    private void recordInputEvent(byte type, byte detail, Bitmask state) {
        RecordExtension recordExtension = xServer.getExtension(RecordExtension.class);
        if (recordExtension == null) return;
        int root = xServer.windowManager.rootWindow.id;
        short x = xServer.pointer.getX();
        short y = xServer.pointer.getY();
        recordExtension.recordDeviceEvent(type, detail, root, root, 0, x, y, x, y, (short)state.getBits());
    }

    @Override
    public void onKeyPress(byte keycode, int keysym) {
        Window focusedWindow = xServer.windowManager.getFocusedWindow();
        if (focusedWindow == null) return;
        updatePointWindow();

        // the state a key event carries is the one before it: a modifier's own press does not include it yet
        Bitmask keyButMask = getKeyButMask();
        if (Keyboard.isModifier(keycode)) keyButMask.unset(Keyboard.getModifierFlag(keycode));
        recordInputEvent(RecordExtension.KEY_PRESS, keycode, keyButMask);

        GrabManager grabManager = xServer.grabManager;
        if (xServer.isLinuxDesktop() && grabManager.getKeyboardGrabWindow() == null) {
            GrabManager.PassiveKeyGrab grab = grabManager.findPassiveKeyGrab(focusedWindow, keycode, keyButMask.getBits() & 0xff);
            if (grab != null) grabManager.activateKeyboardGrab(grab.window, grab.client, grab.ownerEvents, keycode);
        }

        Window eventWindow = getKeyEventWindow(focusedWindow, Event.KEY_PRESS);
        if (eventWindow == null || !eventWindow.attributes.isEnabled()) return;
        Window child = eventWindow.isAncestorOf(pointWindow) ? pointWindow : null;

        short x = xServer.pointer.getX();
        short y = xServer.pointer.getY();

        FullscreenTransformation fullscreenTransformation = eventWindow.getFullscreenTransformation();
        if (fullscreenTransformation != null) {
            short[] transformedPoint = fullscreenTransformation.transformPointerCoords(x, y);
            x = transformedPoint[0];
            y = transformedPoint[1];
        }

        short[] localPoint = eventWindow.rootPointToLocal(x, y);
        if (keysym != 0 && !xServer.keyboard.hasKeysym(keycode, keysym)) {
            xServer.keyboard.setKeysyms(keycode, keysym, keysym);
            eventWindow.sendEvent(new MappingNotify(MappingNotify.Request.KEYBOARD, keycode, 1));
            XkbExtension xkbExtension = xServer.getExtension(XkbExtension.class);
            if (xkbExtension != null) xkbExtension.onKeysymsChanged(keycode);
        }

        sendKeyEvent(eventWindow, Event.KEY_PRESS, new KeyPress(keycode, xServer.windowManager.rootWindow, eventWindow, child, x, y, localPoint[0], localPoint[1], keyButMask));
    }

    @Override
    public void onKeyRelease(byte keycode) {
        // its own modifier is still in the state of a release
        Bitmask keyButMask = getKeyButMask();
        if (Keyboard.isModifier(keycode)) keyButMask.set(Keyboard.getModifierFlag(keycode));
        recordInputEvent(RecordExtension.KEY_RELEASE, keycode, keyButMask);
        Window focusedWindow = xServer.windowManager.getFocusedWindow();
        if (focusedWindow == null) return;
        updatePointWindow();

        Window eventWindow = getKeyEventWindow(focusedWindow, Event.KEY_RELEASE);
        if (eventWindow == null || !eventWindow.attributes.isEnabled()) {
            xServer.grabManager.onKeyRelease(keycode);
            return;
        }
        Window child = eventWindow.isAncestorOf(pointWindow) ? pointWindow : null;

        short x = xServer.pointer.getX();
        short y = xServer.pointer.getY();

        FullscreenTransformation fullscreenTransformation = eventWindow.getFullscreenTransformation();
        if (fullscreenTransformation != null) {
            short[] transformedPoint = fullscreenTransformation.transformPointerCoords(x, y);
            x = transformedPoint[0];
            y = transformedPoint[1];
        }

        short[] localPoint = eventWindow.rootPointToLocal(x, y);
        sendKeyEvent(eventWindow, Event.KEY_RELEASE, new KeyRelease(keycode, xServer.windowManager.rootWindow, eventWindow, child, x, y, localPoint[0], localPoint[1], keyButMask));
        xServer.grabManager.onKeyRelease(keycode);
    }

    private Bitmask createPointerEventMask() {
        Bitmask eventMask = new Bitmask();
        eventMask.set(Event.POINTER_MOTION);

        Bitmask buttonMask = xServer.pointer.getButtonMask();
        if (!buttonMask.isEmpty()) {
            eventMask.set(Event.BUTTON_MOTION);

            if (buttonMask.isSet(Pointer.Button.BUTTON_LEFT.flag())) {
                eventMask.set(Event.BUTTON1_MOTION);
            }
            if (buttonMask.isSet(Pointer.Button.BUTTON_MIDDLE.flag())) {
                eventMask.set(Event.BUTTON2_MOTION);
            }
            if (buttonMask.isSet(Pointer.Button.BUTTON_RIGHT.flag())) {
                eventMask.set(Event.BUTTON3_MOTION);
            }
            if (buttonMask.isSet(Pointer.Button.BUTTON_SCROLL_UP.flag())) {
                eventMask.set(Event.BUTTON4_MOTION);
            }
            if (buttonMask.isSet(Pointer.Button.BUTTON_SCROLL_DOWN.flag())) {
                eventMask.set(Event.BUTTON5_MOTION);
            }
        }
        return eventMask;
    }

    public Bitmask getKeyButMask() {
        Bitmask keyButMask = new Bitmask();
        keyButMask.join(xServer.pointer.getButtonMask());
        keyButMask.join(xServer.keyboard.getModifiersMask());
        return keyButMask;
    }
}
