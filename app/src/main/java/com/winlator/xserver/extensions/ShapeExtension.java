package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.core.Callback;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Drawable;
import com.winlator.xserver.Pixmap;
import com.winlator.xserver.Window;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XResource;
import com.winlator.xserver.XResourceManager;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadMatch;
import com.winlator.xserver.errors.BadPixmap;
import com.winlator.xserver.errors.BadValue;
import com.winlator.xserver.errors.BadWindow;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.events.Event;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;

public class ShapeExtension extends Extension implements XResourceManager.OnResourceLifecycleListener {
    public static final short MAJOR_VERSION = 1;
    public static final short MINOR_VERSION = 1;
    public static final byte KIND_BOUNDING = 0;
    public static final byte KIND_CLIP = 1;
    public static final byte KIND_INPUT = 2;
    private static final byte OP_SET = 0;
    private static final byte OP_UNION = 1;
    private static final byte OP_INTERSECT = 2;
    private static final byte OP_SUBTRACT = 3;
    private static final byte OP_INVERT = 4;
    private final ArrayList<Input> inputs = new ArrayList<>();
    private final Callback<XClient> onClientDestroy = (client) -> removeInputs(client, null);

    private static class Input {
        private final XClient client;
        private final Window window;

        private Input(XClient client, Window window) {
            this.client = client;
            this.window = window;
        }
    }

    private static abstract class ClientOpcodes {
        private static final byte QUERY_VERSION = 0;
        private static final byte RECTANGLES = 1;
        private static final byte MASK = 2;
        private static final byte COMBINE = 3;
        private static final byte OFFSET = 4;
        private static final byte QUERY_EXTENTS = 5;
        private static final byte SELECT_INPUT = 6;
        private static final byte INPUT_SELECTED = 7;
        private static final byte GET_RECTANGLES = 8;
    }

    private static class ShapeNotify extends Event {
        private final byte kind;
        private final int window;
        private final int[] extents;
        private final boolean shaped;

        private ShapeNotify(int code, byte kind, int window, int[] extents, boolean shaped) {
            super(code);
            this.kind = kind;
            this.window = window;
            this.extents = extents;
            this.shaped = shaped;
        }

        @Override
        public void send(short sequenceNumber, XOutputStream outputStream) throws IOException {
            try (XStreamLock lock = outputStream.lock()) {
                outputStream.writeByte(code);
                outputStream.writeByte(kind);
                outputStream.writeShort(sequenceNumber);
                outputStream.writeInt(window);
                outputStream.writeShort((short)extents[0]);
                outputStream.writeShort((short)extents[1]);
                outputStream.writeShort((short)(extents[2] - extents[0]));
                outputStream.writeShort((short)(extents[3] - extents[1]));
                outputStream.writeInt((int)System.currentTimeMillis());
                outputStream.writeByte((byte)(shaped ? 1 : 0));
                outputStream.writePad(11);
            }
        }
    }

