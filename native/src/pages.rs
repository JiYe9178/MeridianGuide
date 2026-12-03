use crate::rules::{Sign, Step, TRACKED, injuries, recommend};
use crate::*;

const TABS: [(Page, &str, &str); 5] = [
    (Page::Today, "today", "INDIGO"),
    (Page::Cultivation, "cultivation", "JADE"),
    (Page::Health, "health", "CINNABAR"),
    (Page::Mechanics, "mechanics", "INDIGO"),
    (Page::World, "world", "OCHRE"),
];

const SCROLLS: &[Item] = &[
    item(
        "meridian_progression:fragment_scroll",
        Some("minecraft:book"),
        "slot.scrolls.notes",
    ),
    item(
        "meridian_progression:gathering_scroll",
        Some("minecraft:paper"),
        "slot.scrolls.gather",
    ),
    item(
        "meridian_progression:inner_vision_scroll",
        Some("minecraft:ender_eye"),
        "slot.scrolls.inspect",
    ),
];
const TREATMENTS: &[Item] = &[
    item("minecraft:potion", None, "slot.treatments.potion"),
    item("minecraft:golden_apple", None, "slot.treatments.absorption"),
    item("minecraft:totem_of_undying", None, "slot.treatments.totem"),
    item("minecraft:milk_bucket", None, "slot.treatments.milk"),
];
const ARMOR: &[Item] = &[
    item("minecraft:iron_helmet", None, "slot.armor.head"),
    item("minecraft:iron_chestplate", None, "slot.armor.chest"),
    item("minecraft:iron_leggings", None, "slot.armor.legs"),
    item("minecraft:iron_boots", None, "slot.armor.feet"),
];
const BREW: &[Item] = &[
    item("minecraft:cauldron", None, "slot.brew.cauldron"),
    item("minecraft:campfire", None, "slot.brew.fire"),
    item("minecraft:glowstone_dust", None, "slot.brew.glowstone"),
    item("minecraft:stick", None, "slot.brew.stick"),
];
const STORY: &[Item] = &[item("minecraft:bell", None, "slot.story.bell")];

pub(crate) fn render(input: &Input) -> Snapshot {
    let p = &input.progress;
    let signs = if input.content.healing {
        injuries(&input.effects)
    } else {
        vec![]
    };
    let urgent = signs.first().is_some_and(Sign::urgent);
    let title = TABS
        .iter()
        .find(|(page, _, _)| *page == input.page)
        .unwrap()
        .1;
    Snapshot {
        active_tab: input.page,
        subtitle: Label::new(format!("subtitle.{title}")),
        tabs: TABS
            .into_iter()
            .map(|(id, key, cloth)| Tab {
                id,
                label: Label::new(format!("tab.{key}")),
                cloth,
            })
            .collect(),
        sections: match input.page {
            Page::Today => today(p, urgent),
            Page::Cultivation => cultivation(p),
            Page::Health => health(p, input.content.healing, &signs, urgent),
            Page::Mechanics => mechanics(input.content.burden),
            Page::World => world(&input.content),
        },
        actions: actions(input.page, p, urgent),
        status: (!p.ready).then(|| Status {
            text: Label::new("state.waiting"),
            kind: "NOTE",
        }),
    }
}

fn today(p: &Progress, urgent: bool) -> Vec<Section> {
    let mut sections = Vec::new();
    if urgent {
        sections.push(section("urgent", vec![text("urgent", "today.urgent")]));
    }
    let next = match recommend(p) {
        Step::Waiting => "today.waiting",
        Step::FindNotes => "today.notes",
        Step::UnlockBreathing => "today.breathing",
        Step::OpenMeridians => "today.meridians",
    };
    let mut rows = vec![text("step", next)];
    if p.breathing && !p.cultivation {
        rows.push(text("early", "today.early_breath"));
    }
    let mut segments: Vec<_> = [
        (p.breathing, "WATER"),
        (p.cultivation, "JADE"),
        (p.inspection, "EARTH"),
        (p.middle_jiao, "INK"),
    ]
    .into_iter()
    .filter(|(unlocked, _)| p.ready && *unlocked)
    .map(|(_, tone)| Segment {
        fraction: 0.25,
        tone,
    })
    .collect();
    let value = if p.ready {
        count_label("gauge.milestones.value", segments.len(), 4)
    } else {
        Label::new("gauge.milestones.waiting")
    };
    if segments.is_empty() {
        segments.push(Segment {
            fraction: 0.0,
            tone: "WATER",
        });
    }
    rows.push(Row::Gauge {
        id: "milestones",
        label: Label::new("gauge.milestones"),
        value,
        segments,
    });
    sections.push(section("next", rows));
    sections.push(section(
        "guide",
        vec![text("how", "today.how"), art("opening")],
    ));
    sections
}

