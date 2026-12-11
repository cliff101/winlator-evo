package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import android.util.SparseArray;

import com.winlator.core.Callback;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Cursor;
import com.winlator.xserver.Drawable;
import com.winlator.xserver.IDGenerator;
import com.winlator.xserver.Visual;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;
import com.winlator.xserver.errors.BadDrawable;
import com.winlator.xserver.errors.BadIdChoice;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadValue;
import com.winlator.xserver.errors.XRequestError;

import java.io.IOException;

public class RenderExtension extends Extension {
    public static final int MAJOR_VERSION = 0;
    public static final int MINOR_VERSION = 11;
    private final PictFormat[] formats;
    private final PictFormat visualFormat;
    private final SparseArray<Picture> pictures = new SparseArray<>();
    private final Callback<XClient> onClientDestroy = this::freePictures;

    private static abstract class ClientOpcodes {
        private static final byte QUERY_VERSION = 0;
        private static final byte QUERY_PICT_FORMATS = 1;
        private static final byte CREATE_PICTURE = 4;
        private static final byte CHANGE_PICTURE = 5;
        private static final byte SET_PICTURE_CLIP_RECTANGLES = 6;
        private static final byte FREE_PICTURE = 7;
        private static final byte CREATE_CURSOR = 27;
        private static final byte SET_PICTURE_TRANSFORM = 28;
        private static final byte SET_PICTURE_FILTER = 30;
        private static final byte CREATE_ANIM_CURSOR = 31;
    }

    private static class PictFormat {
        private final int id = IDGenerator.generate();
        private final byte depth;
        private final short[] channels;

        private PictFormat(int depth, int... channels) {
            this.depth = (byte)depth;
            this.channels = new short[channels.length];
            for (int i = 0; i < channels.length; i++) this.channels[i] = (short)channels[i];
        }
    }

    private static class Picture {
        private final XClient client;
        private final Drawable drawable;

        private Picture(XClient client, Drawable drawable) {
            this.client = client;
            this.drawable = drawable;
        }
    }

