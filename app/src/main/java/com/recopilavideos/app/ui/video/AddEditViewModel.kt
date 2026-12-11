package com.recopilavideos.app.ui.video

import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.data.VideoDraft
import com.recopilavideos.app.data.db.CategoryWithSubcategories
import com.recopilavideos.app.data.db.HashtagWithCount
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.domain.Hashtags
import com.recopilavideos.app.domain.LinkParser
import com.recopilavideos.app.domain.LinkValidation
import com.recopilavideos.app.domain.ParsedLink
import com.recopilavideos.app.importer.VideoImporter
import com.recopilavideos.app.youtube.ChannelVideo
import com.recopilavideos.app.net.AcquisitionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PickedFile(val uri: Uri, val name: String, val size: Long?)

/** Estado del selector de vídeos ya subidos al canal. */
data class ChannelPickerState(
    val open: Boolean = false,
    val loading: Boolean = false,
    val items: List<ChannelVideo> = emptyList(),
    val nextPageToken: String? = null,
    val query: String = "",
    val error: String? = null,
    /** IDs de YouTube que ya están en la biblioteca (para marcarlos). */
    val inLibrary: Set<String> = emptySet(),
)

data class AddEditUiState(
    val editingId: Long? = null,
    val existing: VideoEntity? = null,
    val urlInput: String = "",
    val analyzing: Boolean = false,
    val urlError: String? = null,
    val link: ParsedLink? = null,
    val platform: Platform? = null,
    val title: String = "",
    val titleEdited: Boolean = false,
    val notes: String = "",
    val thumbnailUrl: String? = null,
    val localThumbnailPath: String? = null,
    val customThumbnail: Boolean = false,
    val metadataNote: String? = null,
    val acquisition: AcquisitionInfo? = null,
    val downloadDirect: Boolean = false,
    val pickedFile: PickedFile? = null,
    val categoryId: Long? = null,
    val subcategoryId: Long? = null,
    val hashtags: List<String> = emptyList(),
    val hashtagInput: String = "",
    val favorite: Boolean = false,
    val duplicate: VideoEntity? = null,
    val saving: Boolean = false,
    val savedId: Long? = null,
    val error: String? = null,
    /** Vídeo del canal elegido para vincular (en lugar de subir un archivo). */
    val channelVideo: ChannelVideo? = null,
    val picker: ChannelPickerState = ChannelPickerState(),
    val youtubeConnected: Boolean = false,
) {
    val canAttachFile: Boolean get() = existing?.youtubeVideoId == null
    val canSave: Boolean
        get() = !saving && !analyzing && (link != null || pickedFile != null || existing != null || channelVideo != null) &&
            (title.isNotBlank() || pickedFile != null)
}

