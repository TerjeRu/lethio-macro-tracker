package com.lethio.macros.data.user

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.lethio.macros.SettingsManager
import com.lethio.macros.core.TimeProvider
import com.lethio.macros.data.food.CompoundLexicon
import com.lethio.macros.data.food.FoodDatabaseProvider
import com.lethio.macros.data.food.FoodRepositoryImpl
import com.lethio.macros.data.food.TableLanguages
import com.lethio.macros.domain.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Editing, deleting and restoring the user's own foods, on real Room with synthetic records. */
class MyFoodsPersistenceTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var time = Instant.parse("2026-12-30T12:00:00Z")
    private val clock =
        object : TimeProvider {
            override fun today() = LocalDate.of(2026, 12, 30)

            override fun now() = time

            override fun currentTime() = LocalTime.NOON
        }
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

    @After fun tearDown() = db.close()

    private suspend fun save(food: Food) =
        foods.getByRef(foods.saveCustomFood(food))!!.also { time = time.plusSeconds(60) }

    private fun stew(name: String = "Beef stew") =
        Food(
            ref = FoodRef.QuickAdd,
            name = name,
            brand = "Synthetic",
            barcode = "3017620422003",
            per100g = Macros(120.0, 9.0, 5.0, 8.0),
            servings = listOf(Serving("serving", 350.0, isDefault = true)),
        )

    private fun entry(food: Food) =
        LogEntry(
            id = LogEntry.NEW,
            date = clock.today(),
            meal = MealType.DINNER,
            foodRef = food.ref,
            foodName = food.name,
            brand = food.brand,
            quantity = Quantity.ofGrams(350.0),
            macros = food.per100g * 3.5,
            createdAt = time,
            updatedAt = time,
        )

    @Test
    fun anEditKeepsTheRowAndRenamesTheFavourite() = runBlocking<Unit> {
        val saved = save(stew())
        val id = saved.ref.id!!
        logs.toggleFavorite(entry(saved))
        val before = db.customFoodDao().getById(id)!!

        val edited = save(saved.copy(name = "Lamb stew"))

        assertThat(edited).isEqualTo(saved.copy(name = "Lamb stew"))
        assertThat(db.customFoodDao().getById(id)!!.createdAt).isEqualTo(before.createdAt)
        assertThat(logs.observeFavorites().first().single().foodName).isEqualTo("Lamb stew")
        assertThat(foods.observeMyFoods().first()).containsExactly(edited)
    }

    @Test
    fun deletingRemovesTheFavouriteAndUndoRestoresEverything() = runBlocking<Unit> {
        val saved = save(stew())
        val ref = saved.ref as FoodRef.Custom
        logs.toggleFavorite(entry(saved))
        logs.addEntry(entry(saved))
        val row = db.customFoodDao().getById(ref.id)
        val favourite = db.customFoodDao().favoriteFor(ref.id)
        val diary = logs.allEntries()
        assertThat(favourite).isNotNull()

        val deleted = foods.deleteCustomFood(ref)!!

        assertThat(foods.getByRef(ref)).isNull()
        assertThat(db.customFoodDao().servingsFor(ref.id)).isEmpty()
        assertThat(logs.observeFavorites().first()).isEmpty()
        assertThat(logs.recentFoods(10)).isEmpty()
        assertThat(logs.allEntries()).isEqualTo(diary)
        assertThat(foods.deleteCustomFood(ref)).isNull()

        time = time.plusSeconds(3600)
        foods.restoreCustomFood(deleted)

        assertThat(foods.getByRef(ref)).isEqualTo(saved)
        assertThat(db.customFoodDao().getById(ref.id)).isEqualTo(row)
        assertThat(db.customFoodDao().favoriteFor(ref.id)).isEqualTo(favourite)
        assertThat(logs.recentFoods(10).single().foodRef).isEqualTo(ref)
        assertThat(logs.allEntries()).isEqualTo(diary)
    }

    @Test
    fun aRenamedFoodIsInRecentOnceAndDeletedOnesTakeNoPlace() = runBlocking<Unit> {
        val soup = save(stew("Soup"))
        logs.addEntry(entry(soup))
        val old = save(stew("Stew"))
        logs.addEntry(entry(old))
        time = time.plusSeconds(60)
        val renamed = save(old.copy(name = "Beef stew"))
        assertThat(logs.recentFoods(10).map { it.foodName }).containsExactly("Beef stew", "Soup")
        assertThat(logs.allEntries().map { it.foodName }).containsExactly("Soup", "Stew")
        logs.addEntry(entry(renamed))

        assertThat(logs.recentFoods(10).map { it.foodName }).containsExactly("Beef stew", "Soup")

        foods.deleteCustomFood(old.ref as FoodRef.Custom)
        assertThat(logs.recentFoods(1).single().foodRef).isEqualTo(soup.ref)
    }

    @Test
    fun recentStillSeparatesQuickAddsByName() = runBlocking<Unit> {
        for (name in listOf("Lunch out", "Cake")) {
            logs.addEntry(entry(stew(name)).copy(foodRef = FoodRef.QuickAdd))
            time = time.plusSeconds(60)
        }

        assertThat(logs.recentFoods(10).map { it.foodName })
            .containsExactly("Cake", "Lunch out")
            .inOrder()
    }

    @Test
    fun onlyTypedFoodsAreListed() = runBlocking<Unit> {
        save(stew("Looked up").copy(provenance = DataSource.OPEN_FOOD_FACTS))
        save(stew("zucchini bake"))
        save(stew("Ærter"))
        save(stew("Beans"))

        assertThat(foods.observeMyFoods().first().map { it.name })
            .containsExactly("Ærter", "Beans", "zucchini bake")
            .inOrder()
    }
}
