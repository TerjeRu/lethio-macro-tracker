package com.lethio.macros.ui.myfoods

import com.google.common.truth.Truth.assertThat
import com.lethio.macros.domain.model.Food
import com.lethio.macros.domain.model.FoodRef
import com.lethio.macros.domain.model.Macros
import com.lethio.macros.domain.model.Serving
import org.junit.Test

class MyFoodFormStateTest {

    private val stew =
        MyFoodFormState(
            name = "Beef stew",
            values =
                MyFoodValues(
                    perServing = true,
                    servingWeight = "350",
                    calories = "420",
                    protein = "32",
                    fat = "18",
                    carbs = "30",
                ),
        )

    private val savedStew = stew.toFood()!!.copy(ref = FoodRef.Custom(1))

    private fun MyFoodFormState.with(block: MyFoodValues.() -> MyFoodValues) =
        copy(values = values.block())

    @Test
    fun `values per serving are stored per 100 g with the serving as default`() {
        val food = stew.toFood()!!

        assertThat(food.per100g.calories).isWithin(1e-9).of(120.0)
        assertThat(food.per100g.proteinG).isWithin(1e-9).of(3200.0 / 350)
        assertThat(food.per100g.fatG).isWithin(1e-9).of(1800.0 / 350)
        assertThat(food.per100g.carbsG).isWithin(1e-9).of(3000.0 / 350)
        assertThat(food.servings).containsExactly(Serving("serving", 350.0, isDefault = true))
    }

    @Test
    fun `values per 100 g are stored as typed, with or without a serving weight`() {
        val per100 = stew.with { copy(perServing = false) }

        assertThat(per100.toFood()!!.per100g).isEqualTo(Macros(420.0, 32.0, 18.0, 30.0))
        assertThat(per100.toFood()!!.servings.single().grams).isEqualTo(350.0)
        val unweighed = per100.with { copy(servingWeight = "") }
        assertThat(unweighed.canSave).isTrue()
        assertThat(unweighed.toFood()!!.servings).isEmpty()
    }

    @Test
    fun `name and calories are required, and a serving needs a weight above zero`() {
        assertThat(stew.canSave).isTrue()
        assertThat(stew.copy(name = " ").canSave).isFalse()
        assertThat(stew.with { copy(calories = "") }.canSave).isFalse()
        assertThat(stew.with { copy(servingWeight = "") }.canSave).isFalse()
        for (perServing in listOf(true, false)) {
            for (weight in listOf("0", "-5", "abc")) {
                val s = stew.with { copy(perServing = perServing, servingWeight = weight) }
                assertThat(s.invalidFields).containsExactly(MyFoodField.SERVING_WEIGHT)
                assertThat(s.canSave).isFalse()
                assertThat(s.toFood()).isNull()
            }
        }
    }

    @Test
    fun `a blank macro is zero and an unusable one blocks saving`() {
        assertThat(stew.with { copy(fat = "") }.toFood()!!.per100g.fatG).isEqualTo(0.0)
        assertThat(stew.with { copy(fat = "-1") }.canSave).isFalse()
        assertThat(stew.with { copy(carbs = "NaN") }.canSave).isFalse()
    }

    @Test
    fun `a number too large to convert cannot be saved`() {
        val s = stew.with { copy(calories = "1e308", servingWeight = "0.001") }

        assertThat(s.canSave).isFalse()
    }

    @Test
    fun `a decimal comma is read as a decimal point`() {
        val s = stew.with { copy(perServing = false, protein = "9,1", servingWeight = "350,5") }

        assertThat(s.toFood()!!.per100g.proteinG).isEqualTo(9.1)
        assertThat(s.toFood()!!.servings.single().grams).isEqualTo(350.5)
    }

    @Test
    fun `impossible values per 100 g warn without blocking`() {
        assertThat(stew.tooHigh).isFalse()
        // 1757 kJ typed as kcal, and a 350 g serving weighed as 35 g.
        for (s in
            listOf(
                stew.with { copy(perServing = false, calories = "1757") },
                stew.with { copy(servingWeight = "35") },
                stew.with { copy(perServing = false, carbs = "101") },
            )) {
            assertThat(s.tooHigh).isTrue()
            assertThat(s.canSave).isTrue()
        }
    }

    @Test
    fun `an energy mismatch suggests calories for the amount typed`() {
        assertThat(stew.energyLooksInconsistent).isFalse()
        val s = stew.with { copy(calories = "1757", servingWeight = "500") }

        assertThat(s.energyLooksInconsistent).isTrue()
        // 32 * 4 + 18 * 9 + 30 * 4
        assertThat(s.suggestedCalories).isAnyOf(409, 410)
        // Nothing to compare with until calories are typed.
        assertThat(s.with { copy(calories = "") }.energyLooksInconsistent).isFalse()
    }

    private val stored =
        Food(
            ref = FoodRef.Custom(7),
            name = "Lentil soup",
            brand = "Nan",
            barcode = "3017620422003",
            per100g = Macros(74.123456, 4.567891, 1.234567, 9.876543),
            servings = listOf(Serving("serving", 333.333333, isDefault = true)),
        )

