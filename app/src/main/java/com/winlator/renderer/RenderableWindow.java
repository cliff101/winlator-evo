package com.winlator.renderer;

import com.winlator.xserver.Drawable;

class RenderableWindow {
    final Drawable content;
    short rootX;
    short rootY;
    final boolean transparent;
    final float opacity;
    final FullscreenTransformation fullscreenTransformation;
    final int[][] visibleRects;

    public RenderableWindow(Drawable content, int rootX, int rootY, boolean transparent, float opacity, FullscreenTransformation fullscreenTransformation, int[][] visibleRects) {
        this.content = content;
        this.rootX = (short)rootX;
        this.rootY = (short)rootY;
        this.transparent = transparent;
        this.opacity = opacity;
        this.fullscreenTransformation = fullscreenTransformation;
        this.visibleRects = visibleRects;
    }
}
