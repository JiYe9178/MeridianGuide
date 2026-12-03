package io.github.jiye9178.meridianguide;

import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;

/** 只解释既有的权限和效果，不计算真实身体、伤害或真元。 */
final class GuideRules {
    private static final String HEALING_PREFIX = "meridian_vanilla_healing:";

    private GuideRules() {}

    enum Step { WAITING, FIND_NOTES, UNLOCK_BREATHING, OPEN_MERIDIANS }

    record Progress(boolean ready, boolean cultivation, boolean breathing, boolean inspection, boolean middleJiao) {
        static final Progress OFFLINE = new Progress(false, false, false, false, false);
    }

    static Step recommend(Progress progress) {
        // 札记开放修炼页；出身的吐纳特许可以独立存在，不等于读过札记。
        if (!progress.ready()) {
            return Step.WAITING;
        }
        if (!progress.cultivation()) {
            return Step.FIND_NOTES;
        }
        return progress.breathing() ? Step.OPEN_MERIDIANS : Step.UNLOCK_BREATHING;
    }

    enum Injury {
        CRIPPLED_HAND("crippled_hand"),
        LEG_INJURY("leg_injury"),
        HIP_INJURY("hip_injury"),
        ARM_INJURY("arm_injury"),
        ABDOMEN_INJURY("abdomen_injury"),
        SHORT_BREATH("short_breath"),
        NECK_INJURY("neck_injury"),
        DIZZINESS("dizziness");

        private final String path;

        Injury(String path) {
            this.path = path;
        }

        String path() {
            return path;
        }
    }

    record Effect(String id, int amplifier) {}

    record Sign(Injury injury, int level) {
        boolean urgent() {
            return injury == Injury.CRIPPLED_HAND
                    || level >= 2 && (injury == Injury.LEG_INJURY || injury == Injury.HIP_INJURY);
        }
    }

    static List<Sign> injuries(Collection<Effect> active) {
        // 只信八个已登记的完整 ID；失明、反胃等效果的来源不能从客户端反推。
        var found = new EnumMap<Injury, Integer>(Injury.class);
        for (Effect effect : active) {
            if (effect.amplifier() < 0 || !effect.id().startsWith(HEALING_PREFIX)) {
                continue;
            }
            for (Injury injury : Injury.values()) {
                if (effect.id().equals(HEALING_PREFIX + injury.path())) {
                    found.merge(injury, effect.amplifier() + 1, Math::max);
                    break;
                }
            }
        }
        return found.entrySet().stream().map(entry -> new Sign(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(Sign::urgent).reversed().thenComparing(Sign::injury))
                .toList();
    }
}
