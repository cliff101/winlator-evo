package com.winlator.xserver;

import com.winlator.XServerDisplayActivity;
import com.winlator.contentdialog.DebugDialog;
import com.winlator.core.CursorLocker;
import com.winlator.math.Mathf;
import com.winlator.renderer.GLRenderer;
import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.extensions.BigReqExtension;
import com.winlator.xserver.extensions.DamageExtension;
import com.winlator.xserver.extensions.DRI3Extension;
import com.winlator.xserver.extensions.Extension;
import com.winlator.xserver.extensions.GLXExtension;
import com.winlator.xserver.extensions.GenericEventExtension;
import com.winlator.xserver.extensions.MITSHMExtension;
import com.winlator.xserver.extensions.PresentExtension;
import com.winlator.xserver.extensions.RandRExtension;
import com.winlator.xserver.extensions.RenderExtension;
import com.winlator.xserver.extensions.ShapeExtension;
import com.winlator.xserver.extensions.SyncExtension;
import com.winlator.xserver.extensions.XComposite;
import com.winlator.xserver.extensions.XFixesExtension;
import com.winlator.xserver.extensions.XInputExtension;
import com.winlator.xserver.extensions.RecordExtension;
import com.winlator.xserver.extensions.XResExtension;
import com.winlator.xserver.extensions.XTestExtension;
import com.winlator.xserver.extensions.XkbExtension;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;

public class XServer {
    public enum Lockable {WINDOW_MANAGER, PIXMAP_MANAGER, DRAWABLE_MANAGER, GRAPHIC_CONTEXT_MANAGER, INPUT_DEVICE, CURSOR_MANAGER, SHMSEGMENT_MANAGER}
    private static final boolean ENABLE_CURSOR_LOCKER = false;
    public static final short VERSION = 11;
    public static final String VENDOR_NAME = "Elbrus Technologies, LLC";
    public static final Charset LATIN1_CHARSET = Charset.forName("latin1");
    public final XServerDisplayActivity activity;
    private final Extension[] extensions;
    public final ScreenInfo screenInfo;
    public final PixmapManager pixmapManager;
    public final ResourceIDs resourceIDs = new ResourceIDs(128);
    public final List<XClient> clients = new CopyOnWriteArrayList<>();
    public final GraphicsContextManager graphicsContextManager = new GraphicsContextManager();
    public final SelectionManager selectionManager;
    public ClipboardBridge clipboardBridge;
    public final DrawableManager drawableManager;
    public final WindowManager windowManager;
    public final CursorManager cursorManager;
    public final Keyboard keyboard = Keyboard.createKeyboard(this);
    public final Pointer pointer = new Pointer(this);
    public final InputDeviceManager inputDeviceManager;
    public final GrabManager grabManager;
    public final CursorLocker cursorLocker;
    private SHMSegmentManager shmSegmentManager;
    private GLRenderer renderer;
    private WinHandler winHandler;
    private final EnumMap<Lockable, ReentrantLock> locks = new EnumMap<>(Lockable.class);
    private boolean relativeMouseMovement = false;
    private Runnable onPointerCaptureChangedListener;
    private final boolean linuxDesktop;

    public XServer(XServerDisplayActivity activity, ScreenInfo screenInfo) {
        this(activity, screenInfo, false);
    }

    public XServer(XServerDisplayActivity activity, ScreenInfo screenInfo, boolean linuxDesktop) {
        this.activity = activity;
        this.linuxDesktop = linuxDesktop;
        this.screenInfo = screenInfo;
        cursorLocker = ENABLE_CURSOR_LOCKER ? new CursorLocker(this) : null;
        for (Lockable lockable : Lockable.values()) locks.put(lockable, new ReentrantLock());

        pixmapManager = new PixmapManager();
        drawableManager = new DrawableManager(this);
        cursorManager = new CursorManager(drawableManager);
        windowManager = new WindowManager(screenInfo, drawableManager);
        selectionManager = new SelectionManager(windowManager);
        inputDeviceManager = new InputDeviceManager(this);
        grabManager = new GrabManager(this);

        // a Linux desktop has its own window manager to focus and raise windows
        if (!linuxDesktop) DesktopHelper.attachTo(this);
        // Linux programs take Meta_L for the Meta modifier, not for Alt as Wine does
        if (linuxDesktop) {
            keyboard.setKeysyms(XKeycode.KEY_ALT_L.id, 65513, 0);
            keyboard.setKeysyms(XKeycode.KEY_ALT_R.id, 65514, 0);
        }
        extensions = setupExtensions(linuxDesktop);
    }

