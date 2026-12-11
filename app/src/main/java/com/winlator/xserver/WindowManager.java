package com.winlator.xserver;

import android.util.SparseArray;

import com.winlator.core.Bitmask;
import com.winlator.xconnector.XInputStream;
import com.winlator.xserver.errors.BadIdChoice;
import com.winlator.xserver.errors.BadMatch;
import com.winlator.xserver.errors.BadValue;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.events.ConfigureNotify;
import com.winlator.xserver.events.ConfigureRequest;
import com.winlator.xserver.events.DestroyNotify;
import com.winlator.xserver.events.Event;
import com.winlator.xserver.events.Expose;
import com.winlator.xserver.events.FocusEvent;
import com.winlator.xserver.events.MapNotify;
import com.winlator.xserver.events.MapRequest;
import com.winlator.xserver.events.RawEvent;
import com.winlator.xserver.events.ReparentNotify;
import com.winlator.xserver.events.ResizeRequest;
import com.winlator.xserver.events.UnmapNotify;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

public class WindowManager extends XResourceManager {
    public enum FocusRevertTo {NONE, POINTER_ROOT, PARENT}
    public final Window rootWindow;
    private final SparseArray<Window> windows = new SparseArray<>();
    public final DrawableManager drawableManager;
    private Window focusedWindow;
    private FocusRevertTo focusRevertTo = FocusRevertTo.NONE;
    private final ArrayList<OnWindowModificationListener> onWindowModificationListeners = new ArrayList<>();

    public interface OnWindowModificationListener {
        default void onMapWindow(Window window) {}

        default void onUnmapWindow(Window window) {}

        default void onChangeWindowZOrder(Window window) {}

        default void onUpdateWindowContent(Window window) {}

        default void onUpdateWindowGeometry(Window window, boolean resized) {}

        default void onUpdateWindowAttributes(Window window, Bitmask mask) {}

        default void onUpdateWindowShape(Window window) {}

        default void onModifyWindowProperty(Window window, Property property) {}
    }

    public WindowManager(ScreenInfo screenInfo, DrawableManager drawableManager) {
        this.drawableManager = drawableManager;
        int id = IDGenerator.generate();
        Drawable drawable = drawableManager.createDrawable(id, screenInfo.width, screenInfo.height, drawableManager.getVisual());
        rootWindow = new Window(id, drawable, 0, 0, screenInfo.width, screenInfo.height, null);
        rootWindow.attributes.setMapped(true);
        windows.put(id, rootWindow);
    }

    public Window getWindow(int id) {
        return windows.get(id);
    }

    // a window of the server itself, outside the window tree, that clients can address
    public Window createInternalWindow() {
        int id = IDGenerator.generate();
        Window window = new Window(id, null, (short)0, (short)0, (short)1, (short)1, null);
        window.attributes.setWindowClass(WindowAttributes.WindowClass.INPUT_ONLY);
        windows.put(id, window);
        return window;
    }

    public ArrayList<Window> findDialogWindows(int id) {
        ArrayList<Window> result = new ArrayList<>();
        for (int i = 0; i < windows.size(); i++) {
            Window window = windows.valueAt(i);
            if (window != null && window.getTransientFor() == id && window.isDialogBox()) result.add(window);
        }
        return result;
    }

    // asks the window manager of the desktop to activate the window, as pagers do
    public void requestActivation(Window window) {
        ByteBuffer data = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
        data.put((byte)33);
        data.put((byte)32);
        data.putShort((short)0);
        data.putInt(window.id);
        data.putInt(Atom.internAtom("_NET_ACTIVE_WINDOW"));
        data.putInt(2);
        rootWindow.sendEvent(new Bitmask(Event.SUBSTRUCTURE_REDIRECT | Event.SUBSTRUCTURE_NOTIFY), new RawEvent(data.array()));
    }

    public Window findWindowWithProcessId(int processId) {
        for (int i = 0; i < windows.size(); i++) {
            Window window = windows.valueAt(i);
            if (window != null && window.getProcessId() == processId) return window;
        }
        return null;
    }

