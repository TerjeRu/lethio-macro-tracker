package com.lethio.macros.ui.myfoods

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.lethio.macros.domain.model.Food
import com.lethio.macros.domain.model.FoodRef
import com.lethio.macros.domain.model.Macros
import com.lethio.macros.domain.repository.ActiveDatabase
import com.lethio.macros.domain.repository.DeletedFood
import com.lethio.macros.domain.repository.FoodRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MyFoodFormViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeFoodRepository()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun form(vararg args: Pair<String, String>) =
        MyFoodFormViewModel(SavedStateHandle(mapOf(*args)), repository)

    @Test
    fun `two taps on Save save one food`() =
        runTest(dispatcher) {
            val vm = form("name" to "fish pie")
            vm.onValuesChanged(MyFoodValues(calories = "150"))
            var left = 0

            vm.save { left++ }
            vm.save { left++ }
            runCurrent()
            vm.save { left++ }
            runCurrent()

            assertThat(repository.saved.map { it.name }).containsExactly("fish pie")
            assertThat(left).isEqualTo(1)
        }

    @Test
    fun `a failed save keeps the form and can be tried again`() =
        runTest(dispatcher) {
            val vm = form("name" to "fish pie")
            vm.onValuesChanged(MyFoodValues(calories = "150"))
            repository.failing = true
            var left = false

            vm.save { left = true }
            runCurrent()

            assertThat(vm.state.value.saveFailed).isTrue()
            assertThat(vm.state.value.values.calories).isEqualTo("150")
            assertThat(left).isFalse()

            repository.failing = false
            vm.save { left = true }
            runCurrent()

            assertThat(left).isTrue()
        }

    @Test
    fun `an edit saves the same food with its hidden fields`() =
        runTest(dispatcher) {
            val stored =
                Food(
                    ref = FoodRef.Custom(7),
                    name = "Stew",
                    brand = "Nan",
                    barcode = "3017620422003",
                    per100g = Macros(120.0, 9.0, 5.0, 8.0),
                )
            repository.stored = stored
            val vm = form("id" to "7")
            runCurrent()

            vm.onNameChanged("Beef stew")
            vm.save {}
            runCurrent()

            assertThat(repository.saved).containsExactly(stored.copy(name = "Beef stew"))
        }

    @Test
    fun `editing a food that is gone says so and cannot save`() =
        runTest(dispatcher) {
            val vm = form("id" to "7")
            runCurrent()

            assertThat(vm.state.value.load).isEqualTo(MyFoodFormState.Load.MISSING)
            assertThat(vm.state.value.canSave).isFalse()
        }

    private class FakeFoodRepository : FoodRepository {
        val saved = mutableListOf<Food>()
        var failing = false
        var stored: Food? = null

        override suspend fun saveCustomFood(food: Food): FoodRef {
            if (failing) error("disk full")
            saved += food
            return FoodRef.Custom(1)
        }

        override suspend fun getByRef(ref: FoodRef): Food? = stored?.takeIf { it.ref == ref }

        override suspend fun search(query: String, limit: Int): List<Food> = error("not used")

        override suspend fun findByBarcode(barcode: String): Food? = error("not used")

        override fun observeMyFoods(): Flow<List<Food>> = error("not used")

        override suspend fun deleteCustomFood(ref: FoodRef.Custom) = error("not used")

        override suspend fun restoreCustomFood(deleted: DeletedFood) = error("not used")

        override suspend fun activeDatabase(): ActiveDatabase? = null
    }
}
