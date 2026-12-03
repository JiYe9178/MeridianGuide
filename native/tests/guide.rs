use meridian_guide_core::render_json;
use serde_json::{Value, json};

fn render(page: &str, progress: [bool; 5], content: [bool; 4], effects: &[(&str, i32)]) -> Value {
    let [ready, cultivation, breathing, inspection, middle_jiao] = progress;
    let [healing, burden, brewing, story] = content;
    let effects: Vec<_> = effects
        .iter()
        .map(|(id, amplifier)| json!({"id": id, "amplifier": amplifier}))
        .collect();
    serde_json::from_str(&render_json(&json!({
        "page":page,"progress":{"ready":ready,"cultivation":cultivation,"breathing":breathing,
        "inspection":inspection,"middleJiao":middle_jiao},"content":{"healing":healing,"burden":burden,
        "brewing":brewing,"story":story},"effects":effects
    }).to_string()).unwrap()).unwrap()
}

fn ids(rows: &Value) -> Vec<&str> {
    rows.as_array()
        .map(|values| values.iter().map(|v| v["id"].as_str().unwrap()).collect())
        .unwrap_or_default()
}

#[test]
fn recommendations_preserve_independent_origin_breathing() {
    for (progress, message, actions) in [
        ([false; 5], "today.waiting", vec![]),
        (
            [true, false, false, false, false],
            "today.notes",
            vec!["see_cultivation"],
        ),
        (
            [true, false, true, false, false],
            "today.notes",
            vec!["see_cultivation", "breathe"],
        ),
        (
            [true, true, false, false, false],
            "today.breathing",
            vec!["see_cultivation"],
        ),
        (
            [true, true, true, true, true],
            "today.meridians",
            vec!["meridians", "breathe"],
        ),
    ] {
        let page = render("today", progress, [false; 4], &[]);
        assert_eq!(page["sections"][0]["rows"][0]["text"]["key"], message);
        assert_eq!(ids(&page["actions"]), actions);
        assert_eq!(page["status"].is_null(), progress[0]);
        assert_eq!(
            ids(&page["tabs"]),
            ["today", "cultivation", "health", "mechanics", "world"]
        );
        if progress == [true, false, true, false, false] {
            assert_eq!(
                ids(&page["sections"][0]["rows"]),
                ["step", "early", "milestones"]
            );
        }
    }
}

#[test]
fn urgent_signs_lead_and_keep_progression_action() {
    let effects = [
        ("meridian_vanilla_healing:dizziness", 0),
        ("meridian_vanilla_healing:leg_injury", 0),
        ("meridian_vanilla_healing:arm_injury", 1),
        ("meridian_vanilla_healing:leg_injury", 1),
        ("meridian_vanilla_healing:crippled_hand", 0),
        ("other:hip_injury", 3),
    ];
    let page = render("today", [true; 5], [true; 4], &effects);
    assert_eq!(ids(&page["sections"]), ["urgent", "next", "guide"]);
    assert_eq!(ids(&page["actions"]), ["see_health", "meridians"]);
    assert_eq!(page["actions"][0]["role"], "PRIMARY");
    assert_eq!(page["actions"][1]["role"], "SECONDARY");
    let health = render("health", [true; 5], [true; 4], &effects);
    let rows = &health["sections"][0]["rows"];
    assert_eq!(
        ids(rows),
        [
            "crippled_hand",
            "leg_injury",
            "arm_injury",
            "dizziness",
            "signs_meter",
            "inspect"
        ]
    );
    assert_eq!(rows[1]["text"]["args"][1], 2);
    assert_eq!(
        rows[4]["segments"][0],
        json!({"fraction":0.5,"tone":"CINNABAR"})
    );
}

#[test]
fn injuries_are_exact_synced_ids_and_clear_on_next_snapshot() {
    let forms = [
        "leg_injury",
        "hip_injury",
        "arm_injury",
        "crippled_hand",
        "abdomen_injury",
        "short_breath",
        "neck_injury",
        "dizziness",
    ];
    for effect in forms {
        let id = format!("meridian_vanilla_healing:{effect}");
        let page = render("health", [true; 5], [true; 4], &[(&id, 0)]);
        assert_eq!(page["sections"][0]["rows"][0]["id"], effect);
    }
    for effects in [
        vec![],
        vec![
            ("minecraft:blindness", 1),
            ("minecraft:nausea", 1),
            ("other:leg_injury", 3),
            ("meridian_vanilla_healing:hip_injury", -1),
        ],
    ] {
        let page = render("health", [true; 5], [true; 4], &effects);
        assert_eq!(
            ids(&page["sections"][0]["rows"]),
            ["none", "signs_meter", "inspect"]
        );
    }
    for amplifier in [0, 1] {
        let page = render(
            "today",
            [true; 5],
            [true; 4],
            &[("meridian_vanilla_healing:hip_injury", amplifier)],
        );
        assert_eq!(
            page["actions"][0]["id"],
            if amplifier == 1 {
                "see_health"
            } else {
                "meridians"
            }
        );
    }
}

#[test]
fn optional_addons_change_only_their_sections_and_media_references_survive() {
    let missing = render("world", [false; 5], [false; 4], &[]);
    assert_eq!(ids(&missing["sections"]), ["techniques", "availability"]);
    let brew_only = render("world", [false; 5], [false, false, true, false], &[]);
    assert_eq!(
        ids(&brew_only["sections"]),
        ["techniques", "brew", "availability"]
    );
    let story_only = render("world", [false; 5], [false, false, false, true], &[]);
    assert_eq!(
        ids(&story_only["sections"]),
        ["techniques", "story", "availability"]
    );
    assert_eq!(
        story_only["sections"][1]["rows"][1]["texture"],
        "meridian_guide:textures/gui/plates/village_bell.png"
    );
    let cultivation = render("cultivation", [true; 5], [true; 4], &[]);
    assert_eq!(ids(&cultivation["actions"]), ["breathe", "meridians"]);
    let notes = &cultivation["sections"][0]["rows"][3]["items"][0];
    assert_eq!(notes["item"], "meridian_progression:fragment_scroll");
    assert_eq!(notes["fallback"], "minecraft:book");
    assert_eq!(
        ids(&render("mechanics", [true; 5], [true; 4], &[])["sections"]),
        ["fatigue", "capacity", "flow", "armor"]
    );
}

#[test]
fn rejects_malformed_requests() {
    assert!(render_json("not JSON").is_err());
    assert!(render_json(r#"{"page":"arbitrary"}"#).is_err());
}
