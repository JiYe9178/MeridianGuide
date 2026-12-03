#[cfg(all(windows, target_arch = "x86_64"))]
mod bridge;
mod pages;
mod rules;

use serde::{Deserialize, Serialize};

pub fn render_json(input: &str) -> Result<String, serde_json::Error> {
    let input: Input = serde_json::from_str(input)?;
    serde_json::to_string(&pages::render(&input))
}

#[derive(Clone, Copy, Deserialize, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
enum Page {
    Today,
    Cultivation,
    Health,
    Mechanics,
    World,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Progress {
    ready: bool,
    cultivation: bool,
    breathing: bool,
    inspection: bool,
    middle_jiao: bool,
}

#[derive(Deserialize)]
struct Content {
    healing: bool,
    burden: bool,
    brewing: bool,
    story: bool,
}

#[derive(Deserialize)]
struct Effect {
    id: String,
    amplifier: i32,
}

#[derive(Deserialize)]
struct Input {
    page: Page,
    progress: Progress,
    content: Content,
    effects: Vec<Effect>,
}

#[derive(Serialize)]
struct Label {
    key: String,
    #[serde(skip_serializing_if = "Vec::is_empty")]
    args: Vec<Argument>,
}

#[derive(Serialize)]
#[serde(untagged)]
enum Argument {
    Number(i32),
    Label(Label),
}

impl Label {
    fn new(key: impl Into<String>) -> Self {
        Self {
            key: key.into(),
            args: vec![],
        }
    }
    fn with(key: &str, args: Vec<Argument>) -> Self {
        Self {
            key: key.into(),
            args,
        }
    }
}

#[derive(Serialize)]
struct Tab {
    id: Page,
    label: Label,
    cloth: &'static str,
}

#[derive(Serialize)]
struct Section {
    id: &'static str,
    title: Label,
    rows: Vec<Row>,
}

#[derive(Serialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
enum Row {
    Text {
        id: &'static str,
        text: Label,
    },
    Gauge {
        id: &'static str,
        label: Label,
        value: Label,
        segments: Vec<Segment>,
    },
    Image {
        id: String,
        texture: String,
        width: u32,
        height: u32,
        caption: Label,
    },
    Slots {
        id: &'static str,
        items: &'static [Item],
    },
}

#[derive(Serialize)]
struct Segment {
    fraction: f64,
    tone: &'static str,
}

#[derive(Serialize)]
struct Item {
    item: &'static str,
    fallback: Option<&'static str>,
    tooltip: &'static str,
}

#[derive(Serialize)]
struct Action {
    id: &'static str,
    label: Label,
    role: &'static str,
}

#[derive(Serialize)]
struct Status {
    text: Label,
    kind: &'static str,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Snapshot {
    active_tab: Page,
    subtitle: Label,
    tabs: Vec<Tab>,
    sections: Vec<Section>,
    actions: Vec<Action>,
    status: Option<Status>,
}
