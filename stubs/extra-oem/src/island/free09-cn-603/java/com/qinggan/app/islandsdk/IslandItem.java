package com.qinggan.app.islandsdk;

/*
 * island fixture (chain: media-popup-external-apps): the stock 70px media
 * item the OEM init creates (height 70, width 480, type MEDIA) — the
 * production agent reads it field-reflectively and never constructs one.
 */
public class IslandItem {

    private int height;
    private int width;
    private String type;

    public void setHeight(int height) {
        this.height = height;
    }

    public int getHeight() {
        return height;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public int getWidth() {
        return width;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getType() {
        return type;
    }
}