fn cultivation(p: &Progress) -> Vec<Section> {
    let mut branches = vec![
        text(
            "inspect",
            if p.inspection {
                "branch.inspect.ready"
            } else {
                "branch.inspect.find"
            },
        ),
        text(
            "middle",
            if p.middle_jiao {
                "branch.middle.ready"
            } else {
                "branch.middle.find"
            },
        ),
    ];
    if !p.ready {
        branches.push(text("permission", "branch.waiting"));
    } else if !p.cultivation {
        branches.push(text("permission", "branch.need_notes"));
    }
    let mut branch_segments: Vec<_> = [(p.inspection, "EARTH"), (p.middle_jiao, "INK")]
        .into_iter()
        .filter(|(unlocked, _)| p.ready && *unlocked)
        .map(|(_, tone)| Segment {
            fraction: 0.5,
            tone,
        })
        .collect();
    let branch_value = if p.ready {
        count_label("gauge.milestones.value", branch_segments.len(), 2)
    } else {
        Label::new("gauge.milestones.waiting")
    };
    if branch_segments.is_empty() {
        branch_segments.push(Segment {
            fraction: 0.0,
            tone: "EARTH",
        });
    }
    branches.push(Row::Gauge {
        id: "branches_meter",
        label: Label::new("gauge.branches"),
        value: branch_value,
        segments: branch_segments,
    });
    vec![
        section(
            "scrolls",
            vec![
                text("notes", "cultivation.notes"),
                text("gather", "cultivation.gather"),
                text("read", "cultivation.read"),
                slots("scroll_items", SCROLLS),
            ],
        ),
        section(
            "breathing",
            vec![
                text("start", "cultivation.breathe"),
                text("modes", "cultivation.modes"),
            ],
        ),
        section(
            "opening",
            vec![
                text("window", "cultivation.open"),
                text("blocked", "cultivation.blocked"),
            ],
        ),
        section("branches", branches),
    ]
}

fn health(p: &Progress, installed: bool, signs: &[Sign], urgent: bool) -> Vec<Section> {
    let mut current = Vec::new();
    if installed {
        if signs.is_empty() {
            current.push(text("none", "health.no_signs"));
        }
        for sign in signs {
            current.push(Row::Text {
                id: sign.id,
                text: Label::with(
                    "health.sign",
                    vec![
                        Argument::Label(Label::new(format!("injury.{}", sign.id))),
                        Argument::Number(sign.level),
                        Argument::Label(Label::new(format!("injury.{}.hint", sign.id))),
                    ],
                ),
            });
        }
        current.push(Row::Gauge {
            id: "signs_meter",
            label: Label::new("gauge.injuries"),
            value: count_label("gauge.injuries.count", signs.len(), TRACKED),
            segments: vec![Segment {
                fraction: signs.len() as f64 / TRACKED as f64,
                tone: if urgent {
                    "CINNABAR"
                } else if signs.is_empty() {
                    "JADE"
                } else {
                    "EARTH"
                },
            }],
        });
    } else {
        current.push(text("missing", "health.no_addon"));
    }
    current.push(text(
        "inspect",
        if p.inspection {
            "health.inspect.ready"
        } else {
            "health.inspect.locked"
        },
    ));
    vec![
        section("current", current),
        section(
            "health_accounts",
            vec![
                text("red", "health.red"),
                text("layers", "health.layers"),
                art("injury_regions"),
            ],
        ),
        section(
            "treatments",
            vec![
                text("ordinary", "health.ordinary"),
                text("natural", "health.natural"),
                text("absorption", "health.absorption"),
                text("totem", "health.totem"),
                text("milk", "health.milk"),
                slots("treatment_items", TREATMENTS),
            ],
        ),
    ]
}