    public void destroyWindow(int id) {
        Window window = getWindow(id);
        if (window != null && rootWindow.id != id) {
            unmapWindow(window);
            removeAllSubwindowsAndWindow(window);
        }
    }

    private void removeAllSubwindowsAndWindow(Window window) {
        List<Window> children = new ArrayList<>(window.getChildren());
        for (Window child : children) removeAllSubwindowsAndWindow(child);

        Window parent = window.getParent();
        window.sendEvent(Event.STRUCTURE_NOTIFY, new DestroyNotify(window, window));
        parent.sendEvent(Event.SUBSTRUCTURE_NOTIFY, new DestroyNotify(parent, window));
        windows.remove(window.id);
        if (window.isInputOutput()) drawableManager.removeDrawable(window.getContent().id);
        triggerOnFreeResourceListener(window);
        if (window == focusedWindow) revertFocus();
        parent.removeChild(window);
    }

    public void mapWindow(Window window, XClient client) {
        if (!window.attributes.isMapped()) {
            Window parent = window.getParent();
            if (!parent.hasOtherClientEventListenerFor(Event.SUBSTRUCTURE_REDIRECT, client) || window.attributes.isOverrideRedirect()) {
                window.attributes.setMapped(true);
                window.sendEvent(Event.STRUCTURE_NOTIFY, new MapNotify(window, window));
                parent.sendEvent(Event.SUBSTRUCTURE_NOTIFY, new MapNotify(parent, window));
                window.sendEvent(Event.EXPOSURE, new Expose(window));
                triggerOnMapWindow(window);
            }
            else parent.sendEvent(Event.SUBSTRUCTURE_REDIRECT, new MapRequest(parent, window));
        }
    }

    public void unmapWindow(Window window) {
        if (rootWindow.id != window.id && window.attributes.isMapped()) {
            window.attributes.setMapped(false);
            Window parent = window.getParent();
            window.sendEvent(Event.STRUCTURE_NOTIFY, new UnmapNotify(window, window));
            parent.sendEvent(Event.SUBSTRUCTURE_NOTIFY, new UnmapNotify(parent, window));
            if (window == focusedWindow) revertFocus();
            triggerOnUnmapWindow(window);
        }
    }

    public void mapSubWindows(Window window, XClient client) {
        List<Window> children = window.getChildren();
        for (int i = children.size() - 1; i >= 0; i--) mapWindow(children.get(i), client);
    }

    public Window getFocusedWindow() {
        return focusedWindow;
    }

    public void revertFocus() {
        switch (focusRevertTo) {
            case NONE:
                setFocus(null, focusRevertTo);
                break;
            case POINTER_ROOT:
                setFocus(rootWindow, focusRevertTo);
                break;
            case PARENT:
                if (focusedWindow.getParent() != null) setFocus(focusedWindow.getParent(), focusRevertTo);
                break;
        }
    }

    public void setFocus(Window focusedWindow, FocusRevertTo focusRevertTo) {
        Window previous = this.focusedWindow;
        this.focusedWindow = focusedWindow;
        this.focusRevertTo = focusRevertTo;
        if (previous != focusedWindow) sendFocusEvents(previous, focusedWindow);
    }

    private void sendFocusEvent(boolean focusIn, FocusEvent.Detail detail, Window window) {
        if (windows.get(window.id) == window) {
            window.sendEvent(Event.FOCUS_CHANGE, new FocusEvent(focusIn, detail, window, FocusEvent.Mode.NORMAL));
        }
    }

    // the windows strictly between an ancestor (null: above the root) and a window, from the top down
    private static ArrayList<Window> windowsBetween(Window ancestor, Window window) {
        ArrayList<Window> path = new ArrayList<>();
        for (Window parent = window.getParent(); parent != null && parent != ancestor; parent = parent.getParent()) path.add(0, parent);
        return path;
    }

