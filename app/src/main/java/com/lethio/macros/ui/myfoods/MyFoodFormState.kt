package com.lethio.macros.ui.myfoods

import com.lethio.macros.domain.model.Food
import com.lethio.macros.domain.model.FoodRef
import com.lethio.macros.domain.model.Macros
import com.lethio.macros.domain.model.Serving
import com.lethio.macros.domain.nutrition.AtwaterCheck
import com.lethio.macros.domain.nutrition.NumericInput
import com.lethio.macros.domain.nutrition.NutritionPlausibility
import java.math.BigDecimal
import java.math.RoundingMode

enum class MyFoodField {
    SERVING_WEIGHT,
    CALORIES,
    PROTEIN,
    FAT,
    CARBS,
}

/** The numbers as typed, and what they are measured against. */
data class MyFoodValues(
    val perServing: Boolean = false,
    val servingWeight: String = "",
    val calories: String = "",
    val protein: String = "",
    val fat: String = "",
    val carbs: String = "",
)

data class MyFoodFormState(
    val name: String = "",
    val values: MyFoodValues = MyFoodValues(),
    /** The food being edited, or null for a new one. */
    val editing: Food? = null,
    private val filled: Filled? = null,
    val load: Load = Load.READY,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
) {
    enum class Load {
        LOADING,
        READY,
        MISSING,
    }

    /**
     * What an edit last filled in, with the exact numbers behind the rounded text. A field that
     * still matches is untouched. [grams] is null per 100 g.
     */
    data class Filled(val values: MyFoodValues, val per100g: Macros, val grams: Double?)

    private val storedWeight: String? = editing?.let { weightText(it.defaultServing?.grams) }

    /** Fields show rounded numbers, so an untouched weight resolves to its stored value. */
    private val weight: Double?
        get() =
            if (values.servingWeight == storedWeight)
                editing?.defaultServing?.grams
            else
                (NumericInput.parse(values.servingWeight) as? NumericInput.Field.Number)
                    ?.value
                    ?.takeIf { it > 0 }

    val invalidFields: Set<MyFoodField>
        get() = buildSet {
            if (values.servingWeight.isNotBlank() && weight == null) add(MyFoodField.SERVING_WEIGHT)
            if (NumericInput.isUnusable(values.calories)) add(MyFoodField.CALORIES)
            if (NumericInput.isUnusable(values.protein)) add(MyFoodField.PROTEIN)
            if (NumericInput.isUnusable(values.fat)) add(MyFoodField.FAT)
            if (NumericInput.isUnusable(values.carbs)) add(MyFoodField.CARBS)
        }

    /**
     * The composition to store. Null while a number is unusable, or while a serving has no weight
     * to convert by. A blank macro is 0.
     */
    val per100g: Macros?
        get() {
            if (invalidFields.isNotEmpty()) return null
            if (values.perServing && weight == null) return null
            return composition(weight).takeIf { it.isFinite() }
        }

    /** The numbers per 100 g, with servings of [grams]. Blank or unusable ones count as 0. */
    private fun composition(grams: Double?): Macros {
        val factor = if (values.perServing && grams != null) 100.0 / grams else 1.0
        val sameBasis =
            filled != null &&
                values.perServing == filled.values.perServing &&
                (!values.perServing || grams == filled.grams)
        fun resolve(text: MyFoodValues.() -> String, exact: Macros.() -> Double): Double =
            if (sameBasis && values.text() == filled?.values?.text()) filled!!.per100g.exact()
            else (NumericInput.valueOr(values.text(), 0.0) ?: 0.0) * factor
        return Macros(
            calories = resolve({ calories }, { calories }),
            proteinG = resolve({ protein }, { proteinG }),
            fatG = resolve({ fat }, { fatG }),
            carbsG = resolve({ carbs }, { carbsG }),
        )
    }

    val canSave: Boolean
        get() =
            load == Load.READY &&
                NutritionPlausibility.isNameUsable(name) &&
                values.calories.isNotBlank() &&
                per100g != null

    /** Advisory: usually kilojoules typed as kcal, or a wrong serving weight. */
    val tooHigh: Boolean
        get() = per100g?.let(NutritionPlausibility::isTooHigh) == true

    /** Advisory: real labels do disagree with their own macros. */
    val energyLooksInconsistent: Boolean
        get() {
            val m = per100g ?: return false
            val anyMacro = m.proteinG > 0 || m.fatG > 0 || m.carbsG > 0
            return values.calories.isNotBlank() && anyMacro && !AtwaterCheck.isConsistent(m)
        }

    /** What the macros imply, on the same basis as the numbers typed. */
    val suggestedCalories: Int
        get() {
            val predicted = per100g?.let(AtwaterCheck::predictedCalories) ?: 0.0
            return (if (values.perServing) predicted * (weight ?: 0.0) / 100.0 else predicted)
                .toInt()
        }

    /** An edit can only be shown per serving once there is a weight to convert by. */
    val canShowPerServing: Boolean
        get() = editing == null || values.perServing || weight != null

    /**
     * A new food keeps the numbers as typed and changes what they mean. An edit shows the same food
     * on the other basis. If its serving weight was cleared, the weight the numbers were filled in
     * for converts them.
     */
    fun withBasis(perServing: Boolean): MyFoodFormState {
        if (perServing == values.perServing) return this
        if (editing == null) return copy(values = values.copy(perServing = perServing))
        if (perServing && !canShowPerServing) return this
        val exact = composition(weight ?: filled?.grams)
        val next =
            filledWith(exact, weight.takeIf { perServing }, values.servingWeight) ?: return this
        fun keepUnusable(field: MyFoodValues.() -> String) =
            values.field().takeIf { it.isBlank() || NumericInput.isUnusable(it) }
                ?: next.values.field()
        return copy(
            values =
                next.values.copy(
                    calories = keepUnusable { calories },
                    protein = keepUnusable { protein },
                    fat = keepUnusable { fat },
                    carbs = keepUnusable { carbs },
                ),
            filled = next,
        )
    }

    /** The food to save, keeping what this form does not show. Null unless [canSave]. */
    fun toFood(): Food? {
        val macros = per100g?.takeIf { canSave } ?: return null
        val base = editing ?: Food(ref = FoodRef.QuickAdd, name = "", per100g = macros)
        return base.copy(
            name = name.trim(),
            per100g = macros,
            servings =
                if (editing != null && values.servingWeight == storedWeight)
                    editing.servings
                else listOfNotNull(weight?.let { Serving(SERVING_LABEL, it, isDefault = true) }),
        )
    }

    companion object {
        /** The stored token `PortionLabels` translates. */
        const val SERVING_LABEL = "serving"

        /** A food with a serving opens per serving, the way it was most likely entered. */
        fun of(food: Food): MyFoodFormState {
            val grams = food.defaultServing?.grams
            val filled = filledWith(food.per100g, grams, weightText(grams))
            return MyFoodFormState(
                name = food.name,
                values = filled?.values ?: MyFoodValues(),
                editing = food,
                filled = filled,
            )
        }

        /** The numbers for a serving of [grams], or per 100 g when null. Null if out of range. */
        private fun filledWith(per100g: Macros, grams: Double?, weightText: String): Filled? {
            val shown = if (grams == null) per100g else per100g.forGrams(grams)
            if (!shown.isFinite()) return null
            val values =
                MyFoodValues(
                    perServing = grams != null,
                    servingWeight = weightText,
                    calories = fieldText(shown.calories),
                    protein = fieldText(shown.proteinG),
                    fat = fieldText(shown.fatG),
                    carbs = fieldText(shown.carbsG),
                )
            return Filled(values, per100g, grams)
        }

        private fun Macros.isFinite() =
            listOf(calories, proteinG, fatG, carbsG).all(Double::isFinite)

        private fun weightText(grams: Double?) = grams?.let(::fieldText).orEmpty()

        private fun fieldText(value: Double): String =
            BigDecimal.valueOf(value)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
    }
}
