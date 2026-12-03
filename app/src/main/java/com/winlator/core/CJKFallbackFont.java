package com.winlator.core;

import android.os.LocaleList;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import javax.xml.parsers.DocumentBuilderFactory;

public abstract class CJKFallbackFont {
    // Unity games fall back to fonts with this name in C:\Windows\Fonts for CJK text
    public static final String FAMILY = "Microsoft YaHei";
    // Wine's default SystemLink entries give its UI fonts this face of msyh.ttc for the characters they lack
    private static final String UI_FAMILY = "Microsoft YaHei UI";
    private static final String[] FAMILIES = {FAMILY, UI_FAMILY};
    public static final String FILE_NAME = "msyh.ttc";
    private static final String LEGACY_FILE_NAME = "msyh.ttf";
    public static final String REGISTRY_NAME = FAMILY+" & "+UI_FAMILY+" (TrueType)";
    private static final String SYSTEM_FONTS_DIR = "/system/fonts";
    private static final String[] FONT_CONFIG_FILES = {"/system/etc/font_fallback.xml", "/system/etc/fonts.xml"};
    private static final int TAG_TTCF = 0x74746366;
    private static final int TAG_HEAD = 0x68656164;
    private static final int TAG_NAME = 0x6e616d65;
    private static final int[] REPLACED_NAME_IDS = {1, 2, 3, 4, 6, 16, 17, 21, 22};

    public static boolean install(File fontsDir, LocaleList locales) {
        File dstFile = new File(fontsDir, FILE_NAME);
        if (dstFile.exists()) return false;

        String lang = getLanguageTag(locales);
        String[] systemFont = null;
        for (String path : FONT_CONFIG_FILES) {
            File configFile = new File(path);
            if (configFile.isFile() && (systemFont = findSystemFont(configFile, lang)) != null) break;
        }
        if (systemFont == null) return false;

        File tempFile = new File(fontsDir, FILE_NAME+".tmp");
        try {
            createCollection(new File(SYSTEM_FONTS_DIR, systemFont[0]), Integer.parseInt(systemFont[1]), tempFile);
            if (tempFile.renameTo(dstFile)) {
                new File(fontsDir, LEGACY_FILE_NAME).delete();
                return true;
            }
        }
        catch (IOException | RuntimeException e) {}
        tempFile.delete();
        return false;
    }

    private static String getLanguageTag(LocaleList locales) {
        for (int i = 0; i < locales.size(); i++) {
            Locale locale = locales.get(i);
            switch (locale.getLanguage()) {
                case "ja":
                    return "ja";
                case "ko":
                    return "ko";
                case "zh":
                    String country = locale.getCountry();
                    boolean traditional = locale.getScript().equals("Hant") || country.equals("TW") || country.equals("HK") || country.equals("MO");
                    return traditional ? "zh-Hant" : "zh-Hans";
            }
        }
        return "zh-Hans";
    }

    private static String[] findSystemFont(File configFile, String lang) {
        String[] variableFont = null;
        try {
            NodeList families = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(configFile).getElementsByTagName("family");
            for (int i = 0; i < families.getLength(); i++) {
                Element family = (Element)families.item(i);
                if (!Arrays.asList(family.getAttribute("lang").split("[, ]")).contains(lang)) continue;

                NodeList fonts = family.getElementsByTagName("font");
                for (int j = 0; j < fonts.getLength(); j++) {
                    Element font = (Element)fonts.item(j);
                    if (!font.getAttribute("weight").equals("400") || !font.getAttribute("fallbackFor").isEmpty()) continue;

                    String fileName = font.getFirstChild() != null ? font.getFirstChild().getNodeValue().trim() : "";
                    if (fileName.isEmpty() || !new File(SYSTEM_FONTS_DIR, fileName).isFile()) continue;

                    String index = font.getAttribute("index");
                    String[] result = {fileName, index.isEmpty() ? "0" : index};
                    if (font.getElementsByTagName("axis").getLength() == 0) return result;
                    if (variableFont == null) variableFont = result;
                }
            }
        }
        catch (Exception e) {}
        return variableFont;
    }

