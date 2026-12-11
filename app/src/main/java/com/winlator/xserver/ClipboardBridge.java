package com.winlator.xserver;

import com.winlator.core.Bitmask;
import com.winlator.xserver.events.Event;
import com.winlator.xserver.events.PropertyNotify;
import com.winlator.xserver.events.RawEvent;
import com.winlator.xserver.events.SelectionRequest;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

// Shares the CLIPBOARD selection with the Android clipboard: the server owns the selection for text copied on Android,
// and asks the owner for its text when a program in the container copies
public class ClipboardBridge implements SelectionManager.OnSelectionChangeListener {
    private static final byte SELECTION_NOTIFY = 31;
    private final XServer xServer;
    private final Window window;
    private final int clipboard = Atom.internAtom("CLIPBOARD");
    private final int targets = Atom.internAtom("TARGETS");
    private final int timestamp = Atom.internAtom("TIMESTAMP");
    private final int utf8String = Atom.internAtom("UTF8_STRING");
    private final int textAtom = Atom.internAtom("TEXT");
    private final int textPlainUtf8 = Atom.internAtom("text/plain;charset=utf-8");
    private final int textPlain = Atom.internAtom("text/plain");
    private final int incr = Atom.internAtom("INCR");
    private final int property = Atom.internAtom("_WINLATOR_CLIPBOARD");
    private final int stringAtom = Atom.getId("STRING");
    private final int atomAtom = Atom.getId("ATOM");
    private final int integerAtom = Atom.getId("INTEGER");
    private OnClipboardTextListener onClipboardTextListener;
    private String text;
    private int ownerTimestamp;
    private int requestTarget;
    private ByteArrayOutputStream incrData;

    public interface OnClipboardTextListener {
        void onClipboardText(String text);
    }

    public ClipboardBridge(XServer xServer) {
        this.xServer = xServer;
        window = xServer.windowManager.createInternalWindow();
        window.addEventListener(new EventListener(null, new Bitmask(Event.PROPERTY_CHANGE)) {
            @Override
            public void sendEvent(Event event) {
                handleEvent(event);
            }
        });
        xServer.selectionManager.addOnSelectionChangeListener(this);
    }

    public void setOnClipboardTextListener(OnClipboardTextListener onClipboardTextListener) {
        this.onClipboardTextListener = onClipboardTextListener;
    }

    public boolean isOwner(Window owner) {
        return owner == window;
    }

    public void setText(String newText) {
        if (newText == null || newText.isEmpty() || newText.equals(text)) return;
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
            text = newText;
            ownerTimestamp = (int)System.currentTimeMillis();
            xServer.selectionManager.setSelection(clipboard, window, null, ownerTimestamp);
        }
    }

    // answers a conversion of the selection the server owns, returns the property written or 0 for an unsupported target
    public int convert(Window requestor, int target, int property) {
        if (property == 0) property = target;
        if (target == targets) {
            int[] atoms = {targets, timestamp, utf8String, textPlainUtf8, textAtom, stringAtom, textPlain};
            ByteBuffer data = ByteBuffer.allocate(atoms.length * 4).order(ByteOrder.LITTLE_ENDIAN);
            for (int atom : atoms) data.putInt(atom);
            requestor.modifyProperty(property, atomAtom, Property.Format.INT_ARRAY, Property.Mode.REPLACE, data.array());
        }
        else if (target == timestamp) {
            byte[] data = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(ownerTimestamp).array();
            requestor.modifyProperty(property, integerAtom, Property.Format.INT_ARRAY, Property.Mode.REPLACE, data);
        }
        else if (target == utf8String || target == textPlainUtf8 || target == textAtom) {
            int type = target == textAtom ? utf8String : target;
            requestor.modifyProperty(property, type, Property.Format.BYTE_ARRAY, Property.Mode.REPLACE, text.getBytes(StandardCharsets.UTF_8));
        }
        else if (target == stringAtom || target == textPlain) {
            requestor.modifyProperty(property, target, Property.Format.BYTE_ARRAY, Property.Mode.REPLACE, text.getBytes(StandardCharsets.ISO_8859_1));
        }
        else return 0;
        return property;
    }

    @Override
    public void onSelectionChange(int atom, Window owner, int timestamp, SelectionManager.Change change) {
        if (atom != clipboard || change != SelectionManager.Change.OWNER_SET || owner == null || owner == window || owner.originClient == null) return;
        request(owner, utf8String);
    }

    private void request(Window owner, int target) {
        requestTarget = target;
        incrData = null;
        owner.originClient.sendEvent(new SelectionRequest(0, owner.id, window.id, clipboard, target, property));
    }

    private void handleEvent(Event event) {
        if (event instanceof RawEvent) {
            ByteBuffer data = ByteBuffer.wrap(((RawEvent)event).getData()).order(ByteOrder.LITTLE_ENDIAN);
            if ((data.get(0) & 0x7f) != SELECTION_NOTIFY || data.getInt(12) != clipboard) return;
            int notifiedProperty = data.getInt(20);
            Window owner = xServer.selectionManager.getSelection(clipboard).owner;
            if (notifiedProperty == 0) {
                // a refused UTF8_STRING may still be there as Latin-1
                if (requestTarget == utf8String && owner != null && owner.originClient != null) request(owner, stringAtom);
                return;
            }

            Property property = window.getProperty(notifiedProperty);
            if (property == null) return;
            if (property.type == incr) {
                incrData = new ByteArrayOutputStream();
            }
            else receiveText(property.data.array(), property.type);
            window.removeProperty(notifiedProperty);
        }
        else if (event instanceof PropertyNotify) {
            PropertyNotify propertyNotify = (PropertyNotify)event;
            if (incrData == null || propertyNotify.isDeleted() || propertyNotify.getAtom() != property) return;
            Property chunk = window.getProperty(property);
            if (chunk == null) return;
            byte[] bytes = chunk.data.array();
            if (bytes.length > 0) {
                incrData.write(bytes, 0, bytes.length);
            }
            else {
                receiveText(incrData.toByteArray(), chunk.type);
                incrData = null;
            }
            window.removeProperty(property);
        }
    }

    private void receiveText(byte[] bytes, int type) {
        // the text ends at a null, as owners may send the rest of a larger buffer
        int length = 0;
        while (length < bytes.length && bytes[length] != 0) length++;
        String newText = new String(bytes, 0, length, type == stringAtom ? StandardCharsets.ISO_8859_1 : StandardCharsets.UTF_8);
        if (newText.isEmpty() || newText.equals(text)) return;
        text = newText;
        if (onClipboardTextListener != null) onClipboardTextListener.onClipboardText(newText);
    }
}
