package com.yt8492.doujinshimanager.ui.circledetail

import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.CircleId
import com.yt8492.doujinshimanager.ui.lib.DoujinshiLoadError

data class CircleRenameConfirmation(
    val oldName: String,
    val newName: String,
    val bookCount: Long,
)

data class CircleDetailUiState(
    val bindingModel: CircleDetailBindingModel,
    val loadingMore: Boolean,
    val refreshing: Boolean = false,
    val loadError: DoujinshiLoadError? = null,
    val hasLoaded: Boolean = false,
    val saving: Boolean = false,
    val saveError: Boolean = false,
    val checkingRename: Boolean = false,
    val countError: Boolean = false,
    val renameConfirmation: CircleRenameConfirmation? = null,
) {
    val busy: Boolean
        get() = checkingRename || saving || renameConfirmation != null

    val canEdit: Boolean
        get() = hasLoaded && !busy

    val canInputName: Boolean
        get() = canEdit && bindingModel.isEditMode

    val canSave: Boolean
        get() = canInputName && bindingModel.inputCircleName.isNotBlank()

    val canLoadMore: Boolean
        get() = bindingModel.hasNextPage && !refreshing && !loadingMore && !busy && loadError == null

    companion object {
        fun init(
            id: CircleId,
        ): CircleDetailUiState {
            return CircleDetailUiState(
                bindingModel = CircleDetailBindingModel(
                    circle = Circle(
                        id = id,
                        name = "",
                    ),
                    inputCircleName = "",
                    list = listOf(),
                    page = 0,
                    hasNextPage = false,
                    isEditMode = false,
                ),
                loadingMore = false,
            )
        }
    }
}