    public ShapeExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
        xServer.windowManager.addOnResourceLifecycleListener(this);
    }

    @Override
    public void onFreeResource(XResource resource) {
        if (resource instanceof Window) removeInputs(null, (Window)resource);
    }

    private void removeInputs(XClient client, Window window) {
        synchronized (inputs) {
            inputs.removeIf((input) -> input.client == client || input.window == window);
        }
    }

    private boolean isSelected(XClient client, Window window) {
        synchronized (inputs) {
            for (Input input : inputs) if (input.client == client && input.window == window) return true;
        }
        return false;
    }

    @Override
    public String getName() {
        return "SHAPE";
    }

    @Override
    public byte getEventCount() {
        return 1;
    }

    // a shape is a list of non-overlapping rectangles {x1, y1, x2, y2}; a window without one has its default shape
    @SuppressWarnings("unchecked")
    public static ArrayList<int[]> getShape(Window window, byte kind) {
        return (ArrayList<int[]>)window.getTag("shape"+kind);
    }

    public static boolean containsPoint(Window window, int x, int y) {
        return contains(getShape(window, KIND_BOUNDING), x, y) && contains(getShape(window, KIND_INPUT), x, y);
    }

    private static boolean contains(ArrayList<int[]> shape, int x, int y) {
        if (shape == null) return true;
        for (int[] rect : shape) {
            if (x >= rect[0] && y >= rect[1] && x < rect[2] && y < rect[3]) return true;
        }
        return false;
    }

    private static int[] getDefaultRect(Window window, byte kind) {
        int border = kind == KIND_CLIP ? 0 : window.getBorderWidth();
        return new int[]{-border, -border, window.getWidth() + border, window.getHeight() + border};
    }

    private static ArrayList<int[]> getShapeOrDefault(Window window, byte kind) {
        ArrayList<int[]> shape = getShape(window, kind);
        if (shape != null) return shape;
        shape = new ArrayList<>();
        shape.add(getDefaultRect(window, kind));
        return shape;
    }

    private static ArrayList<int[]> subtract(ArrayList<int[]> region, ArrayList<int[]> other) {
        ArrayList<int[]> result = new ArrayList<>(region);
        for (int[] b : other) {
            ArrayList<int[]> pieces = new ArrayList<>();
            for (int[] a : result) {
                if (b[0] >= a[2] || b[2] <= a[0] || b[1] >= a[3] || b[3] <= a[1]) {
                    pieces.add(a);
                    continue;
                }
                if (a[1] < b[1]) pieces.add(new int[]{a[0], a[1], a[2], b[1]});
                if (b[3] < a[3]) pieces.add(new int[]{a[0], b[3], a[2], a[3]});
                int top = Math.max(a[1], b[1]), bottom = Math.min(a[3], b[3]);
                if (a[0] < b[0]) pieces.add(new int[]{a[0], top, b[0], bottom});
                if (b[2] < a[2]) pieces.add(new int[]{b[2], top, a[2], bottom});
            }
            result = pieces;
        }
        return result;
    }

    public static ArrayList<int[]> intersect(ArrayList<int[]> region, ArrayList<int[]> other) {
        ArrayList<int[]> result = new ArrayList<>();
        for (int[] a : region) {
            for (int[] b : other) {
                int x1 = Math.max(a[0], b[0]), y1 = Math.max(a[1], b[1]);
                int x2 = Math.min(a[2], b[2]), y2 = Math.min(a[3], b[3]);
                if (x1 < x2 && y1 < y2) result.add(new int[]{x1, y1, x2, y2});
            }
        }
        return result;
    }

    private static ArrayList<int[]> union(ArrayList<int[]> region, ArrayList<int[]> other) {
        ArrayList<int[]> result = new ArrayList<>(region);
        result.addAll(subtract(other, region));
        return result;
    }

    private static ArrayList<int[]> normalize(ArrayList<int[]> rects) {
        ArrayList<int[]> result = new ArrayList<>();
        for (int[] rect : rects) {
            if (rect[0] < rect[2] && rect[1] < rect[3]) result = union(result, singleton(rect));
        }
        return result;
    }

    private static ArrayList<int[]> singleton(int[] rect) {
        ArrayList<int[]> region = new ArrayList<>();
        region.add(rect);
        return region;
    }

    private static int[] getExtents(ArrayList<int[]> region) {
        if (region.isEmpty()) return new int[]{0, 0, 0, 0};
        int[] extents = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int[] rect : region) {
            extents[0] = Math.min(extents[0], rect[0]);
            extents[1] = Math.min(extents[1], rect[1]);
            extents[2] = Math.max(extents[2], rect[2]);
            extents[3] = Math.max(extents[3], rect[3]);
        }
        return extents;
    }

    public static ArrayList<int[]> offset(ArrayList<int[]> region, int x, int y) {
        ArrayList<int[]> result = new ArrayList<>();
        for (int[] rect : region) result.add(new int[]{rect[0] + x, rect[1] + y, rect[2] + x, rect[3] + y});
        return result;
    }

    private void applyShape(Window window, byte kind, byte op, ArrayList<int[]> source) throws XRequestError {
        ArrayList<int[]> shape;
        if (source == null) {
            if (op != OP_SET) return;
            shape = null;
        }
        else {
            ArrayList<int[]> current = getShapeOrDefault(window, kind);
            switch (op) {
                case OP_SET:
                    shape = source;
                    break;
                case OP_UNION:
                    shape = union(current, source);
                    break;
                case OP_INTERSECT:
                    shape = intersect(current, source);
                    break;
                case OP_SUBTRACT:
                    shape = subtract(current, source);
                    break;
                case OP_INVERT:
                    shape = subtract(singleton(getDefaultRect(window, kind)), source);
                    break;
                default:
                    throw new BadValue(op);
            }
        }

        if (shape != null) window.setTag("shape"+kind, shape);
        else window.removeTag("shape"+kind);
        if (kind != KIND_CLIP) xServer.windowManager.triggerOnUpdateWindowShape(window);
        sendShapeNotify(window, kind);
    }

    private void sendShapeNotify(Window window, byte kind) {
        ArrayList<int[]> shape = getShape(window, kind);
        int[] extents = getExtents(shape != null ? shape : singleton(getDefaultRect(window, kind)));
        synchronized (inputs) {
            for (Input input : inputs) {
                if (input.window == window) input.client.sendEvent(new ShapeNotify(getFirstEventId(), kind, window.id, extents, shape != null));
            }
        }
    }

    private Window readWindow(XInputStream inputStream) throws XRequestError {
        int windowId = inputStream.readInt();
        Window window = xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);
        return window;
    }

    private void queryVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeShort(MAJOR_VERSION);
            outputStream.writeShort(MINOR_VERSION);
            outputStream.writePad(20);
        }
    }

    private void rectangles(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        byte op = inputStream.readByte();
        byte kind = inputStream.readByte();
        inputStream.skip(2);
        Window window = readWindow(inputStream);
        short x = inputStream.readShort();
        short y = inputStream.readShort();

        ArrayList<int[]> rects = new ArrayList<>();
        while (client.getRemainingRequestLength() >= 8) {
            short rectX = inputStream.readShort();
            short rectY = inputStream.readShort();
            int width = inputStream.readUnsignedShort();
            int height = inputStream.readUnsignedShort();
            rects.add(new int[]{x + rectX, y + rectY, x + rectX + width, y + rectY + height});
        }
        client.skipRequest();
        applyShape(window, kind, op, normalize(rects));
    }

    private void mask(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        byte op = inputStream.readByte();
        byte kind = inputStream.readByte();
        inputStream.skip(2);
        Window window = readWindow(inputStream);
        short x = inputStream.readShort();
        short y = inputStream.readShort();
        int pixmapId = inputStream.readInt();

        if (pixmapId == 0) {
            applyShape(window, kind, op, null);
            return;
        }

        Pixmap pixmap = xServer.pixmapManager.getPixmap(pixmapId);
        if (pixmap == null) throw new BadPixmap(pixmapId);
        Drawable drawable = pixmap.drawable;
        if (drawable.visual.depth != 1) throw new BadMatch();

        ArrayList<int[]> rects = new ArrayList<>();
        ByteBuffer data = drawable.getData();
        if (data != null) {
            for (int row = 0; row < drawable.height; row++) {
                int start = -1;
                for (int col = 0; col <= drawable.width; col++) {
                    boolean set = col < drawable.width && (data.getInt((row * drawable.width + col) * 4) & 0xffffff) != 0;
                    if (set && start < 0) start = col;
                    else if (!set && start >= 0) {
                        rects.add(new int[]{x + start, y + row, x + col, y + row + 1});
                        start = -1;
                    }
                }
            }
        }
        applyShape(window, kind, op, mergeRows(rects));
    }

    // joins equal spans of consecutive rows, which keeps shapes from bitmaps small
    private static ArrayList<int[]> mergeRows(ArrayList<int[]> rects) {
        ArrayList<int[]> result = new ArrayList<>();
        for (int[] rect : rects) {
            int[] merged = null;
            for (int[] other : result) {
                if (other[0] == rect[0] && other[2] == rect[2] && other[3] == rect[1]) {
                    merged = other;
                    break;
                }
            }
            if (merged != null) merged[3] = rect[3];
            else result.add(rect);
        }
        return result;
    }

    private void combine(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        byte op = inputStream.readByte();
        byte destKind = inputStream.readByte();
        byte sourceKind = inputStream.readByte();
        inputStream.skip(1);
        Window window = readWindow(inputStream);
        short x = inputStream.readShort();
        short y = inputStream.readShort();
        Window source = readWindow(inputStream);
        applyShape(window, destKind, op, offset(getShapeOrDefault(source, sourceKind), x, y));
    }

    private void offsetShape(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        byte kind = inputStream.readByte();
        inputStream.skip(3);
        Window window = readWindow(inputStream);
        short x = inputStream.readShort();
        short y = inputStream.readShort();
        ArrayList<int[]> shape = getShape(window, kind);
        if (shape != null) applyShape(window, kind, OP_SET, offset(shape, x, y));
    }

    private void queryExtents(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        Window window = readWindow(inputStream);
        ArrayList<int[]> bounding = getShape(window, KIND_BOUNDING);
        ArrayList<int[]> clip = getShape(window, KIND_CLIP);
        int[] boundingExtents = getExtents(getShapeOrDefault(window, KIND_BOUNDING));
        int[] clipExtents = getExtents(getShapeOrDefault(window, KIND_CLIP));

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeByte((byte)(bounding != null ? 1 : 0));
            outputStream.writeByte((byte)(clip != null ? 1 : 0));
            outputStream.writePad(2);
            for (int[] extents : new int[][]{boundingExtents, clipExtents}) {
                outputStream.writeShort((short)extents[0]);
                outputStream.writeShort((short)extents[1]);
                outputStream.writeShort((short)(extents[2] - extents[0]));
                outputStream.writeShort((short)(extents[3] - extents[1]));
            }
            outputStream.writePad(4);
        }
    }

    private void selectInput(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        Window window = readWindow(inputStream);
        boolean enable = inputStream.readByte() != 0;
        inputStream.skip(3);

        synchronized (inputs) {
            inputs.removeIf((input) -> input.client == client && input.window == window);
            if (enable) {
                client.addOnDestroyListener(onClientDestroy);
                inputs.add(new Input(client, window));
            }
        }
    }

    private void inputSelected(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        Window window = readWindow(inputStream);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)(isSelected(client, window) ? 1 : 0));
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writePad(24);
        }
    }

    private void getRectangles(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        Window window = readWindow(inputStream);
        byte kind = inputStream.readByte();
        inputStream.skip(3);
        ArrayList<int[]> shape = getShapeOrDefault(window, kind);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(shape.size() * 2);
            outputStream.writeInt(shape.size());
            outputStream.writePad(20);
            for (int[] rect : shape) {
                outputStream.writeShort((short)rect[0]);
                outputStream.writeShort((short)rect[1]);
                outputStream.writeShort((short)(rect[2] - rect[0]));
                outputStream.writeShort((short)(rect[3] - rect[1]));
            }
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        if (opcode == ClientOpcodes.QUERY_VERSION) {
            queryVersion(client, inputStream, outputStream);
            return;
        }

        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.DRAWABLE_MANAGER)) {
            switch (opcode) {
                case ClientOpcodes.RECTANGLES:
                    rectangles(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.MASK:
                    mask(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.COMBINE:
                    combine(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.OFFSET:
                    offsetShape(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.QUERY_EXTENTS:
                    queryExtents(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.SELECT_INPUT:
                    selectInput(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.INPUT_SELECTED:
                    inputSelected(client, inputStream, outputStream);
                    break;
                case ClientOpcodes.GET_RECTANGLES:
                    getRectangles(client, inputStream, outputStream);
                    break;
                default:
                    throw new BadImplementation();
            }
        }
    }
}
