package com.winlator.linux;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.icu.util.ULocale;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
import android.system.ErrnoException;
import android.system.Os;

import androidx.preference.PreferenceManager;

import com.winlator.R;
import com.winlator.container.Container;
import com.winlator.container.Drive;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.core.Callback;
import com.winlator.core.DownloadProgressDialog;
import com.winlator.core.FileUtils;
import com.winlator.core.StreamUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.winhandler.ProcessInfo;
import com.winlator.xenvironment.RootFS;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

public abstract class LinuxEnvironment {
    public static final String USER = "user";
    private static final String BASE_URL = "https://cdimage.ubuntu.com/ubuntu-base/releases/26.04.1/release/ubuntu-base-26.04.1-base-arm64.tar.gz";
    private static final String BASE_SHA256 = "5a1906794ced63a71a8119c3f211ef5f0bbe0a243001b4bbd41fdf80c5b219fd";
    private static final String SUPPORT_ASSET = "linux/winlinux.tzst";
    private static final String BASE_MARKER = ".winlinux-base";
    private static final String AMD64_PREFERENCE = "linux_amd64_packages";
    private static final String SEARCH_PATH = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin";

    // the prefix the winlinux glibc is built for, which /data/user/0 would not match
    public static File getRootDir(Context context) {
        return new File("/data/data/"+context.getPackageName()+"/files/linux");
    }

    // how the container's Wine reaches a path of Ubuntu: L: is the Ubuntu root, other drives are Android folders
    public static String toWindowsPath(Context context, Container container, String path) {
        if (path.matches("[A-Za-z]:[\\\\/].*")) return path.replace('/', '\\');
        String rootPath = getRootDir(context).getPath();
        if (path.startsWith(rootPath+"/")) {
            path = path.substring(rootPath.length());
        }
        else if (path.startsWith("/storage/") || path.startsWith("/sdcard/") || path.startsWith("/data/")) {
            for (Drive drive : container.drivesIterator()) {
                if (path.startsWith(drive.path+"/")) return drive.letter+":"+path.substring(drive.path.length()).replace('/', '\\');
            }
            return null;
        }
        return "L:"+path.replace('/', '\\');
    }

    private static File getLoaderLink(Context context) {
        return new File("/data/data/"+context.getPackageName()+"/i");
    }

    private static File getLoader(Context context) {
        return new File(getRootDir(context), "usr/lib/aarch64-linux-gnu/ld-linux-aarch64.so.1");
    }

    private static String readString(File file) {
        byte[] data = FileUtils.read(file);
        return data != null ? new String(data, StandardCharsets.UTF_8).trim() : "";
    }

    public static boolean isSetUp(Context context) {
        File rootDir = getRootDir(context);
        String version = readString(new File(rootDir, "usr/lib/winlinux/VERSION"));
        return !version.isEmpty() && version.equals(readString(new File(rootDir, "var/lib/winlinux/setup-done")));
    }

    private static boolean hasAmd64(Context context) {
        for (String arch : readString(new File(getRootDir(context), "var/lib/dpkg/arch")).split("\n")) {
            if (arch.trim().equals("amd64")) return true;
        }
        return false;
    }

    public static boolean isAmd64Enabled(Context context) {
        String wanted = PreferenceManager.getDefaultSharedPreferences(context).getString(AMD64_PREFERENCE, null);
        return wanted != null ? wanted.equals("on") : hasAmd64(context);
    }

