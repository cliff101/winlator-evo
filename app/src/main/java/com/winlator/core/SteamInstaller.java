package com.winlator.core;

import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.winhandler.WinHandler;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.Executors;

public abstract class SteamInstaller {
    public static final String URL_INSTALL_STEAM = "winlator://install/steam";
    public static final String INSTALLER_URL = "https://cdn.akamai.steamstatic.com/client/installer/SteamSetup.exe";
    public static final String STEAM_DIR = ".wine/drive_c/Program Files (x86)/Steam";
    private static final long INSTALL_TIMEOUT_MS = 10 * 60 * 1000;
    private static boolean busy = false;

    public static boolean handleUrl(final XServerDisplayActivity activity, String url) {
        if (url == null || !url.trim().startsWith(URL_INSTALL_STEAM)) return false;
        synchronized (SteamInstaller.class) {
            if (busy) return true;
            busy = true;
        }
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                installAndLaunch(activity);
            }
            finally {
                synchronized (SteamInstaller.class) {
                    busy = false;
                }
            }
        });
        return true;
    }

    public static File findSteamExe(Container container) {
        File dir = new File(container.getRootDir(), STEAM_DIR);
        for (String name : new String[]{"Steam.exe", "steam.exe"}) {
            File file = new File(dir, name);
            if (file.isFile()) return file;
        }
        return null;
    }

    private static void installAndLaunch(XServerDisplayActivity activity) {
        Container container = activity.getContainer();
        WinHandler winHandler = activity.getWinHandler();
        File steamExe = findSteamExe(container);

        if (steamExe == null) {
            File tempDir = new File(container.getRootDir(), ".wine/drive_c/windows/temp");
            tempDir.mkdirs();
            File setupFile = new File(tempDir, "SteamSetup.exe");

            AppUtils.showToast(activity, R.string.steam_downloading);
            if (!download(INSTALLER_URL, setupFile)) {
                AppUtils.showToast(activity, R.string.steam_download_failed);
                return;
            }

            AppUtils.showToast(activity, R.string.steam_installing);
            winHandler.exec("C:\\windows\\temp\\SteamSetup.exe", "/S");

            File uninstaller = new File(container.getRootDir(), STEAM_DIR + "/uninstall.exe");
            long deadline = System.currentTimeMillis() + INSTALL_TIMEOUT_MS;
            while (((steamExe = findSteamExe(container)) == null || !uninstaller.isFile()) && System.currentTimeMillis() < deadline) {
                sleep(2000);
            }
            if (steamExe == null) {
                AppUtils.showToast(activity, R.string.steam_install_failed);
                return;
            }
            sleep(3000);
            setupFile.delete();

            if (!WineUtils.STEAM_TWEAKS_VERSION.equals(container.getExtra("steamTweaks"))) {
                File regFile = new File(tempDir, "winlator-steam.reg");
                if (FileUtils.writeString(regFile, WineUtils.steamTweaksRegFile())) {
                    winHandler.exec("C:\\windows\\regedit.exe", "/S C:\\windows\\temp\\winlator-steam.reg");
                    container.putExtra("steamTweaks", WineUtils.STEAM_TWEAKS_VERSION);
                    container.saveData();
                }
            }
        }

        winHandler.exec("C:\\Program Files (x86)\\Steam\\" + steamExe.getName(), "");
    }

    private static boolean download(String url, File destination) {
        File partFile = new File(destination.getPath() + ".part");
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection)new URL(url).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(60000);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) return false;

            try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(partFile)) {
                byte[] buffer = new byte[64 * 1024];
                int n;
                while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            }
            if (partFile.length() < 1024 * 1024) return false;
            destination.delete();
            return partFile.renameTo(destination);
        }
        catch (Exception e) {
            return false;
        }
        finally {
            if (connection != null) connection.disconnect();
            partFile.delete();
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
