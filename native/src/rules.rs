use crate::{Effect, Progress};

pub(crate) enum Step {
    Waiting,
    FindNotes,
    UnlockBreathing,
    OpenMeridians,
}

pub(crate) fn recommend(progress: &Progress) -> Step {
    // An origin can allow breathing independently of reading the notes.
    match (progress.ready, progress.cultivation, progress.breathing) {
        (false, _, _) => Step::Waiting,
        (_, false, _) => Step::FindNotes,
        (_, true, false) => Step::UnlockBreathing,
        (_, true, true) => Step::OpenMeridians,
    }
}

const PREFIX: &str = "meridian_vanilla_healing:";
const INJURIES: [&str; TRACKED] = [
    "crippled_hand",
    "leg_injury",
    "hip_injury",
    "arm_injury",
    "abdomen_injury",
    "short_breath",
    "neck_injury",
    "dizziness",
];
pub(crate) const TRACKED: usize = 8;

pub(crate) struct Sign {
    pub id: &'static str,
    pub level: i32,
}

impl Sign {
    pub(crate) fn urgent(&self) -> bool {
        self.id == "crippled_hand"
            || self.level >= 2 && matches!(self.id, "leg_injury" | "hip_injury")
    }
}

pub(crate) fn injuries(effects: &[Effect]) -> Vec<Sign> {
    let mut levels = [0; TRACKED];
    for effect in effects.iter().filter(|effect| effect.amplifier >= 0) {
        if let Some(index) = effect
            .id
            .strip_prefix(PREFIX)
            .and_then(|id| INJURIES.iter().position(|known| *known == id))
        {
            levels[index] = levels[index].max(effect.amplifier.saturating_add(1));
        }
    }
    let mut signs: Vec<_> = INJURIES
        .into_iter()
        .zip(levels)
        .filter(|(_, level)| *level > 0)
        .map(|(id, level)| Sign { id, level })
        .collect();
    signs.sort_by_key(|sign| !sign.urgent()); // Stable ordering within each severity group.
    signs
}
