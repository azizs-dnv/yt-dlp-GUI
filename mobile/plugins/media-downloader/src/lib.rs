use tauri::{
    Manager, Runtime,
    plugin::{Builder, TauriPlugin},
};

pub use models::*;

#[cfg(desktop)]
mod desktop;
#[cfg(mobile)]
mod mobile;

mod commands;
mod error;
mod models;

pub use error::{Error, Result};

#[cfg(desktop)]
use desktop::MediaDownloader;
#[cfg(mobile)]
use mobile::MediaDownloader;

/// Extensions to [`tauri::App`], [`tauri::AppHandle`] and [`tauri::Window`] to access the media-downloader APIs.
pub trait MediaDownloaderExt<R: Runtime> {
    fn media_downloader(&self) -> &MediaDownloader<R>;
}

impl<R: Runtime, T: Manager<R>> crate::MediaDownloaderExt<R> for T {
    fn media_downloader(&self) -> &MediaDownloader<R> {
        self.state::<MediaDownloader<R>>().inner()
    }
}

/// Initializes the plugin.
pub fn init<R: Runtime>() -> TauriPlugin<R> {
    Builder::new("media-downloader")
        .invoke_handler(tauri::generate_handler![
            commands::get_app_info,
            commands::get_info,
            commands::get_history,
            commands::update_ytdlp,
            commands::start_download,
            commands::cancel_download,
            commands::open_download_folder,
        ])
        .setup(|app, api| {
            #[cfg(mobile)]
            let media_downloader = mobile::init(app, api)?;
            #[cfg(desktop)]
            let media_downloader = desktop::init(app, api)?;
            app.manage(media_downloader);
            Ok(())
        })
        .build()
}
