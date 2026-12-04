package com.winlator.renderer;

import android.opengl.GLES20;

import com.winlator.renderer.material.CaptureMaterial;

import java.nio.ByteBuffer;

public class ScreenCapture {
    public final short width;
    public final short height;
    private final GLRenderer renderer;
    private final CaptureMaterial material = new CaptureMaterial();
    private final RenderTarget sceneTarget = new RenderTarget();
    private final RenderTarget outputTarget = new RenderTarget();
    private ByteBuffer pixels;
    private int frameId = 0;
    private boolean requested = false;
    private boolean changed = true;

    public ScreenCapture(GLRenderer renderer, short width, short height) {
        this.renderer = renderer;
        this.width = width;
        this.height = height;
    }

    public synchronized int waitForFrame(int lastFrameId, ByteBuffer frame) throws InterruptedException {
        while (frameId == lastFrameId) {
            if (!requested) {
                requested = true;
                if (pixels == null) pixels = ByteBuffer.allocateDirect(width * height * 4);
                if (changed) renderer.xServerView.requestRender();
            }
            wait();
        }

        pixels.rewind();
        frame.clear();
        frame.put(pixels);
        frame.flip();
        return frameId;
    }

    synchronized void onDrawFrame() {
        if (!requested) {
            changed = true;
            return;
        }

        sceneTarget.allocateFramebuffer(width, height);
        outputTarget.allocateFramebuffer(width, height);

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sceneTarget.getFramebuffer());
        renderer.drawScene(width, height);

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outputTarget.getFramebuffer());
        material.use();
        renderer.quadVertices.bind(material.programId);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sceneTarget.getTextureId());
        material.setUniformInt(material.uniforms.screenTexture, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, renderer.quadVertices.count());
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        renderer.quadVertices.disable();

        pixels.rewind();
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);

        frameId++;
        requested = false;
        changed = false;
        notifyAll();
    }
}
