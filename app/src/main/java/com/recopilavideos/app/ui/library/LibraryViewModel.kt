package com.recopilavideos.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.data.db.CategoryWithSubcategories
import com.recopilavideos.app.data.db.HashtagWithCount
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.SortOrder
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.domain.VideoFilter
import com.recopilavideos.app.domain.VideoSearch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val loading: Boolean = true,
    val videos: List<VideoWithDetails> = emptyList(),
    val totalCount: Int = 0,
    val filter: VideoFilter = VideoFilter(),
    val gridView: Boolean = true,
    val categories: List<CategoryWithSubcategories> = emptyList(),
    val hashtags: List<HashtagWithCount> = emptyList(),
)

class LibraryViewModel(
    private val container: AppContainer,
    favoritesOnly: Boolean,
    initialHashtag: String?,
    initialCategoryId: Long?,
) : ViewModel() {
    private val repo = container.repository
    private val settings = container.settings
    private val fixedFavorites = favoritesOnly

    private val filter = MutableStateFlow(
        VideoFilter(
            favoritesOnly = favoritesOnly,
            hashtags = setOfNotNull(initialHashtag),
            categoryId = initialCategoryId,
            sort = settings.current.sort,
        )
    )

    val state: StateFlow<LibraryUiState> = combine(
        repo.observeVideos(), filter, settings.state, repo.observeCategories(), repo.observeHashtags()
    ) { videos, f, s, cats, tags ->
        val effective = f.copy(sort = s.sort)
        LibraryUiState(
            loading = false,
            videos = VideoSearch.apply(videos, effective),
            totalCount = if (fixedFavorites) videos.count { it.video.favorite } else videos.size,
            filter = effective,
            gridView = s.gridView,
            categories = cats,
            hashtags = tags,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState())

    fun setQuery(q: String) = filter.update { it.copy(query = q) }
    fun setCategory(id: Long?) = filter.update { it.copy(categoryId = id, subcategoryId = null) }
    fun setSubcategory(id: Long?) = filter.update { it.copy(subcategoryId = id) }
    fun togglePlatform(p: Platform) = filter.update { it.copy(platforms = it.platforms.toggle(p)) }
    fun toggleStatus(s: UploadStatus) = filter.update { it.copy(statuses = it.statuses.toggle(s)) }
    fun toggleHashtag(name: String) = filter.update { it.copy(hashtags = it.hashtags.toggle(name)) }
    fun setFavoritesOnly(on: Boolean) {
        if (!fixedFavorites) filter.update { it.copy(favoritesOnly = on) }
    }
    fun clearFilters() = filter.update {
        VideoFilter(query = it.query, favoritesOnly = fixedFavorites, sort = it.sort)
    }
    fun setSort(order: SortOrder) = settings.update { it.copy(sort = order) }
    fun setGrid(grid: Boolean) = settings.update { it.copy(gridView = grid) }

    fun toggleFavorite(item: VideoWithDetails) {
        viewModelScope.launch { repo.setFavorite(item.video.id, !item.video.favorite) }
    }

    private fun <T> Set<T>.toggle(v: T): Set<T> = if (v in this) this - v else this + v
}
