use serde::de::DeserializeOwned;
use tauri::{
    AppHandle, Runtime,
    plugin::{PluginApi, PluginHandle},
};

use crate::models::*;

#[cfg(target_os = "ios")]
tauri::ios_plugin_binding!(init_plugin_media_downloader);

pub fn init<R: Runtime, C: DeserializeOwned>(
    _app: &AppHandle<R>,
    api: PluginApi<R, C>,
) -> crate::Result<MediaDownloader<R>> {
    #[cfg(target_os = "android")]
    let handle =
        api.register_android_plugin("com.plugin.media_downloader", "MediaDownloaderPlugin")?;
    #[cfg(target_os = "ios")]
    let handle = api.register_ios_plugin(init_plugin_media_downloader)?;
    Ok(MediaDownloader(handle))
}

pub struct MediaDownloader<R: Runtime>(PluginHandle<R>);

impl<R: Runtime> MediaDownloader<R> {
    pub fn get_app_info(&self) -> crate::Result<AppInfo> {
        self.0
            .run_mobile_plugin("getAppInfo", ())
            .map_err(Into::into)
    }

    pub fn get_info(&self, request: InfoRequest) -> crate::Result<VideoInfo> {
        self.0
            .run_mobile_plugin("getInfo", request)
            .map_err(Into::into)
    }

    pub fn get_history(&self) -> crate::Result<HistoryResponse> {
        self.0
            .run_mobile_plugin("getHistory", ())
            .map_err(Into::into)
    }

    pub fn update_ytdlp(&self) -> crate::Result<UpdateResponse> {
        self.0
            .run_mobile_plugin("updateYtDlp", ())
            .map_err(Into::into)
    }

    pub fn start_download(&self, request: StartRequest) -> crate::Result<StartResponse> {
        self.0
            .run_mobile_plugin("startDownload", request)
            .map_err(Into::into)
    }

    pub fn cancel_download(&self) -> crate::Result<EmptyResponse> {
        self.0
            .run_mobile_plugin("cancelDownload", ())
            .map_err(Into::into)
    }

    pub fn open_download_folder(&self) -> crate::Result<EmptyResponse> {
        self.0
            .run_mobile_plugin("openDownloadFolder", ())
            .map_err(Into::into)
    }
}