    @Test
    fun `saving an untouched edit changes nothing`() {
        assertThat(MyFoodFormState.of(stored).toFood()).isEqualTo(stored)
        val plain = stored.copy(servings = emptyList())
        assertThat(MyFoodFormState.of(plain).toFood()).isEqualTo(plain)
    }

    @Test
    fun `an edit changes only the number that was touched`() {
        val edited = MyFoodFormState.of(stored).with { copy(protein = "20") }.toFood()!!

        assertThat(edited.per100g.proteinG).isWithin(1e-6).of(2000 / 333.333333)
        assertThat(edited)
            .isEqualTo(
                stored.copy(per100g = stored.per100g.copy(proteinG = edited.per100g.proteinG))
            )
    }

    @Test
    fun `a food with a serving opens per serving and one without opens per 100 g`() {
        val opened = MyFoodFormState.of(stew.toFood()!!.copy(ref = FoodRef.Custom(1)))

        assertThat(opened.values).isEqualTo(stew.values)
        assertThat(MyFoodFormState.of(stored.copy(servings = emptyList())).values.perServing)
            .isFalse()
    }

    @Test
    fun `correcting the serving weight converts the same serving again`() {
        val opened = MyFoodFormState.of(stew.toFood()!!.copy(ref = FoodRef.Custom(1)))
        val food = opened.with { copy(servingWeight = "420") }.toFood()!!

        assertThat(food.per100g.calories).isWithin(1e-9).of(100.0)
        assertThat(food.servings.single().grams).isEqualTo(420.0)
    }

    @Test
    fun `switching the basis of an untouched edit keeps the food and shows its numbers`() {
        val opened = MyFoodFormState.of(stored)
        val per100 = opened.withBasis(false)

        assertThat(per100.values.perServing).isFalse()
        assertThat(per100.values.calories)
            .isEqualTo(
                MyFoodFormState.of(stored.copy(servings = emptyList())).values.calories
            )
        assertThat(per100.toFood()).isEqualTo(stored)
        assertThat(per100.withBasis(true)).isEqualTo(opened)
        assertThat(per100.withBasis(true).toFood()).isEqualTo(stored)
    }

    @Test
    fun `switching the basis of a new food keeps the typed numbers`() {
        assertThat(stew.withBasis(false).values).isEqualTo(stew.values.copy(perServing = false))
    }

    @Test
    fun `switching the basis of an edit converts typed numbers too`() {
        val typed = MyFoodFormState.of(savedStew).with { copy(calories = "490", protein = "") }
        val per100 = typed.withBasis(false)

        assertThat(per100.values.calories).isEqualTo("140")
        assertThat(per100.values.protein).isEmpty()
        assertThat(per100.toFood()).isEqualTo(typed.toFood())
        assertThat(per100.withBasis(true).toFood()).isEqualTo(typed.toFood())
    }

    @Test
    fun `a corrected weight survives switching the basis`() {
        val corrected = MyFoodFormState.of(savedStew).with { copy(servingWeight = "400") }

        assertThat(corrected.withBasis(true)).isEqualTo(corrected)
        assertThat(corrected.withBasis(false).values.calories).isEqualTo("105")
        assertThat(corrected.withBasis(false).toFood()).isEqualTo(corrected.toFood())
    }

    @Test
    fun `per 100 g, a new serving weight leaves the values alone`() {
        val edited =
            MyFoodFormState.of(savedStew).withBasis(false).with { copy(servingWeight = "420") }

        assertThat(edited.toFood()!!.per100g).isEqualTo(savedStew.per100g)
        assertThat(edited.toFood()!!.servings.single().grams).isEqualTo(420.0)
        assertThat(edited.withBasis(true).values.calories).isEqualTo("504")
        assertThat(edited.withBasis(true).toFood()!!.per100g).isEqualTo(savedStew.per100g)
    }

    @Test
    fun `a serving can be added to a food without one`() {
        val plain = savedStew.copy(servings = emptyList())
        val opened = MyFoodFormState.of(plain)

        assertThat(opened.canShowPerServing).isFalse()
        assertThat(opened.withBasis(true)).isEqualTo(opened)
        val weighed = opened.with { copy(servingWeight = "350") }.withBasis(true)
        assertThat(weighed.values.calories).isEqualTo("420")
        assertThat(weighed.toFood()!!.per100g).isEqualTo(plain.per100g)
        assertThat(weighed.toFood()!!.servings.single().grams).isEqualTo(350.0)
    }

    @Test
    fun `a serving can be removed by clearing its weight and switching to per 100 g`() {
        for (weight in listOf("", "0", "abc")) {
            val cleared = MyFoodFormState.of(savedStew).with { copy(servingWeight = weight) }
            assertThat(cleared.canSave).isFalse()
            val per100 = cleared.withBasis(false)
            assertThat(per100.values.calories).isEqualTo("120")
            assertThat(per100.with { copy(servingWeight = "") }.toFood())
                .isEqualTo(savedStew.copy(servings = emptyList()))
        }
    }

    @Test
    fun `a weight too small to convert by leaves the form as it is`() {
        val tiny = MyFoodFormState.of(savedStew).with { copy(servingWeight = "1e-320") }

        assertThat(tiny.withBasis(false)).isEqualTo(tiny)
    }
}
