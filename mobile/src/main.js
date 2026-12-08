const { invoke } = window.__TAURI__.core;
const { Channel } = window.__TAURI__.core;

const $ = (selector) => document.querySelector(selector);
const elements = {
  urls: $("#urls"),
  mode: $("#mode"),
  format: $("#format"),
  quality: $("#quality"),
  proxy: $("#proxy"),
  notifications: $("#notifications"),
  download: $("#download-button"),
  cancel: $("#cancel-button"),
  updateYtDlp: $("#update-ytdlp-button"),
  status: $("#status"),
  percent: $("#percent"),
  progress: $("#progress"),
  detail: $("#detail"),
  log: $("#log"),
  info: $("#info-result"),
  folder: $("#download-folder"),
  historyPanel: $("#history-panel"),
  historyList: $("#history-list"),
};

let downloading = false;
let updatingYtDlp = false;
let downloaderReady = false;
let queueStats = { total: 0, success: 0, failed: 0 };

function plugin(command, args = {}) {
  return invoke(`plugin:media-downloader|${command}`, args);
}

async function listenPlugin(event, callback) {
  const channel = new Channel();
  channel.onmessage = callback;
  await plugin("registerListener", { event, handler: channel });
}

function log(message) {
  const timestamp = new Date().toLocaleTimeString();
  elements.log.textContent = `${elements.log.textContent}${elements.log.textContent ? "\n" : ""}[${timestamp}] ${message}`;
  elements.log.scrollTop = elements.log.scrollHeight;
}

function setBusy(value) {
  downloading = value;
  elements.download.disabled = value;
  elements.cancel.disabled = !value;
  elements.updateYtDlp.disabled = value || updatingYtDlp;
}

function updateStats(stats = queueStats) {
  queueStats = stats;
  elements.detail.textContent = `Всего: ${stats.total} · Успешно: ${stats.success} · Ошибки: ${stats.failed}`;
}

function setProgress(value, message) {
  const progress = Math.max(0, Math.min(1, Number(value) || 0));
  elements.progress.value = progress;
  elements.percent.textContent = `${Math.round(progress * 100)}%`;
  if (message) elements.status.textContent = message;
}

function restoreSettings() {
  const settings = JSON.parse(localStorage.getItem("settings") || "{}");
  elements.mode.value = settings.mode || "video";
  elements.format.value = settings.format || "video";
  elements.quality.value = settings.quality || "Лучшее";
  elements.proxy.value = settings.proxy || "";
  elements.notifications.checked = settings.notifications !== false;
  if (settings.theme === "light") document.body.classList.add("light");
}

function saveSettings() {
  localStorage.setItem("settings", JSON.stringify({
    mode: elements.mode.value,
    format: elements.format.value,
    quality: elements.quality.value,
    proxy: elements.proxy.value.trim(),
    notifications: elements.notifications.checked,
    theme: document.body.classList.contains("light") ? "light" : "dark",
  }));
}

async function loadAppInfo() {
  try {
    const info = await plugin("get_app_info");
    elements.folder.textContent = info.downloadDirectory;
    updateStats(info.stats);
    downloaderReady = true;
  } catch (error) {
    elements.status.textContent = `Не удалось подключить загрузчик: ${error}`;
    log(`Ошибка запуска: ${error}`);
  }
}

async function getInfo() {
  const url = elements.urls.value.trim().split(/[\n,]/).map((part) => part.trim()).find(Boolean);
  if (!url) {
    elements.status.textContent = "Сначала вставьте ссылку";
    return;
  }

  const button = $("#info-button");
  button.disabled = true;
  button.textContent = "Загружаю информацию…";
  elements.info.hidden = false;
  elements.info.textContent = "Получение информации…";
  try {
    const info = await plugin("get_info", { request: { url, proxy: elements.proxy.value.trim() } });
    const duration = info.duration ? new Date(info.duration * 1000).toISOString().slice(11, 19) : "—";
    elements.info.textContent = `${info.title || "Без названия"} · ${info.uploader || "Автор неизвестен"} · ${duration}`;
    log(`Информация: ${info.title || url}`);
  } catch (error) {
    elements.info.textContent = `Не удалось получить информацию: ${error}`;
    log(`Ошибка информации: ${error}`);
  } finally {
    button.disabled = false;
    button.textContent = "Получить информацию";
  }
}

