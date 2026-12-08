use tauri::{AppHandle, Runtime, command};

use crate::models::*;
use crate::{MediaDownloaderExt, Result};

#[command]
pub(crate) async fn get_app_info<R: Runtime>(app: AppHandle<R>) -> Result<AppInfo> {
    app.media_downloader().get_app_info()
}

#[command]
pub(crate) async fn get_info<R: Runtime>(
    app: AppHandle<R>,
    request: InfoRequest,
) -> Result<VideoInfo> {
    app.media_downloader().get_info(request)
}

#[command]
pub(crate) async fn get_history<R: Runtime>(app: AppHandle<R>) -> Result<HistoryResponse> {
    app.media_downloader().get_history()
}

#[command]
pub(crate) async fn update_ytdlp<R: Runtime>(app: AppHandle<R>) -> Result<UpdateResponse> {
    app.media_downloader().update_ytdlp()
}

#[command]
pub(crate) async fn start_download<R: Runtime>(
    app: AppHandle<R>,
    request: StartRequest,
) -> Result<StartResponse> {
    app.media_downloader().start_download(request)
}

#[command]
pub(crate) async fn cancel_download<R: Runtime>(app: AppHandle<R>) -> Result<EmptyResponse> {
    app.media_downloader().cancel_download()
}

#[command]
pub(crate) async fn open_download_folder<R: Runtime>(app: AppHandle<R>) -> Result<EmptyResponse> {
    app.media_downloader().open_download_folder()
}