    // all Linux containers share one Ubuntu, which changes when a Linux container starts next
    public static void setAmd64Enabled(Context context, boolean enabled) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString(AMD64_PREFERENCE, enabled ? "on" : "off").apply();
    }

    public static ArrayList<String> getAmd64Packages(Context context) {
        ArrayList<String> packages = new ArrayList<>();
        for (String stanza : readString(new File(getRootDir(context), "var/lib/dpkg/status")).split("\n\n")) {
            String name = null, architecture = null;
            boolean installed = false;
            for (String line : stanza.split("\n")) {
                if (line.startsWith("Package: ")) name = line.substring(9);
                else if (line.startsWith("Architecture: ")) architecture = line.substring(14);
                else if (line.startsWith("Status: ")) installed = line.endsWith(" installed");
            }
            if (name != null && installed && "amd64".equals(architecture)) packages.add(name);
        }
        return packages;
    }

    public static ProcessBuilder createProcess(Context context, String script, String... args) {
        File rootDir = getRootDir(context);
        ArrayList<String> command = new ArrayList<>();
        command.add(getLoader(context).getPath());
        command.add(new File(rootDir, "usr/bin/bash").getPath());
        command.add(script);
        for (String arg : args) command.add(arg);

        ProcessBuilder processBuilder = (new ProcessBuilder(command)).directory(rootDir);
        Map<String, String> environment = processBuilder.environment();
        environment.clear();
        environment.put("HOME", "/root");
        environment.put("PATH", SEARCH_PATH);
        environment.put("LANG", "C.UTF-8");
        environment.put("TERM", "xterm-256color");
        return processBuilder;
    }

    public static void prepare(final Activity activity, final Callback<Boolean> callback) {
        final DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        Executors.newSingleThreadExecutor().execute(() -> {
            Context context = activity.getApplicationContext();
            File rootDir = getRootDir(context);
            killProcesses(context);

            boolean success = true;
            File baseMarker = new File(rootDir, BASE_MARKER);
            if (!baseMarker.isFile()) {
                FileUtils.delete(rootDir);
                File archive = new File(context.getCacheDir(), "ubuntu-base.tar.gz");
                showProgress(activity, dialog, activity.getString(R.string.downloading_ubuntu), 0);
                success = download(archive, (progress) -> showProgress(activity, dialog, null, progress));
                if (success) {
                    showProgress(activity, dialog, activity.getString(R.string.unpacking_ubuntu), 0);
                    success = extractBase(archive, rootDir, (progress) -> showProgress(activity, dialog, null, progress));
                }
                archive.delete();
                if (success) FileUtils.writeString(baseMarker, BASE_SHA256);
            }

            if (success) success = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, SUPPORT_ASSET, rootDir);

            if (success) {
                FileUtils.symlink(getLoader(context), getLoaderLink(context));
                updateNetworkFiles(context);
                if (!isSetUp(context)) success = runSetup(activity, dialog);
            }

            final boolean result = success;
            final boolean amd64Applied = !success || applyAmd64(activity, dialog);
            activity.runOnUiThread(() -> {
                dialog.close();
                if (!result) {
                    String log = readString(new File(rootDir, "var/log/winlinux-setup.log"));
                    String tail = log.substring(Math.max(0, log.length() - 600));
                    ContentDialog.alert(activity, activity.getString(R.string.linux_setup_failed)+"\n\n"+tail, () -> callback.call(false));
                }
                else if (!amd64Applied) {
                    String log = readString(new File(rootDir, "var/log/winlinux-amd64.log"));
                    String tail = log.substring(Math.max(0, log.length() - 600));
                    ContentDialog.alert(activity, activity.getString(R.string.amd64_packages_change_failed)+"\n\n"+tail, () -> callback.call(true));
                }
                else callback.call(true);
            });
        });
    }

    private static void showProgress(Activity activity, DownloadProgressDialog dialog, String text, int progress) {
        activity.runOnUiThread(() -> {
            if (!dialog.isShowing()) dialog.show();
            if (text != null) dialog.setText(text);
            dialog.setProgress(progress);
        });
    }

    private static boolean download(File destination, Callback<Integer> onProgress) {
        try {
            HttpURLConnection connection = (HttpURLConnection)(new URL(BASE_URL)).openConnection();
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) return false;
            long length = connection.getContentLengthLong();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            try (InputStream inStream = connection.getInputStream();
                 OutputStream outStream = new BufferedOutputStream(new FileOutputStream(destination), StreamUtils.BUFFER_SIZE)) {
                byte[] buffer = new byte[StreamUtils.BUFFER_SIZE];
                long total = 0;
                int lastProgress = -1;
                int bytesRead;
                while ((bytesRead = inStream.read(buffer)) != -1) {
                    outStream.write(buffer, 0, bytesRead);
                    digest.update(buffer, 0, bytesRead);
                    total += bytesRead;
                    int progress = length > 0 ? (int)(total * 100 / length) : 0;
                    if (progress != lastProgress) onProgress.call(lastProgress = progress);
                }
            }

            StringBuilder sb = new StringBuilder();
            for (byte b : digest.digest()) sb.append(String.format("%02x", b));
            return sb.toString().equals(BASE_SHA256);
        }
        catch (IOException | NoSuchAlgorithmException e) {
            return false;
        }
    }

    // absolute symlinks would point out of the root and apps may not create hard links
    private static boolean extractBase(File archive, File rootDir, Callback<Integer> onProgress) {
        final long length = archive.length();
        final long[] position = {0};
        final int[] lastProgress = {-1};
        ArrayList<Object[]> directories = new ArrayList<>();

        try (InputStream fileStream = new FilterInputStream(new BufferedInputStream(new FileInputStream(archive), StreamUtils.BUFFER_SIZE)) {
                 @Override
                 public int read(byte[] b, int off, int len) throws IOException {
                     int n = super.read(b, off, len);
                     if (n > 0) {
                         position[0] += n;
                         int progress = (int)(position[0] * 100 / length);
                         if (progress != lastProgress[0]) onProgress.call(lastProgress[0] = progress);
                     }
                     return n;
                 }
             };
             TarArchiveInputStream tar = new TarArchiveInputStream(new GZIPInputStream(fileStream, StreamUtils.BUFFER_SIZE))) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                String name = stripLeading(entry.getName());
                if (name.isEmpty()) continue;
                File file = new File(rootDir, name);
                int mode = entry.getMode() & 07777;

                if (entry.isDirectory()) {
                    file.mkdirs();
                    directories.add(new Object[]{file, mode | 0700});
                    continue;
                }

                File parent = file.getParentFile();
                if (parent != null && !parent.isDirectory()) parent.mkdirs();
                file.delete();

                if (entry.isSymbolicLink()) {
                    Os.symlink(relativeLinkTarget(name, entry.getLinkName()), file.getPath());
                }
                else if (entry.isLink()) {
                    if (!FileUtils.copy(new File(rootDir, stripLeading(entry.getLinkName())), file)) return false;
                    Os.chmod(file.getPath(), mode | 0600);
                }
                else if (entry.isFile()) {
                    try (OutputStream outStream = new BufferedOutputStream(new FileOutputStream(file), StreamUtils.BUFFER_SIZE)) {
                        if (!StreamUtils.copy(tar, outStream)) return false;
                    }
                    Os.chmod(file.getPath(), mode | 0600);
                }
            }

            for (Object[] directory : directories) Os.chmod(((File)directory[0]).getPath(), (int)directory[1]);
            return true;
        }
        catch (IOException | ErrnoException e) {
            return false;
        }
    }

    private static String stripLeading(String name) {
        while (name.startsWith("./")) name = name.substring(2);
        while (name.startsWith("/")) name = name.substring(1);
        if (name.equals(".")) return "";
        return name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
    }

    private static String relativeLinkTarget(String linkName, String target) {
        if (!target.startsWith("/")) return target;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < linkName.length(); i++) if (linkName.charAt(i) == '/') sb.append("../");
        String rest = stripLeading(target);
        if (rest.isEmpty()) return sb.length() > 0 ? sb.substring(0, sb.length() - 1) : ".";
        return sb+rest;
    }

    private static void updateNetworkFiles(Context context) {
        File rootDir = getRootDir(context);
        StringBuilder resolvConf = new StringBuilder();
        ConnectivityManager connectivityManager = (ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network network = connectivityManager.getActiveNetwork();
        LinkProperties linkProperties = network != null ? connectivityManager.getLinkProperties(network) : null;
        if (linkProperties != null) {
            for (InetAddress address : linkProperties.getDnsServers()) {
                String host = address.getHostAddress();
                if (host != null && !host.contains("%")) resolvConf.append("nameserver ").append(host).append("\n");
            }
        }
        if (resolvConf.length() == 0) resolvConf.append("nameserver 8.8.8.8\nnameserver 1.1.1.1\n");

        File file = new File(rootDir, "etc/resolv.conf");
        file.delete();
        FileUtils.writeString(file, resolvConf.toString());
        FileUtils.writeString(new File(rootDir, "etc/hosts"), "127.0.0.1\tlocalhost\n::1\tlocalhost ip6-localhost ip6-loopback\n");
    }

    // the phone's own language, not the one picked for this app
    private static String getSystemLocaleName() {
        Locale systemLocale = Resources.getSystem().getConfiguration().getLocales().get(0);
        ULocale locale = ULocale.addLikelySubtags(ULocale.forLanguageTag(systemLocale.toLanguageTag()));
        return locale.getLanguage()+"_"+locale.getCountry();
    }

    private static boolean runSetup(Activity activity, DownloadProgressDialog dialog) {
        return runScript(activity, dialog, R.string.setting_up_linux, "/usr/lib/winlinux/setup.sh", USER, TimeZone.getDefault().getID(), getSystemLocaleName())
            && isSetUp(activity.getApplicationContext());
    }

    private static boolean applyAmd64(Activity activity, DownloadProgressDialog dialog) {
        Context context = activity.getApplicationContext();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        String wanted = preferences.getString(AMD64_PREFERENCE, null);
        if (wanted == null) return true;
        preferences.edit().remove(AMD64_PREFERENCE).apply();
        if (wanted.equals("on") == hasAmd64(context)) return true;
        return runScript(activity, dialog, R.string.changing_amd64_packages, "/usr/lib/winlinux/amd64.sh", wanted);
    }

    // the script reports its progress as lines "@ <percent> <text>"
    private static boolean runScript(Activity activity, DownloadProgressDialog dialog, int titleResId, String script, String... args) {
        Context context = activity.getApplicationContext();
        showProgress(activity, dialog, activity.getString(titleResId), 0);
        try {
            ProcessBuilder processBuilder = createProcess(context, script, args);
            processBuilder.redirectErrorStream(true);
            java.lang.Process process = processBuilder.start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] parts = line.split(" ", 3);
                    if (parts.length == 3 && parts[0].equals("@")) {
                        showProgress(activity, dialog, parts[2], Integer.parseInt(parts[1]));
                    }
                }
            }
            return process.waitFor() == 0;
        }
        catch (IOException | InterruptedException | NumberFormatException e) {
            return false;
        }
    }

    public static void remove(Context context) {
        killProcesses(context);
        File rootDir = getRootDir(context);
        (new File(rootDir, BASE_MARKER)).delete();
        FileUtils.delete(rootDir);
        getLoaderLink(context).delete();
    }

    private static List<Integer> findProcesses(Context context) {
        String rootPath = getRootDir(context).getPath()+"/";
        ArrayList<Integer> pids = new ArrayList<>();
        File[] files = (new File("/proc")).listFiles();
        if (files == null) return pids;
        int self = Process.myPid();
        for (File file : files) {
            String name = file.getName();
            if (!name.matches("[0-9]+")) continue;
            int pid = Integer.parseInt(name);
            if (pid == self) continue;
            try {
                if (Os.readlink("/proc/"+pid+"/exe").startsWith(rootPath)) pids.add(pid);
            }
            catch (ErrnoException e) {}
        }
        return pids;
    }

    // the processes of the container for the task manager: those of Ubuntu and of the Wine it can run
    public static ArrayList<ProcessInfo> listProcesses(Context context) {
        String[] roots = {getRootDir(context).getPath()+"/", RootFS.find(context).getRootDir().getPath()+"/"};
        ArrayList<ProcessInfo> processes = new ArrayList<>();
        File[] files = (new File("/proc")).listFiles();
        if (files == null) return processes;
        int self = Process.myPid();
        for (File file : files) {
            if (!file.getName().matches("[0-9]+")) continue;
            int pid = Integer.parseInt(file.getName());
            if (pid == self) continue;
            try {
                String exe = Os.readlink("/proc/"+pid+"/exe");
                if (!exe.startsWith(roots[0]) && !exe.startsWith(roots[1])) continue;
            }
            catch (ErrnoException e) {
                continue;
            }

            String name = "";
            long memoryUsage = 0;
            int affinityMask = 0;
            for (String line : FileUtils.readLines(new File(file, "status"))) {
                String[] parts = line.split(":\\s*", 2);
                if (parts.length < 2) continue;
                switch (parts[0]) {
                    case "Name":
                        name = parts[1];
                        break;
                    case "VmRSS":
                        memoryUsage = Long.parseLong(parts[1].split(" ")[0]) * 1024;
                        break;
                    case "Cpus_allowed":
                        affinityMask = (int)Long.parseLong(parts[1].replace(",", ""), 16);
                        break;
                }
            }
            if (!name.isEmpty()) processes.add(new ProcessInfo(pid, name, memoryUsage, affinityMask, false));
        }
        return processes;
    }

    // Android ends apps with many child processes unless that is turned off (developer options, or adb before Android 14)
    public static boolean isChildProcessLimited(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false;
        String flag = "settings_enable_monitor_phantom_procs";
        String global = null;
        try {
            global = Settings.Global.getString(context.getContentResolver(), flag);
        }
        catch (SecurityException e) {}
        return !"false".equals(global) && !"false".equals(getSystemProperty("persist.sys.fflag.override."+flag));
    }

    private static String getSystemProperty(String name) {
        try {
            java.lang.Process process = Runtime.getRuntime().exec(new String[]{"getprop", name});
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                return line != null ? line.trim() : "";
            }
        }
        catch (IOException e) {
            return "";
        }
    }

    // the traffic of each network interface, which apps may not read from the kernel: name rx_bytes rx_packets tx_bytes tx_packets
    public static void writeNetworkStats(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        ConnectivityManager connectivityManager = context.getSystemService(ConnectivityManager.class);
        LinkedHashSet<String> names = new LinkedHashSet<>();
        names.add("lo");
        for (Network network : connectivityManager.getAllNetworks()) {
            LinkProperties linkProperties = connectivityManager.getLinkProperties(network);
            if (linkProperties != null && linkProperties.getInterfaceName() != null) names.add(linkProperties.getInterfaceName());
        }

        StringBuilder data = new StringBuilder();
        for (String name : names) {
            data.append(name)
                .append(' ').append(Math.max(TrafficStats.getRxBytes(name), 0))
                .append(' ').append(Math.max(TrafficStats.getRxPackets(name), 0))
                .append(' ').append(Math.max(TrafficStats.getTxBytes(name), 0))
                .append(' ').append(Math.max(TrafficStats.getTxPackets(name), 0))
                .append('\n');
        }

        File file = new File(getRootDir(context), "run/winlinux/netstats");
        File tempFile = new File(file.getPath()+".new");
        if (FileUtils.writeString(tempFile, data.toString())) tempFile.renameTo(file);
    }

    public static void runInSession(Context context, String command) {
        startQuietly(createProcess(context, "/usr/lib/winlinux/winlinux-run", USER, command));
    }

    public static void setProcessAffinity(Context context, int pid, int affinityMask) {
        startQuietly(createProcess(context, "-c", "taskset -a -p "+Integer.toHexString(affinityMask)+" "+pid));
    }

    private static void startQuietly(ProcessBuilder processBuilder) {
        try {
            processBuilder.redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
        }
        catch (IOException e) {}
    }

    public static void killProcesses(Context context) {
        List<Integer> pids = findProcesses(context);
        if (pids.isEmpty()) return;
        for (int pid : pids) Process.sendSignal(pid, 15);
        for (int i = 0; i < 20 && !(pids = findProcesses(context)).isEmpty(); i++) {
            try {
                Thread.sleep(100);
            }
            catch (InterruptedException e) {
                break;
            }
        }
        for (int pid : pids) Process.killProcess(pid);
    }
}
