package com.lethio.macros.ui.myfoods

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.lethio.macros.R
import com.lethio.macros.SettingsManager
import com.lethio.macros.core.CurrentDiaryDate
import com.lethio.macros.core.TimeProvider
import com.lethio.macros.data.food.*
import com.lethio.macros.data.user.LogRepositoryImpl
import com.lethio.macros.data.user.UserDatabase
import com.lethio.macros.domain.model.*
import com.lethio.macros.ui.log.LogEntryScreen
import com.lethio.macros.ui.log.LogEntryViewModel
import com.lethio.macros.ui.theme.LethioTheme
import java.time.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The real screens, ViewModels and Room together, with synthetic foods. */
class MyFoodsFlowTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val clock =
        object : TimeProvider {
            override fun today() = LocalDate.of(2026, 12, 30)

            override fun now() = Instant.parse("2026-12-30T12:00:00Z")

            override fun currentTime() = LocalTime.NOON
        }
    private val store = ViewModelStore()
    private lateinit var db: UserDatabase
    private lateinit var foods: FoodRepositoryImpl
    private lateinit var logs: LogRepositoryImpl

    @Before
    fun setUp() {
        db =
            Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
                .setDriver(BundledSQLiteDriver())
                .build()
        val provider = FoodDatabaseProvider(context)
        foods =
            FoodRepositoryImpl(
                provider,
                CompoundLexicon(context),
                TableLanguages(provider),
                db.customFoodDao(),
                clock,
                SettingsManager(context),
            )
        logs = LogRepositoryImpl(db.dailyLogDao(), db.favoriteDao(), clock)
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { store.clear() }
        db.close()
    }

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun type(label: Int, value: String) =
        compose
            .onNode(hasSetTextAction() and hasText(text(label)))
            .performScrollTo()
            .performTextInput(value)

    @Test
    fun aFoodEnteredPerServingCanBeLoggedByHalfAServing() = runBlocking {
        var ref by mutableStateOf<FoodRef?>(null)
        var logged by mutableStateOf(false)
        val form = compose.runOnUiThread { MyFoodFormViewModel(SavedStateHandle(), foods) }
        store.put("form", form)
        compose.setContent {
            LethioTheme {
                val id = ref?.id
                if (id == null) {
                    MyFoodFormScreen({ ref = it }, {}, form)
                } else {
                    val vm =
                        androidx.compose.runtime.remember {
                            LogEntryViewModel(
                                    SavedStateHandle(
                                        mapOf("foodId" to id, "foodSource" to "custom")
                                    ),
                                    foods,
                                    logs,
                                    clock,
                                    CurrentDiaryDate(clock),
                                )
                                .also { store.put("log", it) }
                        }
                    LogEntryScreen({ logged = true }, {}, vm)
                }
            }
        }

        val save = compose.onNode(hasText(text(R.string.save)) and hasClickAction())
        save.assertIsNotEnabled()
        type(R.string.food_name_label, "Synthetic stew")
        compose.onNodeWithText(text(R.string.per_serving)).performClick()
        type(R.string.calories_kcal, "420")
        save.assertIsNotEnabled()
        type(R.string.serving_weight_g, "350")
        type(R.string.protein_g, "32")
        type(R.string.fat_g, "18")
        type(R.string.carbs_g, "30")
        compose.onNodeWithText("120 kcal", substring = true).assertExists()
        save.performScrollTo().assertIsEnabled().performClick()

        compose.waitUntil(5_000) { ref != null }
        val serving = text(R.string.portion_serving)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("$serving · 350", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("0.5")
        compose
            .onNode(hasText(text(R.string.log_food)) and hasClickAction())
            .performScrollTo()
            .performClick()
        compose.waitUntil(5_000) { logged }

        val entry = logs.allEntries().single()
        assertThat(entry.foodRef).isEqualTo(ref)
        assertThat(entry.quantity.amount).isEqualTo(0.5)
        assertThat(entry.quantity.grams).isEqualTo(175.0)
        assertThat(entry.macros.calories).isWithin(1e-9).of(210.0)
        assertThat(entry.macros.proteinG).isWithin(1e-9).of(16.0)
        assertThat(entry.macros.fatG).isWithin(1e-9).of(9.0)
        assertThat(entry.macros.carbsG).isWithin(1e-9).of(15.0)
    }

    @Test
    fun switchingTheBasisOfAnEditConvertsItsNumbers() = runBlocking {
        val ref =
            foods.saveCustomFood(
                Food(FoodRef.QuickAdd, "Synthetic pie", per100g = Macros(140.0, 8.0, 5.0, 12.0))
            )
        val form =
            compose.runOnUiThread {
                MyFoodFormViewModel(SavedStateHandle(mapOf("id" to ref.id.toString())), foods)
            }
        store.put("form", form)
        var saved by mutableStateOf(false)
        compose.setContent { LethioTheme { MyFoodFormScreen({ saved = true }, {}, form) } }
        val perServing = compose.onNodeWithText(text(R.string.per_serving))
        compose.waitUntil(5_000) { form.state.value.editing != null }

        perServing.assertIsNotEnabled()
        type(R.string.serving_weight_g, "350")
        perServing.performScrollTo().assertIsEnabled().performClick()
        compose.onNode(hasSetTextAction() and hasText("490")).assertExists()
        compose.onNodeWithText(text(R.string.per_100g_header)).performClick()
        compose.onNode(hasSetTextAction() and hasText("140")).assertExists()
        compose
            .onNode(hasText(text(R.string.save)) and hasClickAction())
            .performScrollTo()
            .performClick()
        compose.waitUntil(5_000) { saved }

        val food = foods.observeMyFoods().first().single()
        assertThat(food.per100g).isEqualTo(Macros(140.0, 8.0, 5.0, 12.0))
        assertThat(food.servings.single().grams).isEqualTo(350.0)
    }

    @Test
    fun theListLogsDeletesAndUndoes() = runBlocking {
        val ref =
            foods.saveCustomFood(
                Food(FoodRef.QuickAdd, "Synthetic soup", per100g = Macros(75.0, 4.5, 1.8, 10.0))
            )
        val vm = compose.runOnUiThread { MyFoodsViewModel(foods) }
        store.put("list", vm)
        var opened: Pair<Long, String>? = null
        compose.setContent {
            LethioTheme { MyFoodsScreen({ id, kind -> opened = id to kind }, {}, {}, vm) }
        }
        compose.waitUntil(5_000) { vm.foods.value?.size == 1 }

        compose.onNodeWithText("Synthetic soup").performClick()
        assertThat(opened).isEqualTo(ref.id to "custom")

        compose
            .onNodeWithContentDescription(text(R.string.more_options_for_cd, "Synthetic soup"))
            .performClick()
        compose.onNodeWithText(text(R.string.delete_cd)).performClick()
        compose.waitUntil(5_000) { vm.foods.value?.isEmpty() == true }
        compose.onNodeWithText(text(R.string.my_foods_empty)).assertExists()

        compose.onNodeWithText(text(R.string.undo)).performClick()
        compose.waitUntil(5_000) { vm.foods.value?.size == 1 }
        assertThat(foods.observeMyFoods().first().single().ref).isEqualTo(ref)
    }
}
