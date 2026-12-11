package com.winlator.xenvironment.components;

import android.content.Context;

import com.winlator.core.Callback;
import com.winlator.linux.LinuxEnvironment;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.EnvironmentComponent;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class LinuxDesktopComponent extends EnvironmentComponent {
    private final boolean wineEnabled;
    private Callback<Integer> terminationCallback;
    private Process process;
    private volatile boolean stopping;
    private ScheduledExecutorService networkStatsWriter;

    public LinuxDesktopComponent(boolean wineEnabled) {
        this.wineEnabled = wineEnabled;
    }

    public void setTerminationCallback(Callback<Integer> terminationCallback) {
        this.terminationCallback = terminationCallback;
    }

    @Override
    public void start() {
        Context context = environment.getContext();
        String xServerSocket = environment.getRootFS().getRootDir()+UnixSocketConfig.XSERVER_PATH;
        String pulseServerSocket = environment.getRootFS().getRootDir()+UnixSocketConfig.PULSE_SERVER_PATH;
        ProcessBuilder processBuilder = LinuxEnvironment.createProcess(context, "/usr/lib/winlinux/start.sh", xServerSocket, LinuxEnvironment.USER, pulseServerSocket, wineEnabled ? "wine" : "");
        processBuilder.redirectErrorStream(true).redirectOutput(new File("/dev/null"));

        networkStatsWriter = Executors.newSingleThreadScheduledExecutor();
        networkStatsWriter.scheduleWithFixedDelay(() -> LinuxEnvironment.writeNetworkStats(context), 0, 1, TimeUnit.SECONDS);

        try {
            stopping = false;
            process = processBuilder.start();
            final Process process = this.process;
            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    int status = process.waitFor();
                    if (!stopping && terminationCallback != null) terminationCallback.call(status);
                }
                catch (InterruptedException e) {}
            });
        }
        catch (IOException e) {
            if (terminationCallback != null) terminationCallback.call(-1);
        }
    }

    @Override
    public void stop() {
        stopping = true;
        if (networkStatsWriter != null) {
            networkStatsWriter.shutdownNow();
            networkStatsWriter = null;
        }
        LinuxEnvironment.killProcesses(environment.getContext());
        process = null;
    }
}
