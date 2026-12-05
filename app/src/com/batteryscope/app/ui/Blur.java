package com.batteryscope.app.ui;

import android.graphics.Bitmap;

/** 低分辨率盒式模糊（API 31 以下或不支持 RenderEffect 时兜底） */
public final class Blur {

    private Blur() {
    }

    public static void boxBlur(Bitmap bmp, int radius) {
        if (radius < 1 || bmp == null) return;
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int[] pixels = new int[w * h];
        bmp.getPixels(pixels, 0, w, 0, 0, w, h);
        int[] tmp = new int[w * h];

        int div = radius * 2 + 1;
        for (int pass = 0; pass < 3; pass++) {
            horizontal(pixels, tmp, w, h, radius, div);
            vertical(tmp, pixels, w, h, radius, div);
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h);
    }

    private static void horizontal(int[] src, int[] dst, int w, int h, int r, int div) {
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int ar = 0, ag = 0, ab = 0, aa = 0;
            for (int i = -r; i <= r; i++) {
                int x = Math.min(w - 1, Math.max(0, i));
                int px = src[row + x];
                aa += (px >>> 24) & 0xFF;
                ar += (px >> 16) & 0xFF;
                ag += (px >> 8) & 0xFF;
                ab += px & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = ((aa / div) << 24) | ((ar / div) << 16) | ((ag / div) << 8) | (ab / div);
                int xOut = Math.min(w - 1, x + r + 1);
                int xIn = Math.max(0, x - r);
                int pOut = src[row + xOut];
                int pIn = src[row + xIn];
                aa += ((pOut >>> 24) & 0xFF) - ((pIn >>> 24) & 0xFF);
                ar += ((pOut >> 16) & 0xFF) - ((pIn >> 16) & 0xFF);
                ag += ((pOut >> 8) & 0xFF) - ((pIn >> 8) & 0xFF);
                ab += (pOut & 0xFF) - (pIn & 0xFF);
            }
        }
    }

    private static void vertical(int[] src, int[] dst, int w, int h, int r, int div) {
        for (int x = 0; x < w; x++) {
            int ar = 0, ag = 0, ab = 0, aa = 0;
            for (int i = -r; i <= r; i++) {
                int y = Math.min(h - 1, Math.max(0, i));
                int px = src[y * w + x];
                aa += (px >>> 24) & 0xFF;
                ar += (px >> 16) & 0xFF;
                ag += (px >> 8) & 0xFF;
                ab += px & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = ((aa / div) << 24) | ((ar / div) << 16) | ((ag / div) << 8) | (ab / div);
                int yOut = Math.min(h - 1, y + r + 1);
                int yIn = Math.max(0, y - r);
                int pOut = src[yOut * w + x];
                int pIn = src[yIn * w + x];
                aa += ((pOut >>> 24) & 0xFF) - ((pIn >>> 24) & 0xFF);
                ar += ((pOut >> 16) & 0xFF) - ((pIn >> 16) & 0xFF);
                ag += ((pOut >> 8) & 0xFF) - ((pIn >> 8) & 0xFF);
                ab += (pOut & 0xFF) - (pIn & 0xFF);
            }
        }
    }
}
