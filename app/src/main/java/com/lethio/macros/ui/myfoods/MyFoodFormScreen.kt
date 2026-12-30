package com.lethio.macros.ui.myfoods

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lethio.macros.R
import com.lethio.macros.domain.model.FoodRef
import com.lethio.macros.domain.model.Macros
import com.lethio.macros.ui.util.EnergyFormat
import com.lethio.macros.ui.util.nutritionNumber
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MyFoodFormScreen(
    onSaved: (FoodRef) -> Unit,
    onNavigateBack: () -> Unit,
    viewModel: MyFoodFormViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val values = state.values
    val focusManager = LocalFocusManager.current
    val imeActions = KeyboardActions(onDone = { focusManager.clearFocus() })

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (viewModel.isEdit) R.string.edit_food else R.string.add_a_food
                        )
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
            )
        }
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
        ) {
            if (state.load == MyFoodFormState.Load.LOADING) return@Column
            if (state.load == MyFoodFormState.Load.MISSING) {
                Text(
                    stringResource(R.string.food_unavailable),
                    style = MaterialTheme.typography.titleMedium,
                )
                return@Column
            }

            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onNameChanged,
                label = { Text(stringResource(R.string.food_name_label)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.values_are),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.semantics { heading() },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !values.perServing,
                    onClick = { viewModel.onBasisChanged(perServing = false) },
                    label = { Text(stringResource(R.string.per_100g_header)) },
                )
                FilterChip(
                    selected = values.perServing,
                    enabled = state.canShowPerServing,
                    onClick = { viewModel.onBasisChanged(perServing = true) },
                    label = { Text(stringResource(R.string.per_serving)) },
                )
            }

            Spacer(Modifier.height(8.dp))
            NumberField(
                value = values.servingWeight,
                onValueChange = { viewModel.onValuesChanged(values.copy(servingWeight = it)) },
                label = R.string.serving_weight_g,
                invalid = MyFoodField.SERVING_WEIGHT in state.invalidFields,
                error = R.string.enter_weight_above_zero,
                actions = imeActions,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))
            NumberField(
                value = values.calories,
                onValueChange = { viewModel.onValuesChanged(values.copy(calories = it)) },
                label = R.string.calories_kcal,
                invalid = MyFoodField.CALORIES in state.invalidFields,
                actions = imeActions,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))
            val macroFields: @Composable (Modifier) -> Unit = { field ->
                NumberField(
                    value = values.protein,
                    onValueChange = { viewModel.onValuesChanged(values.copy(protein = it)) },
                    label = R.string.protein_g,
                    invalid = MyFoodField.PROTEIN in state.invalidFields,
                    actions = imeActions,
                    modifier = field,
                )
                NumberField(
                    value = values.fat,
                    onValueChange = { viewModel.onValuesChanged(values.copy(fat = it)) },
                    label = R.string.fat_g,
                    invalid = MyFoodField.FAT in state.invalidFields,
                    actions = imeActions,
                    modifier = field,
                )
                NumberField(
                    value = values.carbs,
                    onValueChange = { viewModel.onValuesChanged(values.copy(carbs = it)) },
                    label = R.string.carbs_g,
                    invalid = MyFoodField.CARBS in state.invalidFields,
                    actions = imeActions,
                    imeAction = ImeAction.Done,
                    modifier = field,
                )
            }
            val labels = listOf(R.string.protein_g, R.string.fat_g, R.string.carbs_g)
            val labelWidth = widestLabel(labels.map { stringResource(it) })
            BoxWithConstraints {
                val columnWidth = (maxWidth - 16.dp) / 3 - 32.dp
                if (labelWidth > columnWidth) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        macroFields(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        macroFields(Modifier.weight(1f))
                    }
                }
            }

            val per100g = state.per100g
            if (values.perServing && values.calories.isNotBlank() && per100g != null) {
                Spacer(Modifier.height(12.dp))
                Per100gLine(per100g)
            }

            if (state.tooHigh) {
                Notice(stringResource(R.string.values_too_high), MaterialTheme.colorScheme.tertiary)
            }
            if (state.energyLooksInconsistent) {
                Notice(
                    stringResource(R.string.energy_does_not_match_macros, state.suggestedCalories),
                    MaterialTheme.colorScheme.tertiary,
                )
            }
            if (state.saveFailed) {
                Notice(stringResource(R.string.diary_edit_failed), MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { viewModel.save(onSaved) },
                modifier = Modifier.fillMaxWidth(),
                enabled = state.canSave && !state.saving,
            ) {
                Text(stringResource(R.string.save))
            }
        }
    }
}

@Composable
private fun Per100gLine(per100g: Macros) {
    val energy = EnergyFormat.format(per100g.calories)
    val locale = LocalConfiguration.current.locales[0]
    fun grams(value: Double) = nutritionNumber(value, 1, locale)
    val spoken =
        stringResource(
            R.string.per_100g_value,
            energy +
                ", " +
                stringResource(
                    R.string.macro_breakdown_cd,
                    per100g.proteinG.roundToInt(),
                    per100g.fatG.roundToInt(),
                    per100g.carbsG.roundToInt(),
                ),
        )
    Text(
        stringResource(
            R.string.per_100g_value,
            "$energy · P${grams(per100g.proteinG)}g F${grams(per100g.fatG)}g " +
                "C${grams(per100g.carbsG)}g",
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { contentDescription = spoken },
    )
}

@Composable
private fun Notice(text: String, color: Color) {
    Spacer(Modifier.height(12.dp))
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: Int,
    invalid: Boolean,
    actions: KeyboardActions,
    modifier: Modifier = Modifier,
    error: Int = R.string.value_must_be_zero_or_more,
    imeAction: ImeAction = ImeAction.Next,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        keyboardOptions =
            KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        keyboardActions = actions,
        modifier = modifier,
        singleLine = true,
        isError = invalid,
        supportingText =
            if (invalid) {
                { Text(stringResource(error)) }
            } else {
                null
            },
    )
}

@Composable
private fun widestLabel(labels: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyLarge
    val widest = labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
    return with(LocalDensity.current) { widest.toDp() }
}
