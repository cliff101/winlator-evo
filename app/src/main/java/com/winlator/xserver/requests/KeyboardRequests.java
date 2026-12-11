package com.winlator.xserver.requests;

import static com.winlator.xserver.Keyboard.KEYSYMS_PER_KEYCODE;
import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Keyboard;
import com.winlator.xserver.XClient;
import com.winlator.xserver.errors.XRequestError;

import java.io.IOException;

public abstract class KeyboardRequests {
    public static void getKeyboardMapping(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        byte firstKeycode = inputStream.readByte();
        int count = inputStream.readUnsignedByte();
        inputStream.skip(2);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte(KEYSYMS_PER_KEYCODE);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(count);
            outputStream.writePad(24);

            int i = firstKeycode - Keyboard.MIN_KEYCODE;
            while (count != 0) {
                outputStream.writeInt(client.xServer.keyboard.keysyms[i]);
                count--;
                i++;
            }
        }
    }

    public static void queryKeymap(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        byte[] keys = new byte[32];
        for (int keycode = Keyboard.MIN_KEYCODE; keycode <= Keyboard.MAX_KEYCODE; keycode++) {
            if (client.xServer.keyboard.isKeyPressed((byte)keycode)) keys[keycode >> 3] |= (byte)(1 << (keycode & 7));
        }

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(2);
            outputStream.write(keys);
        }
    }

    public static void getModifierMapping(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        final int keycodesPerModifier = 2;
        byte[] keycodes = new byte[8 * keycodesPerModifier];
        for (int keycode = Keyboard.MIN_KEYCODE; keycode <= Keyboard.MAX_KEYCODE; keycode++) {
            int flag = Keyboard.getModifierFlag((byte)keycode);
            if (flag == 0) continue;
            int index = Integer.numberOfTrailingZeros(flag) * keycodesPerModifier;
            while (keycodes[index] != 0) index++;
            keycodes[index] = (byte)keycode;
        }

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)keycodesPerModifier);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(keycodes.length / 4);
            outputStream.writePad(24);
            outputStream.write(keycodes);
        }
    }
}