    public boolean isRelativeMouseMovement() {
        return relativeMouseMovement;
    }

    public boolean isLinuxDesktop() {
        return linuxDesktop;
    }

    // a Linux desktop gets relative movement as XInput raw motion, Windows containers through winhandler
    public boolean isRelativeMouseMovementThroughWine() {
        return relativeMouseMovement && !linuxDesktop;
    }

    public void setRelativeMouseMovement(boolean relativeMouseMovement) {
        if (cursorLocker != null) cursorLocker.setEnabled(!relativeMouseMovement);
        this.relativeMouseMovement = relativeMouseMovement;
        onPointerCaptureChanged();
    }

    // a Linux desktop follows the mouse as an ordinary window does, until a program confines the pointer or movement is relative
    public boolean needsPointerCapture() {
        return !linuxDesktop || relativeMouseMovement || grabManager.getConfineTo() != null;
    }

    public void setOnPointerCaptureChangedListener(Runnable onPointerCaptureChangedListener) {
        this.onPointerCaptureChangedListener = onPointerCaptureChangedListener;
    }

    public void onPointerCaptureChanged() {
        Runnable listener = onPointerCaptureChangedListener;
        if (listener != null) listener.run();
    }

    public GLRenderer getRenderer() {
        return renderer;
    }

    public void setRenderer(GLRenderer renderer) {
        this.renderer = renderer;
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public void setWinHandler(WinHandler winHandler) {
        this.winHandler = winHandler;
    }

    public SHMSegmentManager getSHMSegmentManager() {
        return shmSegmentManager;
    }

    public void setSHMSegmentManager(SHMSegmentManager shmSegmentManager) {
        this.shmSegmentManager = shmSegmentManager;
    }

    private class SingleXLock implements XLock {
        private final ReentrantLock lock;

        private SingleXLock(Lockable lockable) {
            this.lock = locks.get(lockable);
            lock.lock();
        }

        @Override
        public void close() {
            lock.unlock();
        }
    }

    private class MultiXLock implements XLock {
        private final Lockable[] lockables;

        private MultiXLock(Lockable[] lockables) {
            this.lockables = lockables;
            for (Lockable lockable : lockables) locks.get(lockable).lock();
        }

        @Override
        public void close() {
            for (int i = lockables.length - 1; i >= 0; i--) {
                locks.get(lockables[i]).unlock();
            }
        }
    }

    public XLock lock(Lockable lockable) {
        return new SingleXLock(lockable);
    }

    public XLock lock(Lockable... lockables) {
        return new MultiXLock(lockables);
    }

    public XLock lockAll() {
        return new MultiXLock(Lockable.values());
    }

    public Extension[] getExtensions() {
        return extensions;
    }

    public Extension getExtensionByName(String name) {
        for (Extension extension : extensions) if (extension.getName().equals(name)) return extension;
        return null;
    }

    public void injectPointerMove(int x, int y) {
        injectPointerMove(x, y, 0, 0);
    }

    public void injectPointerMove(int x, int y, int rawDx, int rawDy) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            movePointer(x, y);

            XInputExtension xInputExtension = getExtension(XInputExtension.class);
            if (xInputExtension != null && (rawDx != 0 || rawDy != 0)) xInputExtension.sendRawMotion(rawDx, rawDy);
        }
    }

    public void injectPointerMoveDelta(int dx, int dy) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            movePointer(pointer.getX() + dx, pointer.getY() + dy);
            if (cursorLocker == null) pointer.clampPosition();

            XInputExtension xInputExtension = getExtension(XInputExtension.class);
            if (xInputExtension != null) xInputExtension.sendRawMotion(dx, dy);
        }
    }

    public void movePointer(int x, int y) {
        Window confineTo = grabManager.getConfineTo();
        if (confineTo != null) {
            x = Mathf.clamp(x, confineTo.getRootX(), confineTo.getRootX() + confineTo.getWidth() - 1);
            y = Mathf.clamp(y, confineTo.getRootY(), confineTo.getRootY() + confineTo.getHeight() - 1);
        }
        pointer.setPosition(x, y);
    }

    public void injectPointerButtonPress(Pointer.Button buttonCode) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            pointer.setButton(buttonCode, true);

            XInputExtension xInputExtension = getExtension(XInputExtension.class);
            if (xInputExtension != null) xInputExtension.sendRawButtonState(buttonCode.code(), true);
        }
    }

    public void injectPointerButtonRelease(Pointer.Button buttonCode) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            pointer.setButton(buttonCode, false);

            XInputExtension xInputExtension = getExtension(XInputExtension.class);
            if (xInputExtension != null) xInputExtension.sendRawButtonState(buttonCode.code(), false);
        }
    }

    public void injectKeyPress(XKeycode xKeycode) {
        injectKeyPress(xKeycode, 0);
    }

    public void injectKeyPress(XKeycode xKeycode, int keysym) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            keyboard.setKeyPress(xKeycode.id, keysym);
            sendRawKeyState(xKeycode.id, true);
        }
    }

    public void injectKeyRelease(XKeycode xKeycode) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            keyboard.setKeyRelease(xKeycode.id);
            sendRawKeyState(xKeycode.id, false);
        }
    }

    // window managers see modifier-only shortcuts (Meta alone opens the launcher) through raw key events
    private void sendRawKeyState(byte keycode, boolean pressed) {
        XInputExtension xInputExtension = linuxDesktop ? getExtension(XInputExtension.class) : null;
        if (xInputExtension != null) xInputExtension.sendRawKeyState(keycode & 0xff, pressed);
    }

    // Wine would use these partial implementations of RENDER and RANDR instead of its own fallbacks
    private Extension[] setupExtensions(boolean linuxDesktop) {
        byte opcode = Extension.START_MAJOR_OPCODE;
        ArrayList<Extension> extensions = new ArrayList<>(Arrays.asList(
            new BigReqExtension(this, opcode--),
            new MITSHMExtension(this, opcode--),
            new DRI3Extension(this, opcode--),
            new PresentExtension(this, opcode--),
            new SyncExtension(this, opcode--),
            new XComposite(this, opcode--),
            new GLXExtension(this, opcode--),
            new GenericEventExtension(this, opcode--),
            new XInputExtension(this, opcode--)
        ));

        if (linuxDesktop) {
            extensions.add(new XFixesExtension(this, opcode--));
            extensions.add(new RenderExtension(this, opcode--));
            extensions.add(new ShapeExtension(this, opcode--));
            extensions.add(new RandRExtension(this, opcode--));
            extensions.add(new DamageExtension(this, opcode--));
            extensions.add(new XkbExtension(this, opcode--));
            extensions.add(new XResExtension(this, opcode--));
            extensions.add(new XTestExtension(this, opcode--));
            extensions.add(new RecordExtension(this, opcode--));
        }

        short nextEventId = 64;
        short nextErrorId = 128;
        for (Extension extension : extensions) {
            byte eventCount = extension.getEventCount();
            byte errorCount = extension.getErrorCount();
            if (eventCount > 0) {
                extension.setFirstEventId((byte)nextEventId);
                nextEventId += eventCount;
            }
            if (errorCount > 0) {
                extension.setFirstErrorId((byte)nextErrorId);
                nextErrorId += errorCount;
            }
        }
        return extensions.toArray(new Extension[0]);
    }

    public <T extends Extension> T getExtension(byte opcode) {
        int index = Extension.START_MAJOR_OPCODE - opcode;
        return index >= 0 && index < extensions.length ? (T)extensions[index] : null;
    }

    public <T extends Extension> T getExtension(Class<T> extensionClass) {
        for (Extension extension : extensions) {
            if (extension.getClass() == extensionClass) return (T)extension;
        }
        return null;
    }

    public void debugPrint(String line) {
        DebugDialog debugDialog = activity.getDebugDialog();
        if (debugDialog != null) debugDialog.call("xserver:"+line);
    }
}