fn mechanics(burden: bool) -> Vec<Section> {
    vec![
        section(
            "fatigue",
            vec![
                text("what", "mechanics.fatigue"),
                text(
                    "weight",
                    if burden {
                        "mechanics.burden"
                    } else {
                        "mechanics.no_burden"
                    },
                ),
                art("burden"),
            ],
        ),
        section(
            "capacity",
            vec![
                text("what", "mechanics.capacity"),
                text("where", "mechanics.capacity.where"),
            ],
        ),
        section(
            "flow",
            vec![text("what", "mechanics.flow"), art("qi_journey")],
        ),
        section(
            "armor",
            vec![
                text("what", "mechanics.armor"),
                art("armor"),
                slots("armor_items", ARMOR),
            ],
        ),
    ]
}

fn world(content: &Content) -> Vec<Section> {
    let mut sections = vec![section(
        "techniques",
        vec![
            text("learn", "world.techniques.learn"),
            text("use", "world.techniques.use"),
            text("recover", "world.techniques.recover"),
        ],
    )];
    if content.brewing {
        sections.push(section(
            "brew",
            vec![
                text("manual", "world.brew.manual"),
                text("recipe", "world.brew.recipe"),
                text("technique", "world.brew.technique"),
                text("fire", "world.brew.fire"),
                text("salve", "world.brew.salve"),
                slots("brew_items", BREW),
            ],
        ));
    }
    if content.story {
        sections.push(section(
            "story",
            vec![
                text("bell", "world.story.bell"),
                art("village_bell"),
                slots("story_items", STORY),
            ],
        ));
    }
    sections.push(section(
        "availability",
        vec![text("server", "world.server")],
    ));
    sections
}

fn actions(page: Page, p: &Progress, urgent: bool) -> Vec<Action> {
    let mut actions = Vec::new();
    let primary = "PRIMARY";
    let secondary = "SECONDARY";
    match page {
        Page::Today => {
            if urgent {
                actions.push(action("see_health", primary));
            }
            let role = if urgent { secondary } else { primary };
            match recommend(p) {
                Step::Waiting => (),
                Step::FindNotes | Step::UnlockBreathing => {
                    actions.push(action("see_cultivation", role))
                }
                Step::OpenMeridians => actions.push(action("meridians", role)),
            }
            if p.breathing && actions.len() < 2 {
                actions.push(action("breathe", secondary));
            }
        }
        Page::Cultivation => {
            if p.breathing {
                actions.push(action("breathe", primary));
            }
            if p.cultivation {
                actions.push(action(
                    "meridians",
                    if p.breathing { secondary } else { primary },
                ));
            }
        }
        Page::Health | Page::Mechanics if p.inspection => actions.push(action("inspect", primary)),
        _ => (),
    }
    actions
}

const fn item(item: &'static str, fallback: Option<&'static str>, tooltip: &'static str) -> Item {
    Item {
        item,
        fallback,
        tooltip,
    }
}
fn slots(id: &'static str, items: &'static [Item]) -> Row {
    Row::Slots { id, items }
}
fn section(id: &'static str, rows: Vec<Row>) -> Section {
    Section {
        id,
        title: Label::new(format!("section.{id}")),
        rows,
    }
}
fn text(id: &'static str, key: &str) -> Row {
    Row::Text {
        id,
        text: Label::new(key),
    }
}
fn action(id: &'static str, role: &'static str) -> Action {
    Action {
        id,
        label: Label::new(format!("action.{id}")),
        role,
    }
}
fn count_label(key: &str, current: usize, total: usize) -> Label {
    Label::with(
        key,
        vec![
            Argument::Number(current as i32),
            Argument::Number(total as i32),
        ],
    )
}
fn art(id: &str) -> Row {
    Row::Image {
        id: format!("art_{id}"),
        texture: format!("meridian_guide:textures/gui/plates/{id}.png"),
        width: 512,
        height: 320,
        caption: Label::new(format!("art.{id}")),
    }
}
