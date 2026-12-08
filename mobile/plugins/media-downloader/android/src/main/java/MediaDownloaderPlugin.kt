package com.plugin.media_downloader

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.widget.Toast
import app.tauri.annotation.Command
import app.tauri.annotation.ActivityCallback
import app.tauri.annotation.InvokeArg
import app.tauri.annotation.Permission
import app.tauri.annotation.PermissionCallback
import app.tauri.annotation.TauriPlugin
import app.tauri.plugin.Invoke
import app.tauri.plugin.JSObject
import app.tauri.plugin.Plugin
import androidx.activity.result.ActivityResult
import androidx.core.content.ContextCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val DOWNLOADS_FOLDER = "YT Downloader Pro"
private const val LEGACY_STORAGE_PERMISSION = "legacy-storage"
private const val PREFERENCES_NAME = "media_downloader"
private const val DOWNLOAD_TREE_URI_KEY = "download_tree_uri"

@InvokeArg
class InfoArgs {
  lateinit var url: String
  var proxy: String = ""
}

@InvokeArg
class StartArgs {
  var urls: ArrayList<String> = arrayListOf()
  var playlist: Boolean = false
  var format: String = "video"
  var quality: String = "Лучшее"
  var proxy: String = ""
  var notifications: Boolean = true
}

@TauriPlugin(
  permissions = [
    Permission(
      strings = [Manifest.permission.WRITE_EXTERNAL_STORAGE],
      alias = LEGACY_STORAGE_PERMISSION,
    ),
  ],
)
class MediaDownloaderPlugin(private val activity: Activity) : Plugin(activity) {
  private val worker = Executors.newSingleThreadExecutor()
  private val cancelled = AtomicBoolean(false)
  private val downloadRunning = AtomicBoolean(false)
  @Volatile private var activeProcessId: String? = null
  @Volatile private var notificationsEnabled = false

  private val downloadsDirectory: File
    get() = File(
      activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: File(activity.filesDir, "Downloads"),
      DOWNLOADS_FOLDER,
    )

  private val publicDownloadsDirectory: File
    get() = File(
      Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
      DOWNLOADS_FOLDER,
    )

  @Synchronized
  private fun initializeDownloader() {
    YoutubeDL.getInstance().init(activity.application)
    FFmpeg.getInstance().init(activity.application)
  }

  @Command
  fun getAppInfo(invoke: Invoke) {
    worker.execute {
      try {
        initializeDownloader()
        downloadsDirectory.mkdirs()
        val state = readState()
        val response = JSObject()
        response.put("downloadDirectory", downloadDirectoryLabel())
        response.put("stats", state.getJSONObject("stats"))
        invoke.resolve(response)
      } catch (error: Exception) {
        invoke.reject(error.message ?: "Не удалось инициализировать загрузчик")
      }
    }
  }

  @Command
  fun getHistory(invoke: Invoke) {
    worker.execute {
      try {
        invoke.resolve(toJSObject(readState()))
      } catch (error: Exception) {
        invoke.reject(error.message ?: "Не удалось прочитать историю")
      }
    }
  }

  @Command
  fun updateYtDlp(invoke: Invoke) {
    worker.execute {
      try {
        initializeDownloader()
        val status = checkNotNull(YoutubeDL.getInstance().updateYoutubeDL(
          activity.applicationContext,
          YoutubeDL.UpdateChannel._NIGHTLY,
        )) { "Обновление yt-dlp не вернуло результат" }
        val response = JSObject()
        response.put("status", status.name)
        response.put("version", YoutubeDL.getInstance().versionName(activity))
        invoke.resolve(response)
      } catch (error: Exception) {
        invoke.reject(error.message ?: "Не удалось обновить yt-dlp")
      }
    }
  }

  @Command
  fun getInfo(invoke: Invoke) {
    val args = invoke.parseArgs(InfoArgs::class.java)
    worker.execute {
      try {
        initializeDownloader()
        val request = YoutubeDLRequest(args.url)
        if (args.proxy.isNotBlank()) request.addOption("--proxy", args.proxy)
        val info = YoutubeDL.getInstance().getInfo(request)
        val response = JSObject()
        response.put("title", info.title ?: "Без названия")
        response.put("uploader", info.uploader ?: "Неизвестный автор")
        response.put("duration", info.duration.takeIf { it > 0 })
        invoke.resolve(response)
      } catch (error: Exception) {
        invoke.reject(error.message ?: "Не удалось получить информацию")
      }
    }
  }

