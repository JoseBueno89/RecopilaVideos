package com.recopilavideos.app.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.data.db.CategoryEntity
import com.recopilavideos.app.data.db.CategoryWithSubcategories
import com.recopilavideos.app.data.db.HashtagWithCount
import com.recopilavideos.app.data.db.SubcategoryEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategoriesState(
    val categories: List<CategoryWithSubcategories> = emptyList(),
    val videoCountByCategory: Map<Long, Int> = emptyMap(),
    val videoCountBySub: Map<Long, Int> = emptyMap(),
    val hashtags: List<HashtagWithCount> = emptyList(),
)

class CategoriesViewModel(container: AppContainer) : ViewModel() {
    private val repo = container.repository

    val state: StateFlow<CategoriesState> = combine(
        repo.observeCategories(), repo.observeVideos(), repo.observeHashtags()
    ) { cats, videos, tags ->
        CategoriesState(
            categories = cats,
            videoCountByCategory = videos.mapNotNull { it.video.categoryId }.groupingBy { it }.eachCount(),
            videoCountBySub = videos.mapNotNull { it.video.subcategoryId }.groupingBy { it }.eachCount(),
            hashtags = tags,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CategoriesState())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private fun handle(result: Result<*>, ok: String) {
        viewModelScope.launch {
            _messages.emit(result.fold({ ok }, { it.message ?: "No se pudo completar la operación." }))
        }
    }

    fun addCategory(name: String) = viewModelScope.launch { handle(repo.addCategory(name), "Categoría creada.") }
    fun renameCategory(c: CategoryEntity, name: String) = viewModelScope.launch { handle(repo.renameCategory(c, name), "Categoría actualizada.") }
    fun deleteCategory(c: CategoryEntity) = viewModelScope.launch {
        repo.deleteCategory(c.id); _messages.emit("Categoría «${c.name}» eliminada. Sus vídeos quedan sin categoría.")
    }
    fun setYoutubeCategory(c: CategoryEntity, id: String) = viewModelScope.launch {
        repo.setCategoryYoutubeId(c, id); _messages.emit("Categoría de YouTube actualizada.")
    }
    fun addSubcategory(categoryId: Long, name: String) = viewModelScope.launch { handle(repo.addSubcategory(categoryId, name), "Subcategoría creada.") }
    fun renameSubcategory(s: SubcategoryEntity, name: String) = viewModelScope.launch { handle(repo.renameSubcategory(s, name), "Subcategoría actualizada.") }
    fun deleteSubcategory(s: SubcategoryEntity) = viewModelScope.launch {
        repo.deleteSubcategory(s.id); _messages.emit("Subcategoría «${s.name}» eliminada.")
    }

    fun createHashtag(name: String) = viewModelScope.launch { handle(repo.createHashtag(name), "Hashtag creado.") }
    fun renameHashtag(id: Long, name: String) = viewModelScope.launch { handle(repo.renameHashtag(id, name), "Hashtag actualizado.") }
    fun deleteHashtag(h: HashtagWithCount) = viewModelScope.launch {
        repo.deleteHashtag(h.id); _messages.emit("Hashtag #${h.name} eliminado.")
    }
}

/** Categorías de vídeo de YouTube asignables (snippet.categoryId). */
val YOUTUBE_CATEGORIES = listOf(
    "26" to "Consejos y estilo (Howto & Style)",
    "27" to "Educación",
    "28" to "Ciencia y tecnología",
    "22" to "Gente y blogs",
    "24" to "Entretenimiento",
    "19" to "Viajes y eventos",
    "2" to "Motor",
    "15" to "Mascotas y animales",
    "17" to "Deportes",
    "10" to "Música",
)
