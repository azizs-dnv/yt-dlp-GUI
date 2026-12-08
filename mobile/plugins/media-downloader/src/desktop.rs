use serde::de::DeserializeOwned;
use tauri::{AppHandle, Runtime, plugin::PluginApi};

use crate::models::*;

pub fn init<R: Runtime, C: DeserializeOwned>(
    _app: &AppHandle<R>,
    _api: PluginApi<R, C>,
) -> crate::Result<MediaDownloader<R>> {
    Ok(MediaDownloader(std::marker::PhantomData))
}

pub struct MediaDownloader<R: Runtime>(std::marker::PhantomData<R>);

impl<R: Runtime> MediaDownloader<R> {
    pub fn get_app_info(&self) -> crate::Result<AppInfo> {
        Err(crate::Error::Unsupported(
            "Загрузчик доступен только в Android-приложении.".into(),
        ))
    }

    pub fn get_info(&self, _request: InfoRequest) -> crate::Result<VideoInfo> {
        Err(crate::Error::Unsupported(
            "Загрузчик доступен только в Android-приложении.".into(),
        ))
    }

    pub fn get_history(&self) -> crate::Result<HistoryResponse> {
        Err(crate::Error::Unsupported(
            "Загрузчик доступен только в Android-приложении.".into(),
        ))
    }

    pub fn update_ytdlp(&self) -> crate::Result<UpdateResponse> {
        Err(crate::Error::Unsupported(
            "Обновление yt-dlp доступно только в Android-приложении.".into(),
        ))
    }

    pub fn start_download(&self, _request: StartRequest) -> crate::Result<StartResponse> {
        Err(crate::Error::Unsupported(
            "Загрузчик доступен только в Android-приложении.".into(),
        ))
    }

    pub fn cancel_download(&self) -> crate::Result<EmptyResponse> {
        Err(crate::Error::Unsupported(
            "Загрузчик доступен только в Android-приложении.".into(),
        ))
    }

    pub fn open_download_folder(&self) -> crate::Result<EmptyResponse> {
        Err(crate::Error::Unsupported(
            "Загрузчик доступен только в Android-приложении.".into(),
        ))
    }
}