  @Command
  fun startDownload(invoke: Invoke) {
    val args = invoke.parseArgs(StartArgs::class.java)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && selectedDownloadTree() == null &&
      ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      requestPermissionForAlias(LEGACY_STORAGE_PERMISSION, invoke, "startDownloadPermissionCallback")
      return
    }

    startDownloadWithArgs(invoke, args)
  }

  @PermissionCallback
  private fun startDownloadPermissionCallback(invoke: Invoke) {
    if (ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      invoke.reject("Разрешите доступ к файлам, чтобы сохранять видео в папку Download.")
      return
    }

    startDownloadWithArgs(invoke, invoke.parseArgs(StartArgs::class.java))
  }

  private fun startDownloadWithArgs(invoke: Invoke, args: StartArgs) {
    val urls = args.urls.map(String::trim).filter(String::isNotEmpty)
    if (urls.isEmpty()) {
      invoke.reject("Очередь ссылок пуста")
      return
    }
    if (!downloadRunning.compareAndSet(false, true)) {
      invoke.reject("Загрузка уже выполняется")
      return
    }

    cancelled.set(false)
    notificationsEnabled = args.notifications
    val response = JSObject()
    response.put("started", true)
    invoke.resolve(response)

    worker.execute {
      runQueue(urls, args)
    }
  }

  @Command
  fun cancelDownload(invoke: Invoke) {
    cancelled.set(true)
    activeProcessId?.let { YoutubeDL.getInstance().destroyProcessById(it) }
    invoke.resolve(JSObject())
  }

  @Command
  fun openDownloadFolder(invoke: Invoke) {
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
      addFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
          Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
          Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
      )
    }
    startActivityForResult(invoke, intent, "downloadTreePickerResult")
  }

  @ActivityCallback
  private fun downloadTreePickerResult(invoke: Invoke, result: ActivityResult) {
    if (result.resultCode != Activity.RESULT_OK) {
      invoke.resolve(JSObject())
      return
    }

    val uri = result.data?.data
    if (uri == null) {
      invoke.reject("Не удалось получить выбранную папку.")
      return
    }

    try {
      val flags = (result.data?.flags ?: 0) and
        (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
      check(flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) {
        "Android не предоставил разрешение на запись в выбранную папку."
      }
      activity.contentResolver.takePersistableUriPermission(uri, flags)
      activity.getSharedPreferences(PREFERENCES_NAME, Activity.MODE_PRIVATE)
        .edit()
        .putString(DOWNLOAD_TREE_URI_KEY, uri.toString())
        .apply()
      invoke.resolve(JSObject())
    } catch (error: Exception) {
      invoke.reject(error.message ?: "Не удалось сохранить выбранную папку.")
    }
  }

  private fun runQueue(urls: List<String>, args: StartArgs) {
    var succeeded = true
    var lastError = ""
    try {
      initializeDownloader()
      downloadsDirectory.mkdirs()
      for ((index, url) in urls.withIndex()) {
        if (cancelled.get()) {
          succeeded = false
          lastError = "Загрузка отменена."
          break
        }

        emit("log", JSONObject().put("message", "[${index + 1}/${urls.size}] $url"))
        val processId = "download-${System.currentTimeMillis()}-$index"
        activeProcessId = processId
        val itemDirectory = File(downloadsDirectory, processId)
        val title = url
        var itemSucceeded = false
        var itemError = ""
        try {
          itemDirectory.mkdirs()
          val request = buildRequest(url, args, itemDirectory)
          YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
            val overallProgress = ((index + (progress / 100f)) / urls.size).toDouble()
            val status = line?.takeIf(String::isNotBlank)
              ?: "Загрузка ${index + 1}/${urls.size} · осталось ${eta} с"
            emit(
              "progress",
              JSONObject()
                .put("progress", overallProgress)
                .put("status", status),
            )
          }
          publishDownloads(itemDirectory)
          itemSucceeded = true
        } catch (error: YoutubeDL.CanceledException) {
          itemError = "Загрузка отменена."
          succeeded = false
          lastError = itemError
        } catch (error: Exception) {
          itemError = error.message ?: "Ошибка загрузки."
          succeeded = false
          lastError = itemError
          emit("log", JSONObject().put("message", "Ошибка: $itemError"))
        } finally {
          activeProcessId = null
          itemDirectory.deleteRecursively()
        }

        val state = recordDownload(title, url, itemSucceeded)
        emit("stats", state.getJSONObject("stats"))
        if (!itemSucceeded && itemError == "Загрузка отменена.") {
          break
        }
      }
    } catch (error: Exception) {
      succeeded = false
      lastError = error.message ?: "Не удалось запустить загрузчик."
    } finally {
      downloadRunning.set(false)
      val status = if (succeeded) "Очередь завершена" else "Загрузка завершена с ошибкой"
      emit(
        "finished",
        JSONObject()
          .put("success", succeeded)
          .put("status", status)
          .put("error", lastError),
      )
      if (notificationsEnabled) {
        activity.runOnUiThread {
          Toast.makeText(activity, status, Toast.LENGTH_LONG).show()
        }
      }
    }
  }

  private fun buildRequest(url: String, args: StartArgs, outputDirectory: File): YoutubeDLRequest {
    val request = YoutubeDLRequest(url)
      .addOption("-o", File(outputDirectory, "%(title)s.%(ext)s").absolutePath)
      .addOption("--no-mtime")
      .addOption("--newline")
      .addOption("--merge-output-format", "mp4")
    if (args.proxy.isNotBlank()) request.addOption("--proxy", args.proxy)

    if (args.playlist) request.addOption("--yes-playlist")
    else request.addOption("--no-playlist")

    if (args.format == "audio") {
      request.addOption("-f", "bestaudio/best")
      request.addOption("-x")
      request.addOption("--audio-format", "mp3")
      request.addOption("--audio-quality", "192K")
    } else {
      val height = args.quality.removeSuffix("p")
      val format = if (args.quality == "Лучшее") {
        "bestvideo[ext=mp4]+bestaudio/best[ext=mp4]/best"
      } else {
        require(height.toIntOrNull() != null) { "Неизвестное качество: ${args.quality}" }
        "bestvideo[height<=$height][ext=mp4]+bestaudio/" +
          "best[height<=$height][ext=mp4]/best[height<=$height]/best"
      }
      request.addOption("-f", format)
    }
    return request
  }

  private fun publishDownloads(sourceDirectory: File) {
    val files = sourceDirectory.walkTopDown()
      .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
      .toList()
    check(files.isNotEmpty()) { "Загрузчик завершился, но готовый видеофайл не найден." }

    val selectedTree = selectedDownloadTree()
    if (selectedTree != null) {
      publishToSelectedTree(files, selectedTree)
      return
    }

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      check(publicDownloadsDirectory.mkdirs() || publicDownloadsDirectory.isDirectory) {
        "Не удалось создать папку Download/$DOWNLOADS_FOLDER."
      }
      for (source in files) {
        source.copyTo(uniqueLegacyFile(source.name), overwrite = false)
      }
      return
    }

    val resolver = activity.contentResolver
    val insertedUris = mutableListOf<android.net.Uri>()
    try {
      for (source in files) {
        val mimeType = MimeTypeMap.getSingleton()
          .getMimeTypeFromExtension(source.extension.lowercase(Locale.ROOT))
          ?: "application/octet-stream"
        val values = ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueMediaStoreName(source.name))
          put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
          put(
            MediaStore.MediaColumns.RELATIVE_PATH,
            "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_FOLDER",
          )
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)) {
          "Не удалось создать файл в папке Download."
        }
        insertedUris.add(uri)

        val output = checkNotNull(resolver.openOutputStream(uri, "w")) {
          "Не удалось записать файл в папку Download."
        }
        FileInputStream(source).use { input ->
          output.use { input.copyTo(it) }
        }
        val published = ContentValues().apply {
          put(MediaStore.MediaColumns.IS_PENDING, 0)
        }
        check(resolver.update(uri, published, null, null) == 1) {
          "Не удалось опубликовать файл в папке Download."
        }
      }
    } catch (error: Exception) {
      insertedUris.forEach { resolver.delete(it, null, null) }
      throw error
    }
  }

  private fun publishToSelectedTree(files: List<File>, treeUri: Uri) {
    val resolver = activity.contentResolver
    val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
    val rootDocumentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)
    val existingNames = mutableSetOf<String>()
    resolver.query(
      childrenUri,
      arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
      null,
      null,
      null,
    )?.use { cursor ->
      val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      while (cursor.moveToNext()) existingNames.add(cursor.getString(nameColumn))
    } ?: error("Не удалось прочитать содержимое выбранной папки.")

    val createdUris = mutableListOf<Uri>()
    try {
      for (source in files) {
        val mimeType = MimeTypeMap.getSingleton()
          .getMimeTypeFromExtension(source.extension.lowercase(Locale.ROOT))
          ?: "application/octet-stream"
        val name = uniqueFileName(source.name, existingNames)
        val uri = checkNotNull(
          DocumentsContract.createDocument(resolver, rootDocumentUri, mimeType, name),
        ) { "Не удалось создать файл в выбранной папке." }
        createdUris.add(uri)
        val output = checkNotNull(resolver.openOutputStream(uri, "w")) {
          "Не удалось записать файл в выбранную папку."
        }
        FileInputStream(source).use { input ->
          output.use { input.copyTo(it) }
        }
        existingNames.add(name)
      }
    } catch (error: Exception) {
      createdUris.forEach { DocumentsContract.deleteDocument(resolver, it) }
      throw error
    }
  }

  private fun selectedDownloadTree(): Uri? {
    val uri = activity.getSharedPreferences(PREFERENCES_NAME, Activity.MODE_PRIVATE)
      .getString(DOWNLOAD_TREE_URI_KEY, null)
      ?: return null
    return Uri.parse(uri)
  }

  private fun downloadDirectoryLabel(): String {
    val treeUri = selectedDownloadTree()
      ?: return "Download/$DOWNLOADS_FOLDER"
    val documentId = DocumentsContract.getTreeDocumentId(treeUri)
    return Uri.decode(documentId.substringAfter(':', documentId))
  }

  private fun uniqueFileName(name: String, existingNames: Set<String>): String {
    val extension = name.substringAfterLast('.', "")
    val baseName = if (extension.isEmpty()) name else name.dropLast(extension.length + 1)
    var candidate = name
    var suffix = 1
    while (candidate in existingNames) {
      candidate = if (extension.isEmpty()) "$baseName ($suffix)" else "$baseName ($suffix).$extension"
      suffix++
    }
    return candidate
  }

  private fun uniqueLegacyFile(name: String): File {
    val extension = name.substringAfterLast('.', "")
    val baseName = if (extension.isEmpty()) name else name.dropLast(extension.length + 1)
    var file = File(publicDownloadsDirectory, name)
    var suffix = 1
    while (file.exists()) {
      val uniqueName = if (extension.isEmpty()) "$baseName ($suffix)" else "$baseName ($suffix).$extension"
      file = File(publicDownloadsDirectory, uniqueName)
      suffix++
    }
    return file
  }

  private fun uniqueMediaStoreName(name: String): String {
    val resolver = activity.contentResolver
    val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_FOLDER"
    val extension = name.substringAfterLast('.', "")
    val baseName = if (extension.isEmpty()) name else name.dropLast(extension.length + 1)
    var candidate = name
    var suffix = 1
    while (resolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.MediaColumns._ID),
        "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
        arrayOf(candidate, relativePath),
        null,
      )?.use { it.moveToFirst() } == true
    ) {
      candidate = if (extension.isEmpty()) "$baseName ($suffix)" else "$baseName ($suffix).$extension"
      suffix++
    }
    return candidate
  }

  private fun readState(): JSONObject {
    val file = File(activity.filesDir, "history.json")
    if (!file.exists()) {
      return JSONObject()
        .put("stats", JSONObject().put("total", 0).put("success", 0).put("failed", 0))
        .put("entries", JSONArray())
    }
    return JSONObject(file.readText(Charsets.UTF_8))
  }

  private fun recordDownload(title: String, url: String, succeeded: Boolean): JSONObject {
    val state = readState()
    val stats = state.optJSONObject("stats")
      ?: JSONObject().put("total", 0).put("success", 0).put("failed", 0)
    stats.put("total", stats.optInt("total") + 1)
    val resultKey = if (succeeded) "success" else "failed"
    stats.put(resultKey, stats.optInt(resultKey) + 1)

    val entry = JSONObject()
      .put("time", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date()))
      .put("title", title)
      .put("url", url)
      .put("ok", succeeded)
    val previous = state.optJSONArray("entries") ?: JSONArray()
    val entries = JSONArray().put(entry)
    for (index in 0 until minOf(previous.length(), 199)) {
      entries.put(previous.getJSONObject(index))
    }
    state.put("stats", stats)
    state.put("entries", entries)

    val file = File(activity.filesDir, "history.json")
    val temporary = File(activity.filesDir, "history.json.tmp")
    temporary.writeText(state.toString(2), Charsets.UTF_8)
    check(temporary.renameTo(file)) { "Не удалось сохранить историю." }
    return state
  }

  private fun toJSObject(data: JSONObject): JSObject {
    val result = JSObject()
    val keys = data.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      result.put(key, data.get(key))
    }
    return result
  }

  private fun emit(event: String, data: JSONObject) {
    trigger(event, toJSObject(data))
  }
}
