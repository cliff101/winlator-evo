package com.winlator.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.TimeZone;

public abstract class TimeZoneData {
    private static final String[] TZDATA_FILES = {"/apex/com.android.tzdata/etc/tz/tzdata", "/system/usr/share/zoneinfo/tzdata"};
    private static final int NAME_LENGTH = 40;
    private static final int ENTRY_LENGTH = NAME_LENGTH + 12;

    // Android keeps the TZif data of every zone in one tzdata file, after an index of their names
    public static byte[] read(String zoneId) {
        byte[] name = zoneId.getBytes(StandardCharsets.US_ASCII);
        if (name.length >= NAME_LENGTH) return null;
        for (String path : TZDATA_FILES) {
            try (RandomAccessFile file = new RandomAccessFile(path, "r")) {
                file.seek(12);
                int indexOffset = file.readInt();
                int dataOffset = file.readInt();
                byte[] index = new byte[dataOffset - indexOffset];
                file.seek(indexOffset);
                file.readFully(index);
                for (int i = 0; i + ENTRY_LENGTH <= index.length; i += ENTRY_LENGTH) {
                    if (index[i + name.length] != 0 || !Arrays.equals(name, Arrays.copyOfRange(index, i, i + name.length))) continue;
                    byte[] data = new byte[readInt(index, i + NAME_LENGTH + 4)];
                    file.seek(dataOffset + readInt(index, i + NAME_LENGTH));
                    file.readFully(data);
                    return data;
                }
            }
            catch (IOException | RuntimeException e) {}
        }
        return null;
    }

    public static void writeLocalTime(File file) {
        byte[] data = read(TimeZone.getDefault().getID());
        if (data != null && !Arrays.equals(data, FileUtils.read(file))) FileUtils.write(file, data);
    }

    private static int readInt(byte[] data, int offset) {
        return (data[offset] & 0xff) << 24 | (data[offset + 1] & 0xff) << 16 | (data[offset + 2] & 0xff) << 8 | (data[offset + 3] & 0xff);
    }
}