    public RenderExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
        // red, green, blue and alpha as shift and mask pairs; the screen's visual has no alpha
        visualFormat = new PictFormat(32, 16, 0xff, 8, 0xff, 0, 0xff, 0, 0);
        formats = new PictFormat[]{
            new PictFormat(1, 0, 0, 0, 0, 0, 0, 0, 1),
            new PictFormat(8, 0, 0, 0, 0, 0, 0, 0, 0xff),
            new PictFormat(24, 16, 0xff, 8, 0xff, 0, 0xff, 0, 0),
            visualFormat,
            new PictFormat(32, 16, 0xff, 8, 0xff, 0, 0xff, 24, 0xff)
        };
    }

    @Override
    public String getName() {
        return "RENDER";
    }

    @Override
    public byte getErrorCount() {
        return 5;
    }

    private void queryVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        inputStream.skip(8);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeInt(MAJOR_VERSION);
            outputStream.writeInt(MINOR_VERSION);
            outputStream.writePad(16);
        }
    }

    private void queryPictFormats(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException {
        Visual[] visuals = xServer.pixmapManager.supportedVisuals;
        byte[] depths = {1, 8, 24, 32};
        int numVisuals = 0;
        for (Visual visual : visuals) if (visual.displayable) numVisuals++;

        int length = formats.length * 7 + 2 + depths.length * 2 + numVisuals * 2 + 1;
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(length);
            outputStream.writeInt(formats.length);
            outputStream.writeInt(1);
            outputStream.writeInt(depths.length);
            outputStream.writeInt(numVisuals);
            outputStream.writeInt(1);
            outputStream.writePad(4);

            for (PictFormat format : formats) {
                outputStream.writeInt(format.id);
                outputStream.writeByte((byte)1);
                outputStream.writeByte(format.depth);
                outputStream.writePad(2);
                for (short channel : format.channels) outputStream.writeShort(channel);
                outputStream.writeInt(0);
            }

            outputStream.writeInt(depths.length);
            outputStream.writeInt(visualFormat.id);
            for (byte depth : depths) {
                short count = 0;
                for (Visual visual : visuals) if (visual.displayable && visual.depth == depth) count++;
                outputStream.writeByte(depth);
                outputStream.writePad(1);
                outputStream.writeShort(count);
                outputStream.writePad(4);
                for (Visual visual : visuals) {
                    if (visual.displayable && visual.depth == depth) {
                        outputStream.writeInt(visual.id);
                        outputStream.writeInt(visualFormat.id);
                    }
                }
            }

            outputStream.writeInt(0);
        }
    }

    private PictFormat getFormat(int id) {
        for (PictFormat format : formats) if (format.id == id) return format;
        return null;
    }

    private void createPicture(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        int pictureId = inputStream.readInt();
        int drawableId = inputStream.readInt();
        int formatId = inputStream.readInt();
        client.skipRequest();

        if (!client.isValidResourceId(pictureId)) throw new BadIdChoice(pictureId);
        Drawable drawable = xServer.drawableManager.getDrawable(drawableId);
        if (drawable == null) throw new BadDrawable(drawableId);
        if (getFormat(formatId) == null) throw new BadValue(formatId);

        synchronized (pictures) {
            if (pictures.indexOfKey(pictureId) >= 0) throw new BadIdChoice(pictureId);
            pictures.put(pictureId, new Picture(client, drawable));
        }
        client.addOnDestroyListener(onClientDestroy);
    }

    private void freePicture(XClient client, XInputStream inputStream, XOutputStream outputStream) {
        int pictureId = inputStream.readInt();
        synchronized (pictures) {
            pictures.remove(pictureId);
        }
    }

    private void freePictures(XClient client) {
        synchronized (pictures) {
            for (int i = pictures.size()-1; i >= 0; i--) {
                if (pictures.valueAt(i).client == client) pictures.removeAt(i);
            }
        }
    }

    private void createCursor(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        int cursorId = inputStream.readInt();
        int pictureId = inputStream.readInt();
        short x = inputStream.readShort();
        short y = inputStream.readShort();

        if (!client.isValidResourceId(cursorId)) throw new BadIdChoice(cursorId);
        Picture picture;
        synchronized (pictures) {
            picture = pictures.get(pictureId);
        }
        if (picture == null) throw new BadValue(pictureId);

        Cursor cursor = xServer.cursorManager.createCursor(cursorId, x, y, picture.drawable, true);
        if (cursor == null) throw new BadIdChoice(cursorId);
        client.registerAsOwnerOfResource(cursor);
    }

    private void createAnimCursor(XClient client, XInputStream inputStream, XOutputStream outputStream) throws XRequestError {
        int cursorId = inputStream.readInt();
        int firstCursorId = inputStream.readInt();
        client.skipRequest();

        if (!client.isValidResourceId(cursorId)) throw new BadIdChoice(cursorId);
        Cursor firstCursor = xServer.cursorManager.getCursor(firstCursorId);
        if (firstCursor == null) throw new BadValue(firstCursorId);

        // only the first frame is shown
        Cursor cursor = xServer.cursorManager.createCursor(cursorId, (short)firstCursor.hotSpotX, (short)firstCursor.hotSpotY, firstCursor.cursorImage, false);
        if (cursor == null) throw new BadIdChoice(cursorId);
        client.registerAsOwnerOfResource(cursor);
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();

        switch (opcode) {
            case ClientOpcodes.QUERY_VERSION :
                queryVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.QUERY_PICT_FORMATS:
                queryPictFormats(client, inputStream, outputStream);
                break;
            case ClientOpcodes.CREATE_PICTURE:
                try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.DRAWABLE_MANAGER)) {
                    createPicture(client, inputStream, outputStream);
                }
                break;
            case ClientOpcodes.FREE_PICTURE:
                freePicture(client, inputStream, outputStream);
                break;
            case ClientOpcodes.CREATE_CURSOR:
                try (XLock lock = xServer.lock(XServer.Lockable.DRAWABLE_MANAGER, XServer.Lockable.CURSOR_MANAGER)) {
                    createCursor(client, inputStream, outputStream);
                }
                break;
            case ClientOpcodes.CREATE_ANIM_CURSOR:
                try (XLock lock = xServer.lock(XServer.Lockable.DRAWABLE_MANAGER, XServer.Lockable.CURSOR_MANAGER)) {
                    createAnimCursor(client, inputStream, outputStream);
                }
                break;
            case ClientOpcodes.CHANGE_PICTURE:
            case ClientOpcodes.SET_PICTURE_CLIP_RECTANGLES:
            case ClientOpcodes.SET_PICTURE_TRANSFORM:
            case ClientOpcodes.SET_PICTURE_FILTER:
                client.skipRequest();
                break;
            default:
                throw new BadImplementation();
        }
    }
}
