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
) {
    val canAttachFile: Boolean get() = existing?.youtubeVideoId == null
    val canSave: Boolean
        get() = !saving && !analyzing && (link != null || pickedFile != null || existing != null) &&
            (title.isNotBlank() || pickedFile != null)
}

class AddEditViewModel(
    private val container: AppContainer,
    editId: Long?,
    initialUrl: String?,
    initialFileUri: Uri?,
) : ViewModel() {
    private val repo = container.repository
    private val _state = MutableStateFlow(AddEditUiState(editingId = editId))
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
                    platform = it.platform ?: Platform.LOCAL,
                    // Si no se conoce el nombre, el título se tomará del archivo al importarlo.
                    title = if (it.title.isBlank()) VideoImporter.readableName(name) ?: it.title else it.title,
                    downloadDirect = false,
                )
            }
        }
    }

    fun clearPickedFile() = _state.update { it.copy(pickedFile = null) }

    fun onThumbnailPicked(uri: Uri) {
        viewModelScope.launch {
            try {
                val path = container.importer.saveThumbnailFromUri(uri)
                val previous = _state.value.localThumbnailPath
                // Solo se borra la miniatura anterior si no pertenece aún al vídeo guardado.
                if (previous != null && previous != _state.value.existing?.localThumbnailPath) {
                    container.importer.deleteAppFile(previous)
                }
                _state.update { it.copy(localThumbnailPath = path, customThumbnail = true) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "No se pudo usar la imagen.") }
            }
        }
    }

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
                    acquisitionNote = if (s.pickedFile == null && !(s.downloadDirect && s.acquisition?.downloadable == true))
                        s.acquisition?.message else null,
                )
                val id = repo.saveVideo(draft)
                when {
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
