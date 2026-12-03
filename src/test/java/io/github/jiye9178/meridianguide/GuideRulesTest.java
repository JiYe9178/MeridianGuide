package io.github.jiye9178.meridianguide;

import java.util.List;
import org.junit.jupiter.api.Test;

import static io.github.jiye9178.meridianguide.GuideRules.*;
import static org.junit.jupiter.api.Assertions.*;

class GuideRulesTest {
    @Test
    void waitsForProjectionAndDoesNotKeepPermissionsAfterResetOrDisconnect() {
        assertEquals(Step.WAITING, recommend(Progress.OFFLINE));
        var oldWorld = new Progress(true, true, true, true, true);
        assertEquals(Step.OPEN_MERIDIANS, recommend(oldWorld));
        assertEquals(Step.FIND_NOTES, recommend(new Progress(true, false, false, false, false)));
        assertEquals(Step.WAITING, recommend(Progress.OFFLINE));
    }

    @Test
    void readingOrderDoesNotRequireRepeatingGatheringScroll() {
        // 先读聚气但没有札记时，权威投影尚不授权吐纳；两卷齐后直接进经脉。
        assertEquals(Step.FIND_NOTES, recommend(new Progress(true, false, false, false, false)));
        assertEquals(Step.UNLOCK_BREATHING, recommend(new Progress(true, true, false, true, true)));
        assertEquals(Step.OPEN_MERIDIANS, recommend(new Progress(true, true, true, false, false)));
    }

    @Test
    void originPermissionOffersEarlyBreathingButStillRecommendsReadingNotes() {
        var origin = new Progress(true, false, true, false, false);
        assertEquals(Step.FIND_NOTES, recommend(origin));
        assertTrue(origin.breathing());
    }

    @Test
    void recognizesAllEightSignsAndIgnoresVanillaAndLookalikeEffects() {
        var forms = List.of("leg_injury", "hip_injury", "arm_injury", "crippled_hand",
                "abdomen_injury", "short_breath", "neck_injury", "dizziness");
        for (String form : forms) {
            assertEquals(form, injuries(List.of(effect(form, 0))).getFirst().injury().path());
        }
        assertTrue(injuries(List.of(new Effect("minecraft:blindness", 1),
                new Effect("minecraft:nausea", 1), new Effect("another_mod:leg_injury", 3))).isEmpty());
    }

    @Test
    void urgentSignsLeadAndDuplicateSignalsKeepTheHighestLevel() {
        List<Sign> signs = injuries(List.of(effect("dizziness", 0), effect("leg_injury", 0),
                effect("arm_injury", 1), effect("leg_injury", 1), effect("crippled_hand", 0)));
        assertEquals(List.of(Injury.CRIPPLED_HAND, Injury.LEG_INJURY, Injury.ARM_INJURY, Injury.DIZZINESS),
                signs.stream().map(Sign::injury).toList());
        assertEquals(2, signs.get(1).level());
        assertTrue(signs.get(1).urgent());
        assertFalse(signs.get(2).urgent());
        assertFalse(injuries(List.of(effect("hip_injury", 0))).getFirst().urgent());
        assertTrue(injuries(List.of(effect("hip_injury", 1))).getFirst().urgent());
        assertTrue(injuries(List.of()).isEmpty());
    }

    private static Effect effect(String path, int amplifier) {
        return new Effect("meridian_vanilla_healing:" + path, amplifier);
    }
}
