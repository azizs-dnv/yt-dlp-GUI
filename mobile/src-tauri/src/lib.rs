#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_media_downloader::init())
        .run(tauri::generate_context!())
        .expect("error while running Tauri application");
}
