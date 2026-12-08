const COMMANDS: &[&str] = &[
    "get_app_info",
    "get_info",
    "get_history",
    "update_ytdlp",
    "start_download",
    "cancel_download",
    "open_download_folder",
];

fn main() {
    tauri_plugin::Builder::new(COMMANDS)
        .android_path("android")
        .ios_path("ios")
        .build();
}