    private static void createCollection(File srcFile, int index, File dstFile) throws IOException {
        TreeMap<Integer, byte[]> tables = new TreeMap<>();
        int sfntVersion;
        try (RandomAccessFile file = new RandomAccessFile(srcFile, "r")) {
            long offset = 0;
            if (file.readInt() == TAG_TTCF) {
                file.seek(8);
                if (index >= file.readInt()) throw new IOException("No face "+index+" in "+srcFile);
                file.seek(12 + 4L * index);
                offset = file.readInt() & 0xffffffffL;
            }

            file.seek(offset);
            sfntVersion = file.readInt();
            int numTables = file.readUnsignedShort();
            long[][] records = new long[numTables][];
            file.seek(offset + 12);
            for (int i = 0; i < numTables; i++) {
                int tag = file.readInt();
                file.skipBytes(4);
                records[i] = new long[]{tag, file.readInt() & 0xffffffffL, file.readInt() & 0xffffffffL};
            }

            for (long[] record : records) {
                byte[] data = new byte[(int)record[2]];
                file.seek(record[1]);
                file.readFully(data);
                tables.put((int)record[0], data);
            }
        }

        byte[] nameTable = tables.get(TAG_NAME);
        byte[] headTable = tables.get(TAG_HEAD);
        if (nameTable == null || headTable == null) throw new IOException("Not a font: "+srcFile);
        ByteBuffer.wrap(headTable).putInt(8, 0);

        int numTables = tables.size();
        int entrySelector = 31 - Integer.numberOfLeadingZeros(numTables);
        int searchRange = 16 << entrySelector;
        int directorySize = 12 + 16 * numTables;
        ByteBuffer header = ByteBuffer.allocate(12 + 4 * FAMILIES.length);
        header.putInt(TAG_TTCF).putInt(0x00010000).putInt(FAMILIES.length);

        ArrayList<byte[]> data = new ArrayList<>();
        TreeMap<Integer, int[]> sharedTables = new TreeMap<>();
        int offset = header.capacity() + directorySize * FAMILIES.length;
        for (Map.Entry<Integer, byte[]> table : tables.entrySet()) {
            if (table.getKey() == TAG_NAME) continue;
            sharedTables.put(table.getKey(), new int[]{checksum(table.getValue()), offset});
            data.add(table.getValue());
            offset += (table.getValue().length + 3) & ~3;
        }

        ByteBuffer directories = ByteBuffer.allocate(directorySize * FAMILIES.length);
        for (int i = 0; i < FAMILIES.length; i++) {
            header.putInt(header.capacity() + directorySize * i);
            byte[] faceNameTable = renameFamily(nameTable, FAMILIES[i]);
            sharedTables.put(TAG_NAME, new int[]{checksum(faceNameTable), offset});
            data.add(faceNameTable);
            offset += (faceNameTable.length + 3) & ~3;

            directories.putInt(sfntVersion).putShort((short)numTables).putShort((short)searchRange).putShort((short)entrySelector).putShort((short)(numTables * 16 - searchRange));
            for (Map.Entry<Integer, int[]> table : sharedTables.entrySet()) {
                int length = table.getKey() == TAG_NAME ? faceNameTable.length : tables.get(table.getKey()).length;
                directories.putInt(table.getKey()).putInt(table.getValue()[0]).putInt(table.getValue()[1]).putInt(length);
            }
        }

        try (OutputStream outStream = new FileOutputStream(dstFile)) {
            outStream.write(header.array());
            outStream.write(directories.array());
            for (byte[] table : data) {
                outStream.write(table);
                outStream.write(new byte[(4 - (table.length & 3)) & 3]);
            }
        }
    }

    private static byte[] renameFamily(byte[] nameTable, String family) {
        ByteBuffer src = ByteBuffer.wrap(nameTable);
        int count = src.getShort(2) & 0xffff;
        int stringOffset = src.getShort(4) & 0xffff;
        String postscriptName = family.replace(" ", "");
        String[][] names = {{"1", family}, {"2", "Regular"}, {"3", postscriptName+"-Regular"}, {"4", family}, {"6", postscriptName}};

        TreeMap<Long, byte[]> records = new TreeMap<>();
        for (int i = 0; i < count; i++) {
            int pos = 6 + i * 12;
            int platformId = src.getShort(pos) & 0xffff;
            int encodingId = src.getShort(pos + 2) & 0xffff;
            int languageId = src.getShort(pos + 4) & 0xffff;
            int nameId = src.getShort(pos + 6) & 0xffff;
            int length = src.getShort(pos + 8) & 0xffff;
            int start = stringOffset + (src.getShort(pos + 10) & 0xffff);
            if (languageId >= 0x8000 || Arrays.binarySearch(REPLACED_NAME_IDS, nameId) >= 0) continue;
            records.put(recordKey(platformId, encodingId, languageId, nameId), Arrays.copyOfRange(nameTable, start, start + length));
        }
        for (String[] name : names) {
            records.put(recordKey(3, 1, 0x409, Integer.parseInt(name[0])), name[1].getBytes(StandardCharsets.UTF_16BE));
        }

        ByteBuffer dst = ByteBuffer.allocate(6 + 12 * records.size());
        dst.putShort((short)0).putShort((short)records.size()).putShort((short)dst.capacity());
        ByteArrayOutputStream strings = new ByteArrayOutputStream();
        for (Map.Entry<Long, byte[]> record : records.entrySet()) {
            long key = record.getKey();
            dst.putShort((short)(key >> 48)).putShort((short)(key >> 32)).putShort((short)(key >> 16)).putShort((short)key);
            dst.putShort((short)record.getValue().length).putShort((short)strings.size());
            strings.write(record.getValue(), 0, record.getValue().length);
        }
        return ArrayUtils.concat(dst.array(), strings.toByteArray());
    }

    private static long recordKey(int platformId, int encodingId, int languageId, int nameId) {
        return ((long)platformId << 48) | ((long)encodingId << 32) | ((long)languageId << 16) | nameId;
    }

    private static int checksum(byte[] data) {
        ByteBuffer buffer = ByteBuffer.wrap(data);
        int sum = 0;
        while (buffer.remaining() >= 4) sum += buffer.getInt();
        for (int shift = 24; buffer.hasRemaining(); shift -= 8) sum += (buffer.get() & 0xff) << shift;
        return sum;
    }
}
