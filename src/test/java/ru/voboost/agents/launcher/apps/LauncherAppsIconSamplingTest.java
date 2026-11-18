package ru.voboost.agents.launcher.apps;

import java.util.Arrays;

final class LauncherAppsIconSamplingTest {
    @org.junit.jupiter.api.Test
    void reductionIntegratesSourcePixelsWithoutTransparentRgbBleed() {
        int[] p = new int[64];
        Arrays.fill(p, 0x000000ff);
        for (int i = 0; i < 64; i += 2) p[i] = 0xffff0000;
        int[] before = p.clone();
        org.junit.jupiter.api.Assertions.assertEquals(
                0x80ff0000,
                LauncherAppsIconSampling.reduce(p, 8, 8, 1, 1, .125, 0, 0, 0, 0, 1, 1)[0]);
        org.junit.jupiter.api.Assertions.assertArrayEquals(before, p);
    }

    @org.junit.jupiter.api.Test
    void fractionalGeometryPreservesSubpixelCoverage() {
        int[] p = {0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff};
        org.junit.jupiter.api.Assertions.assertArrayEquals(
                new int[] {0xbfffffff, 0x40ffffff},
                LauncherAppsIconSampling.reduce(p, 2, 2, 2, 1, .5, .25, 0, 0, 0, 2, 1));
        org.junit.jupiter.api.Assertions.assertEquals(
                0x80ffffff,
                LauncherAppsIconSampling.reduce(p, 2, 2, 1, 1, .5, 0, 0, .25, 0, .75, 1)[0]);
    }

    @org.junit.jupiter.api.Test
    void highFrequencyDetailBecomesAreaAverageRatherThanAliasing() {
        int[] p = new int[64];
        for (int i = 0; i < p.length; i++) p[i] = (i % 8 < 4) ? 0xffffffff : 0xff000000;
        org.junit.jupiter.api.Assertions.assertEquals(
                0xff808080,
                LauncherAppsIconSampling.reduce(p, 8, 8, 1, 1, .125, 0, 0, 0, 0, 1, 1)[0]);
    }

    @org.junit.jupiter.api.Test
    void nativeCornerCoverageKeepsAntialiasButRejectsRemoteShadow() {
        int[] p = new int[49];
        p[24] = 0xffffffff;
        p[16] = p[0] = 0x20ffffff;
        int[] before = p.clone();
        int[] mask = LauncherAppsIconSampling.cornerCoverage(p, 7, 7, 64);
        org.junit.jupiter.api.Assertions.assertEquals(0xffffffff, mask[24]);
        org.junit.jupiter.api.Assertions.assertEquals(0x20ffffff, mask[16]);
        org.junit.jupiter.api.Assertions.assertEquals(0, mask[0]);
        org.junit.jupiter.api.Assertions.assertArrayEquals(before, p);
    }

    public static void main(String[] args) {
        LauncherAppsIconSamplingTest t = new LauncherAppsIconSamplingTest();
        t.reductionIntegratesSourcePixelsWithoutTransparentRgbBleed();
        t.fractionalGeometryPreservesSubpixelCoverage();
        t.highFrequencyDetailBecomesAreaAverageRatherThanAliasing();
        t.nativeCornerCoverageKeepsAntialiasButRejectsRemoteShadow();
        System.out.println("PASS: 4 sampling tests");
    }
}