async function startDownload() {
  if (updatingYtDlp) {
    elements.status.textContent = "Дождитесь завершения обновления yt-dlp.";
    return;
  }

  if (!downloaderReady) {
    elements.status.textContent = "Загрузчик ещё не готов. Перезапустите приложение.";
    return;
  }

  const urls = elements.urls.value.split(/[\n,]/).map((part) => part.trim()).filter(Boolean);
  if (!urls.length) {
    elements.status.textContent = "Сначала вставьте ссылку";
    return;
  }
  if (downloading) return;

  saveSettings();
  setBusy(true);
  setProgress(0, "Подготовка очереди…");
  log(`Очередь: ${urls.length} ссылок`);
  try {
    await plugin("start_download", {
      request: {
        urls,
        playlist: elements.mode.value === "playlist",
        format: elements.format.value,
        quality: elements.quality.value,
        proxy: elements.proxy.value.trim(),
        notifications: elements.notifications.checked,
      },
    });
  } catch (error) {
    setBusy(false);
    elements.status.textContent = "Не удалось начать загрузку";
    log(`Ошибка запуска: ${error}`);
  }
}

async function updateYtDlp() {
  if (downloading || updatingYtDlp) return;

  updatingYtDlp = true;
  elements.updateYtDlp.disabled = true;
  elements.download.disabled = true;
  elements.updateYtDlp.textContent = "Обновление…";
  elements.status.textContent = "Обновляю yt-dlp до стабильной версии…";
  try {
    const result = await plugin("update_ytdlp");
    const message = result.status === "DONE"
      ? `yt-dlp обновлён до версии ${result.version}`
      : `yt-dlp уже обновлён (${result.version})`;
    elements.status.textContent = message;
    log(message);
    downloaderReady = true;
  } catch (error) {
    elements.status.textContent = `Не удалось обновить yt-dlp: ${error}`;
    log(`Ошибка обновления yt-dlp: ${error}`);
  } finally {
    updatingYtDlp = false;
    elements.updateYtDlp.disabled = downloading;
    elements.download.disabled = downloading;
    elements.updateYtDlp.textContent = "Обновить yt-dlp";
  }
}

async function cancelDownload() {
  try {
    await plugin("cancel_download");
    elements.status.textContent = "Отмена…";
    elements.cancel.disabled = true;
  } catch (error) {
    log(`Не удалось отменить загрузку: ${error}`);
  }
}

function renderHistory(entries) {
  elements.historyList.replaceChildren();
  if (!entries.length) {
    elements.historyList.textContent = "Загрузок пока нет.";
    return;
  }
  for (const entry of entries) {
    const item = document.createElement("article");
    item.className = "history-entry";
    const title = document.createElement("strong");
    title.textContent = entry.title || entry.url || "Загрузка";
    const meta = document.createElement("small");
    const time = document.createElement("span");
    time.textContent = entry.time || "";
    const result = document.createElement("span");
    result.textContent = entry.ok ? "Успешно" : "Ошибка";
    meta.append(time, result);
    item.append(title, meta);
    elements.historyList.append(item);
  }
}

async function showHistory() {
  try {
    const history = await plugin("get_history");
    updateStats(history.stats);
    renderHistory(history.entries);
    elements.historyPanel.hidden = false;
    elements.historyPanel.scrollIntoView({ behavior: "smooth", block: "start" });
  } catch (error) {
    log(`Не удалось открыть историю: ${error}`);
  }
}

async function showDownloadFolder() {
  try {
    await plugin("open_download_folder");
    const info = await plugin("get_app_info");
    elements.folder.textContent = info.downloadDirectory;
  } catch (error) {
    log(`Не удалось выбрать папку для загрузок: ${error}`);
  }
}

async function bindEvents() {
  await listenPlugin("progress", (payload) => {
    setProgress(payload.progress, payload.status);
  });
  await listenPlugin("log", (payload) => log(payload.message));
  await listenPlugin("stats", (payload) => updateStats(payload));
  await listenPlugin("finished", (payload) => {
    setBusy(false);
    setProgress(payload.success ? 1 : 0, payload.status);
    if (payload.error) log(`Ошибка: ${payload.error}`);
    else log("Очередь завершена");
    if (payload.history) renderHistory(payload.history);
  });
}

restoreSettings();
for (const selector of ["#mode", "#format", "#quality", "#proxy", "#notifications"]) {
  $(selector).addEventListener("change", saveSettings);
}
$("#info-button").addEventListener("click", getInfo);
elements.download.addEventListener("click", startDownload);
elements.cancel.addEventListener("click", cancelDownload);
elements.updateYtDlp.addEventListener("click", updateYtDlp);
$("#history-button").addEventListener("click", showHistory);
$("#close-history").addEventListener("click", () => { elements.historyPanel.hidden = true; });
$("#show-folder").addEventListener("click", showDownloadFolder);
$("#theme-toggle").addEventListener("click", () => {
  document.body.classList.toggle("light");
  saveSettings();
});

bindEvents().catch((error) => {
  elements.status.textContent = "Ошибка подключения к приложению";
  log(`Ошибка событий: ${error}`);
});
loadAppInfo();