    // FocusOut and FocusIn as the protocol orders them for the focus moving from one window to another (null: none)
    private void sendFocusEvents(Window from, Window to) {
        if (from != null && to != null) {
            if (to.isAncestorOf(from)) {
                sendFocusEvent(false, FocusEvent.Detail.ANCESTOR, from);
                for (Window window = from.getParent(); window != to; window = window.getParent()) sendFocusEvent(false, FocusEvent.Detail.VIRTUAL, window);
                sendFocusEvent(true, FocusEvent.Detail.INFERIOR, to);
            }
            else if (from.isAncestorOf(to)) {
                sendFocusEvent(false, FocusEvent.Detail.INFERIOR, from);
                for (Window window : windowsBetween(from, to)) sendFocusEvent(true, FocusEvent.Detail.VIRTUAL, window);
                sendFocusEvent(true, FocusEvent.Detail.ANCESTOR, to);
            }
            else {
                Window common = from.getParent();
                while (common != null && !common.isAncestorOf(to)) common = common.getParent();
                sendFocusEvent(false, FocusEvent.Detail.NONLINEAR, from);
                for (Window window = from.getParent(); window != null && window != common; window = window.getParent()) sendFocusEvent(false, FocusEvent.Detail.NONLINEAR_VIRTUAL, window);
                for (Window window : windowsBetween(common, to)) sendFocusEvent(true, FocusEvent.Detail.NONLINEAR_VIRTUAL, window);
                sendFocusEvent(true, FocusEvent.Detail.NONLINEAR, to);
            }
        }
        else if (from != null) {
            sendFocusEvent(false, FocusEvent.Detail.NONLINEAR, from);
            for (Window window = from.getParent(); window != null; window = window.getParent()) sendFocusEvent(false, FocusEvent.Detail.NONLINEAR_VIRTUAL, window);
            sendFocusEvent(true, FocusEvent.Detail.NONE, rootWindow);
        }
        else if (to != null) {
            sendFocusEvent(false, FocusEvent.Detail.NONE, rootWindow);
            for (Window window : windowsBetween(null, to)) sendFocusEvent(true, FocusEvent.Detail.NONLINEAR_VIRTUAL, window);
            sendFocusEvent(true, FocusEvent.Detail.NONLINEAR, to);
        }
    }

    public FocusRevertTo getFocusRevertTo() {
        return focusRevertTo;
    }

    public Window createWindow(int id, Window parent, short x, short y, short width, short height, WindowAttributes.WindowClass windowClass, Visual visual, byte depth, XClient client) throws XRequestError {
        if (windows.indexOfKey(id) >= 0) throw new BadIdChoice(id);

        boolean isInputOutput = false;
        switch (windowClass) {
            case COPY_FROM_PARENT:
                depth = (depth != 0 || !parent.isInputOutput()) ? depth : parent.getContent().visual.depth;
                isInputOutput = parent.isInputOutput();
                break;
            case INPUT_OUTPUT:
                if (parent.isInputOutput()) {
                    depth = depth == 0 ? parent.getContent().visual.depth : depth;
                    isInputOutput = true;
                } else throw new BadMatch();
                break;
            case INPUT_ONLY:
                isInputOutput = false;
                break;
        }

        if (isInputOutput) {
            visual = visual == null ? parent.getContent().visual : visual;
            if (depth != visual.depth) throw new BadMatch();
        }

        Drawable drawable = null;
        if (isInputOutput) {
            drawable = drawableManager.createDrawable(id, width, height, visual);
            if (drawable == null) throw new BadIdChoice(id);
        }

        final Window window = new Window(id, drawable, x, y, width, height, client);
        window.attributes.setWindowClass(windowClass);
        if (drawable != null) drawable.setOnDrawListener(() -> triggerOnUpdateWindowContent(window));
        windows.put(id, window);
        parent.addChild(window);
        triggerOnCreateResourceListener(window);
        return window;
    }