class AddEditViewModel(
    private val container: AppContainer,
    editId: Long?,
    initialUrl: String?,
    initialFileUri: Uri?,
) : ViewModel() {
    private val repo = container.repository
    private val _state = MutableStateFlow(
        AddEditUiState(editingId = editId, youtubeConnected = container.connection.current.isConfigured)
    )
    val state: StateFlow<AddEditUiState> = _state.asStateFlow()
    private var analyzeJob: Job? = null

    val categories: StateFlow<List<CategoryWithSubcategories>> =
        repo.observeCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allHashtags: StateFlow<List<HashtagWithCount>> =
        repo.observeHashtags().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        when {
            editId != null -> loadExisting(editId)
            initialUrl != null -> {
                val url = LinkParser.extractUrl(initialUrl) ?: initialUrl
                _state.update { it.copy(urlInput = url) }
                analyze()
            }
        }
        initialFileUri?.let { onFilePicked(it) }
    }

    private fun loadExisting(id: Long) = viewModelScope.launch {
        val d = repo.getVideo(id) ?: run {
            _state.update { it.copy(error = "El vídeo ya no existe.") }
            return@launch
        }
        val v = d.video
        val link = v.originalUrl?.let { (LinkParser.parse(it) as? LinkValidation.Valid)?.link }
        _state.update {
            it.copy(
                existing = v, urlInput = v.originalUrl.orEmpty(), link = link, platform = v.platform,
                title = v.title, titleEdited = true, notes = v.notes, thumbnailUrl = v.thumbnailUrl,
                localThumbnailPath = v.localThumbnailPath, customThumbnail = v.customThumbnail,
                categoryId = v.categoryId, subcategoryId = v.subcategoryId,
                hashtags = d.hashtags.map { h -> h.name }, favorite = v.favorite,
            )
        }
        if (link != null && v.youtubeVideoId == null && v.tempFilePath == null) {
            val acq = container.fileAcquisition.analyze(link)
            _state.update { it.copy(acquisition = acq) }
        }
    }

    fun setUrl(text: String) = _state.update { it.copy(urlInput = text, urlError = null) }

    /** Detecta plataforma, valida, obtiene título/miniatura y analiza cómo obtener el archivo. */
    fun analyze() {
        val input = _state.value.urlInput
        analyzeJob?.cancel()
        when (val result = LinkParser.parse(input)) {
            is LinkValidation.Invalid -> _state.update { it.copy(urlError = result.reason, link = null) }
            is LinkValidation.Valid -> analyzeJob = viewModelScope.launch {
                _state.update {
                    it.copy(analyzing = true, urlError = null, link = result.link, platform = result.link.platform,
                        acquisition = null, metadataNote = null)
                }
                val link = container.metadataFetcher.resolveShortLink(result.link)
                _state.update { it.copy(link = link, platform = link.platform, urlInput = link.canonicalUrl) }
                val existing = repo.findByOriginalUrl(link.canonicalUrl)
                if (existing != null && existing.id != _state.value.editingId) {
                    _state.update { it.copy(duplicate = existing) }
                }
                val meta = container.metadataFetcher.fetch(link)
                val acq = container.fileAcquisition.analyze(link)
                _state.update {
                    it.copy(
                        analyzing = false,
                        title = if (it.titleEdited && it.title.isNotBlank()) it.title else meta.title ?: it.title,
                        thumbnailUrl = meta.thumbnailUrl ?: it.thumbnailUrl,
                        metadataNote = meta.note,
                        acquisition = acq,
                        downloadDirect = acq.downloadable,
                    )
                }
            }
        }
    }

    fun dismissDuplicate() = _state.update { it.copy(duplicate = null) }

    fun setTitle(t: String) = _state.update { it.copy(title = t, titleEdited = true) }
    fun setNotes(t: String) = _state.update { it.copy(notes = t) }
    fun setCategory(id: Long?) = _state.update { it.copy(categoryId = id, subcategoryId = null) }
    fun setSubcategory(id: Long?) = _state.update { it.copy(subcategoryId = id) }
    fun setFavorite(f: Boolean) = _state.update { it.copy(favorite = f) }
    fun setDownloadDirect(on: Boolean) = _state.update { it.copy(downloadDirect = on) }
    fun setHashtagInput(t: String) {
        // Al escribir espacio o coma se confirma el hashtag.
        if (t.endsWith(" ") || t.endsWith(",")) {
            addHashtags(t)
        } else {
            _state.update { it.copy(hashtagInput = t) }
        }
    }

    fun addHashtags(text: String = _state.value.hashtagInput) {
        val parsed = Hashtags.parseList(text)
        _state.update { it.copy(hashtags = (it.hashtags + parsed).distinct(), hashtagInput = "") }
    }

    fun removeHashtag(name: String) = _state.update { it.copy(hashtags = it.hashtags - name) }

    fun onFilePicked(uri: Uri) {
        viewModelScope.launch {
            val (name, size) = withContext(Dispatchers.IO) { queryName(uri) }
            _state.update {
                it.copy(
                    pickedFile = PickedFile(uri, name ?: "Vídeo seleccionado", size),
                    channelVideo = null,
                    platform = it.platform ?: Platform.LOCAL,
                    // Si no se conoce el nombre, el título se tomará del archivo al importarlo.
                    title = if (it.title.isBlank()) VideoImporter.readableName(name) ?: it.title else it.title,
                    downloadDirect = false,
                )
            }
        }
    }

    fun clearPickedFile() = _state.update { it.copy(pickedFile = null) }

    // ------------------------------------------------ vídeos ya subidos al canal

    fun openChannelPicker() {
        _state.update { it.copy(picker = it.picker.copy(open = true, error = null)) }
        if (_state.value.picker.items.isEmpty()) loadChannelPage(reset = true)
    }

    fun closeChannelPicker() = _state.update { it.copy(picker = it.picker.copy(open = false)) }

    fun setPickerQuery(q: String) = _state.update { it.copy(picker = it.picker.copy(query = q)) }

    fun loadMoreChannelVideos() {
        if (_state.value.picker.nextPageToken != null && !_state.value.picker.loading) loadChannelPage(reset = false)
    }

    private fun loadChannelPage(reset: Boolean) {
        val token = if (reset) null else _state.value.picker.nextPageToken
        _state.update { it.copy(picker = it.picker.copy(loading = true, error = null)) }
        viewModelScope.launch {
            try {
                val page = container.youTubeSync.loadChannelVideos(token)
                val known = page.items.mapNotNull { cv -> cv.id.takeIf { repo.findByYoutubeId(it) != null } }.toSet()
                _state.update {
                    val items = if (reset) page.items else it.picker.items + page.items
                    it.copy(picker = it.picker.copy(
                        loading = false, items = items, nextPageToken = page.nextPageToken,
                        inLibrary = (if (reset) emptySet() else it.picker.inLibrary) + known,
                    ))
                }
            } catch (e: com.recopilavideos.app.youtube.AuthRequiredException) {
                _state.update { it.copy(picker = it.picker.copy(loading = false, error = e.message)) }
            } catch (e: com.recopilavideos.app.youtube.YouTubeApiException) {
                _state.update { it.copy(picker = it.picker.copy(loading = false, error = e.userMessage)) }
            } catch (e: Exception) {
                _state.update { it.copy(picker = it.picker.copy(loading = false, error = "No se pudieron cargar los vídeos del canal: ${e.message}")) }
            }
        }
    }

    /** El usuario elige un vídeo de su canal: se vinculará al guardar (no se sube nada). */
    fun selectChannelVideo(cv: ChannelVideo) {
        _state.update { s ->
            val isNew = s.existing == null && s.link == null
            val ytLink = (LinkParser.parse("https://www.youtube.com/watch?v=${cv.id}") as? LinkValidation.Valid)?.link
            s.copy(
                channelVideo = cv,
                pickedFile = null,
                downloadDirect = false,
                // Si no había enlace original, el vídeo del canal pasa a serlo.
                link = if (isNew) ytLink else s.link,
                urlInput = if (isNew) ytLink?.canonicalUrl.orEmpty() else s.urlInput,
                platform = if (isNew) Platform.YOUTUBE else s.platform,
                title = if (s.title.isBlank() || !s.titleEdited) cv.title else s.title,
                thumbnailUrl = s.thumbnailUrl ?: cv.thumbnailUrl,
                acquisition = null,
                picker = s.picker.copy(open = false),
            )
        }
    }

    fun clearChannelVideo() = _state.update { it.copy(channelVideo = null) }

    val importer get() = container.importer

    /** Miniatura ya guardada (y recortada si hacía falta) por el editor de miniaturas. */
    fun onThumbnailSaved(path: String) {
        val previous = _state.value.localThumbnailPath
        // Solo se borra la miniatura anterior si no pertenece aún al vídeo guardado.
        if (previous != null && previous != _state.value.existing?.localThumbnailPath) {
            container.importer.deleteAppFile(previous)
        }
        _state.update { it.copy(localThumbnailPath = path, customThumbnail = true) }
    }

    fun showError(message: String) = _state.update { it.copy(error = message) }

    fun clearError() = _state.update { it.copy(error = null) }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val pending = Hashtags.parseList(s.hashtagInput)
                val draft = VideoDraft(
                    id = s.editingId,
                    originalUrl = s.link?.canonicalUrl,
                    platform = s.platform ?: if (s.link != null) s.link.platform else Platform.LOCAL,
                    // Con archivo y sin título, la importación usará el nombre real del archivo.
                    title = s.title.ifBlank { if (s.pickedFile != null) "" else "Vídeo sin título" },
                    notes = s.notes,
                    thumbnailUrl = s.thumbnailUrl,
                    localThumbnailPath = s.localThumbnailPath,
                    customThumbnail = s.customThumbnail,
                    categoryId = s.categoryId,
                    subcategoryId = s.subcategoryId,
                    hashtags = (s.hashtags + pending).distinct(),
                    favorite = s.favorite,
                    acquisitionNote = if (s.channelVideo == null && s.pickedFile == null &&
                        !(s.downloadDirect && s.acquisition?.downloadable == true))
                        s.acquisition?.message else null,
                )
                // Evitar duplicados: ese vídeo del canal ya está en otra ficha.
                s.channelVideo?.let { cv ->
                    val other = repo.findByYoutubeId(cv.id)
                    if (other != null && other.id != s.editingId) {
                        _state.update { it.copy(saving = false, duplicate = other) }
                        return@launch
                    }
                }
                val id = repo.saveVideo(draft)
                when {
                    s.channelVideo != null && s.canAttachFile -> repo.linkChannelVideo(id, s.channelVideo)
                    s.pickedFile != null && s.canAttachFile -> repo.startImportFromUri(id, s.pickedFile.uri)
                    s.downloadDirect && s.acquisition?.downloadable == true && s.link != null && s.canAttachFile ->
                        repo.startDirectDownload(id, s.link.canonicalUrl)
                }
                // Conservar una copia local de la miniatura remota.
                if (s.localThumbnailPath == null && s.thumbnailUrl != null) {
                    container.appScope.launch {
                        container.importer.cacheRemoteThumbnail(s.thumbnailUrl)?.let { path ->
                            repo.updateVideo(id) { v ->
                                if (v.localThumbnailPath == null) v.copy(localThumbnailPath = path) else {
                                    container.importer.deleteAppFile(path); v
                                }
                            }
                        }
                    }
                }
                _state.update { it.copy(saving = false, savedId = id) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = "No se pudo guardar: ${e.message}") }
            }
        }
    }

    private fun queryName(uri: Uri): Pair<String?, Long?> {
        var name: String? = null
        var size: Long? = null
        runCatching {
            container.appContext.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) c.getString(ni)?.let { name = it }
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        }
        return name to size
    }
}
