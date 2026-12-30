package com.lethio.macros.ui.myfoods

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lethio.macros.domain.model.FoodRef
import com.lethio.macros.domain.repository.FoodRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Creates or edits a food the user makes themselves. Local only: Open Food Facts contributions
 * belong to the scan form, which has a barcode to contribute.
 */
@HiltViewModel
class MyFoodFormViewModel
@Inject
constructor(savedStateHandle: SavedStateHandle, private val foodRepository: FoodRepository) :
    ViewModel() {

    private val foodId: Long? = savedStateHandle.get<String>(ARG_ID)?.toLongOrNull()

    private val _state =
        MutableStateFlow(
            MyFoodFormState(
                name = savedStateHandle.get<String>(ARG_NAME).orEmpty(),
                load =
                    if (foodId == null) MyFoodFormState.Load.READY
                    else MyFoodFormState.Load.LOADING,
            )
        )
    val state: StateFlow<MyFoodFormState> = _state.asStateFlow()

    val isEdit: Boolean = foodId != null

    init {
        if (foodId != null) {
            viewModelScope.launch {
                _state.value =
                    foodRepository.getByRef(FoodRef.Custom(foodId))?.let(MyFoodFormState::of)
                        ?: MyFoodFormState(load = MyFoodFormState.Load.MISSING)
            }
        }
    }

    fun onNameChanged(v: String) {
        _state.value = _state.value.copy(name = v)
    }

    fun onBasisChanged(perServing: Boolean) {
        _state.value = _state.value.withBasis(perServing)
    }

    fun onValuesChanged(v: MyFoodValues) {
        _state.value = _state.value.copy(values = v)
    }

    fun save(onSaved: (FoodRef) -> Unit) {
        val current = _state.value
        val food = current.toFood() ?: return
        if (current.saving) return
        _state.value = current.copy(saving = true, saveFailed = false)

        viewModelScope.launch {
            val ref =
                try {
                    foodRepository.saveCustomFood(food)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    _state.value = _state.value.copy(saving = false, saveFailed = true)
                    return@launch
                }
            // `saving` stays set: the screen is leaving, and a second tap must not save again.
            onSaved(ref)
        }
    }

    companion object {
        const val ARG_ID = "id"
        const val ARG_NAME = "name"
    }
}
