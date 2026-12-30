package com.lethio.macros.ui.myfoods

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lethio.macros.domain.model.Food
import com.lethio.macros.domain.model.FoodRef
import com.lethio.macros.domain.repository.DeletedFood
import com.lethio.macros.domain.repository.FoodRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MyFoodsViewModel @Inject constructor(private val foodRepository: FoodRepository) :
    ViewModel() {

    /** Null until the first read, so the empty-list message never flashes over a full list. */
    val foods: StateFlow<List<Food>?> =
        foodRepository
            .observeMyFoods()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _lastDeleted = MutableStateFlow<DeletedFood?>(null)
    val lastDeleted: StateFlow<DeletedFood?> = _lastDeleted.asStateFlow()

    private val _changeFailed = MutableStateFlow(false)
    val changeFailed: StateFlow<Boolean> = _changeFailed.asStateFlow()

    private var busy = false

    fun delete(ref: FoodRef.Custom) = change {
        foodRepository.deleteCustomFood(ref)?.let { _lastDeleted.value = it }
    }

    fun undoDelete() {
        val deleted = _lastDeleted.value ?: return
        change {
            foodRepository.restoreCustomFood(deleted)
            _lastDeleted.value = null
        }
    }

    fun clearUndo() {
        if (!busy) _lastDeleted.value = null
    }

    private fun change(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        _changeFailed.value = false
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _changeFailed.value = true
            } finally {
                busy = false
            }
        }
    }
}
