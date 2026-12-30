package com.luccisan.serverscanner;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

public class AutoRegionSelectorTest {
    private static AutoRegionSelector.Stats of(String region, long... samples) {
        return AutoRegionSelector.stats(region, samples);
    }

    @Test public void blocksOnlyHighPingRegions() {
        assertEquals(Collections.singleton("frankfurt"), AutoRegionSelector.allowed(Arrays.asList(
                of("frankfurt", 60, 62, 61), of("tokyo", 300, 305, 301), of("oregon", 210, 212, 211))));
    }

    @Test public void keepsEveryGoodRegion() {
        assertEquals(new HashSet<>(Arrays.asList("frankfurt", "oregon")), AutoRegionSelector.allowed(
                Arrays.asList(of("frankfurt", 60, 61), of("tokyo", 300, 300), of("oregon", 140, 141))));
    }

    @Test public void keepsBestWhenAllAreWeak() {
        assertEquals(Collections.singleton("oregon"), AutoRegionSelector.allowed(Arrays.asList(
                of("frankfurt", 100, 400, 100), of("tokyo", 300, 300, 300), of("oregon", 200, 200, 200))));
    }

    @Test public void blocksLossyRegion() {
        assertEquals(Collections.singleton("oregon"), AutoRegionSelector.allowed(Arrays.asList(
                of("frankfurt", 50, -1, -1, 50), of("oregon", 120, 120, 120, 120))));
    }

    @Test public void blocksNothingWhenNothingAnswers() {
        assertEquals(3, AutoRegionSelector.allowed(Arrays.asList(
                of("frankfurt", -1, -1), of("tokyo", -1), of("oregon", -1))).size());
    }
}