    private boolean changeWindowGeometry(Window window, short x, short y, short width, short height, XClient client) {
        boolean resized = window.getWidth() != width || window.getHeight() != height;
        if (resized && window.hasOtherClientEventListenerFor(Event.RESIZE_REDIRECT, client)) {
            window.sendEvent(Event.RESIZE_REDIRECT, new ResizeRequest(window, width, height));
            width = window.getWidth();
            height = window.getHeight();
            resized = false;
        }

        if (resized && window.isInputOutput()) {
            Drawable oldContent = window.getContent();
            drawableManager.removeDrawable(oldContent.id);
            Drawable newContent = drawableManager.createDrawable(oldContent.id, width, height, oldContent.visual);
            newContent.setOffscreenStorage(oldContent.isOffscreenStorage());
            newContent.setOnDrawListener(() -> triggerOnUpdateWindowContent(window));
            window.setContent(newContent);
        }

        if (resized || window.getX() != x || window.getY() != y) {
            window.setX(x);
            window.setY(y);
            window.setWidth(width);
            window.setHeight(height);
            triggerOnUpdateWindowGeometry(window, resized);
        }
        return resized && window.isInputOutput() && window.attributes.isMapped();
    }

    private void changeWindowZOrder(Window.StackMode stackMode, Window window, Window sibling) {
        Window parent = window.getParent();
        switch (stackMode) {
            case ABOVE:
                parent.moveChildAbove(window, sibling);
                break;
            case BELOW:
                parent.moveChildBelow(window, sibling);
                break;
        }
        triggerOnChangeWindowZOrder(window);
    }

    public void configureWindow(Window window, Bitmask valueMask, XInputStream inputStream, XClient client) throws XRequestError {
        short x = window.getX();
        short y = window.getY();
        short width = window.getWidth();
        short height = window.getHeight();
        short borderWidth = window.getBorderWidth();
        Window sibling = null;
        Window.StackMode stackMode = null;

        for (int index : valueMask) {
            switch (index) {
                case Window.FLAG_X:
                    x = (short)inputStream.readInt();
                    break;
                case Window.FLAG_Y:
                    y = (short)inputStream.readInt();
                    break;
                case Window.FLAG_WIDTH:
                    width = (short)inputStream.readInt();
                    break;
                case Window.FLAG_HEIGHT:
                    height = (short)inputStream.readInt();
                    break;
                case Window.FLAG_BORDER_WIDTH:
                    borderWidth = (short)inputStream.readInt();
                    break;
                case Window.FLAG_SIBLING:
                    sibling = getWindow(inputStream.readInt());
                    break;
                case Window.FLAG_STACK_MODE:
                    stackMode = Window.StackMode.values()[inputStream.readInt()];
                    break;
            }
        }

        if (width <= 0) throw new BadValue(width);
        if (height <= 0) throw new BadValue(height);

        Window parent = window.getParent();
        boolean overrideRedirect = window.attributes.isOverrideRedirect();
        if (!parent.hasOtherClientEventListenerFor(Event.SUBSTRUCTURE_REDIRECT, client) || overrideRedirect) {
            boolean exposed = changeWindowGeometry(window, x, y, width, height, client);

            window.setBorderWidth(borderWidth);
            if (stackMode != null) changeWindowZOrder(stackMode, window, sibling);

            Window previousSibling = window.previousSibling();
            window.sendEvent(Event.STRUCTURE_NOTIFY, new ConfigureNotify(window, window, previousSibling, x, y, width, height, borderWidth, overrideRedirect));
            parent.sendEvent(Event.SUBSTRUCTURE_NOTIFY, new ConfigureNotify(parent, window, previousSibling, x, y, width, height, borderWidth, overrideRedirect));
            // clients learn the new size before they redraw
            if (exposed) window.sendEvent(new Expose(window));
        }
        else parent.sendEvent(Event.SUBSTRUCTURE_REDIRECT, new ConfigureRequest(parent, window, window.previousSibling(), x, y, width, height, borderWidth, stackMode, valueMask));
    }

