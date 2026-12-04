package com.winlator.xenvironment.components;

import com.winlator.renderer.ScreenCapture;
import com.winlator.xenvironment.EnvironmentComponent;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;

public class ScreenCaptureComponent extends EnvironmentComponent {
    private static final int TOKEN_LENGTH = 32;
    private final ScreenCapture screenCapture;
    private final byte[] token = new byte[TOKEN_LENGTH];
    private final ArrayList<Thread> threads = new ArrayList<>();
    private ServerSocketChannel serverChannel;

    public ScreenCaptureComponent(ScreenCapture screenCapture) {
        this.screenCapture = screenCapture;

        final String digits = "0123456789abcdef";
        SecureRandom random = new SecureRandom();
        for (int i = 0; i < TOKEN_LENGTH; i++) token[i] = (byte)digits.charAt(random.nextInt(digits.length()));

        try {
            serverChannel = ServerSocketChannel.open();
            serverChannel.bind(new InetSocketAddress("127.0.0.1", 0));
        }
        catch (IOException e) {
            serverChannel = null;
        }
    }

    public String getAddress() {
        if (serverChannel == null) return null;
        return serverChannel.socket().getLocalPort()+":"+new String(token, StandardCharsets.US_ASCII);
    }

    @Override
    public void start() {
        if (serverChannel == null) return;
        startThread(() -> {
            try {
                while (true) {
                    SocketChannel channel = serverChannel.accept();
                    startThread(() -> handleClient(channel));
                }
            }
            catch (IOException e) {}
        });
    }

    @Override
    public void stop() {
        if (serverChannel == null) return;
        try {
            serverChannel.close();
        }
        catch (IOException e) {}

        synchronized (threads) {
            for (Thread thread : threads) thread.interrupt();
            threads.clear();
        }
    }

    private void startThread(Runnable runnable) {
        Thread thread = new Thread(runnable);
        synchronized (threads) {
            threads.add(thread);
        }
        thread.start();
    }

    private void handleClient(SocketChannel client) {
        try (SocketChannel channel = client) {
            channel.socket().setTcpNoDelay(true);

            ByteBuffer received = ByteBuffer.allocate(TOKEN_LENGTH);
            if (!readFully(channel, received) || !MessageDigest.isEqual(received.array(), token)) return;

            ByteBuffer header = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
            header.putInt(screenCapture.width).putInt(screenCapture.height).flip();
            writeFully(channel, header);

            ByteBuffer request = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
            ByteBuffer frame = ByteBuffer.allocateDirect(screenCapture.width * screenCapture.height * 4);
            while (readFully(channel, request)) {
                int frameId = screenCapture.waitForFrame(request.getInt(0), frame);
                header.clear();
                header.putInt(frameId).putInt(screenCapture.width).putInt(screenCapture.height).putInt(0).flip();
                writeFully(channel, header);
                writeFully(channel, frame);
            }
        }
        catch (IOException | InterruptedException e) {}
        finally {
            synchronized (threads) {
                threads.remove(Thread.currentThread());
            }
        }
    }

    private static boolean readFully(SocketChannel channel, ByteBuffer buffer) throws IOException {
        buffer.clear();
        while (buffer.hasRemaining()) {
            if (channel.read(buffer) < 0) return false;
        }
        return true;
    }

    private static void writeFully(SocketChannel channel, ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) channel.write(buffer);
    }
}