    public void reparentWindow(Window window, Window newParent, short x, short y, XClient client) {
        boolean mapped = window.attributes.isMapped();
        if (mapped) unmapWindow(window);

        Window oldParent = window.getParent();
        if (oldParent != null) oldParent.removeChild(window);
        newParent.addChild(window);
        window.setX(x);
        window.setY(y);

        window.sendEvent(Event.STRUCTURE_NOTIFY, new ReparentNotify(window, window, newParent, x, y));
        if (oldParent != null) oldParent.sendEvent(Event.SUBSTRUCTURE_NOTIFY, new ReparentNotify(oldParent, window, newParent, x, y));
        newParent.sendEvent(Event.SUBSTRUCTURE_NOTIFY, new ReparentNotify(newParent, window, newParent, x, y));

        if (mapped) mapWindow(window, client);
        triggerOnChangeWindowZOrder(window);
    }

    public Window findPointWindow(short rootX, short rootY) {
        return findPointWindow(rootWindow, rootX, rootY, false);
    }

    public Window findPointWindow(short rootX, short rootY, boolean useFullscreenTransformation) {
        return findPointWindow(rootWindow, rootX, rootY, useFullscreenTransformation);
    }

    private Window findPointWindow(Window window, short rootX, short rootY, boolean useFullscreenTransformation) {
        if (!(window.attributes.isMapped() && window.containsPoint(rootX, rootY, useFullscreenTransformation))) return null;
        Window child = window.getChildByCoords(rootX, rootY, useFullscreenTransformation);
        return child != null ? findPointWindow(child, rootX, rootY, useFullscreenTransformation) : window;
    }

    public void addOnWindowModificationListener(OnWindowModificationListener onWindowModificationListener) {
        onWindowModificationListeners.add(onWindowModificationListener);
    }

    public void removeOnWindowModificationListener(OnWindowModificationListener onWindowModificationListener) {
        onWindowModificationListeners.remove(onWindowModificationListener);
    }

    public void triggerOnMapWindow(Window window) {
        for (int i = onWindowModificationListeners.size()-1; i >= 0; i--) {
            onWindowModificationListeners.get(i).onMapWindow(window);
        }
    }

    public void triggerOnUnmapWindow(Window window) {
        for (int i = onWindowModificationListeners.size()-1; i >= 0; i--) {
            onWindowModificationListeners.get(i).onUnmapWindow(window);
        }
    }

    public void triggerOnChangeWindowZOrder(Window window) {
        for (int i = onWindowModificationListeners.size()-1; i >= 0; i--) {
            onWindowModificationListeners.get(i).onChangeWindowZOrder(window);
        }
    }

    public void triggerOnUpdateWindowContent(Window window) {
        for (int i = onWindowModificationListeners.size()-1; i >= 0; i--) {
            onWindowModificationListeners.get(i).onUpdateWindowContent(window);
        }
    }

    public void triggerOnUpdateWindowGeometry(Window window, boolean resized) {
        for (int i = onWindowModificationListeners.size()-1; i >= 0; i--) {
            onWindowModificationListeners.get(i).onUpdateWindowGeometry(window, resized);
        }
    }

    public void triggerOnUpdateWindowAttributes(Window window, Bitmask mask) {
        for (int i = onWindowModificationListeners.size()-1; i >= 0; i--) {
            onWindowModificationListeners.get(i).onUpdateWindowAttributes(window, mask);
        }
    }

    public void triggerOnUpdateWindowShape(Window window) {
        for (int i = onWindowModificationListeners.size()-1; i >= 0; i--) {
            onWindowModificationListeners.get(i).onUpdateWindowShape(window);
        }
    }

    public void triggerOnModifyWindowProperty(Window window, Property property) {
        for (int i = onWindowModificationListeners.size()-1; i >= 0; i--) {
            onWindowModificationListeners.get(i).onModifyWindowProperty(window, property);
        }
    }
}