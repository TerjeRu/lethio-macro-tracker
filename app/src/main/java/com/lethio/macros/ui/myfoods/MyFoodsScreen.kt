package com.lethio.macros.ui.myfoods

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RiceBowl
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lethio.macros.R
import com.lethio.macros.domain.model.Food
import com.lethio.macros.domain.model.FoodRef
import com.lethio.macros.domain.model.MeasureUnit
import com.lethio.macros.ui.components.EmptyState
import com.lethio.macros.ui.util.EnergyFormat
import com.lethio.macros.ui.util.PortionLabels

/** The foods the user typed in: tap one to log it, or edit and delete it from its menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyFoodsScreen(
    onLog: (foodId: Long, foodKind: String) -> Unit,
    onAdd: () -> Unit,
    onEdit: (foodId: Long) -> Unit,
    viewModel: MyFoodsViewModel = hiltViewModel(),
) {
    val foods by viewModel.foods.collectAsStateWithLifecycle()
    val lastDeleted by viewModel.lastDeleted.collectAsStateWithLifecycle()
    val changeFailed by viewModel.changeFailed.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val undoLabel = stringResource(R.string.undo)
    val deletedMessage = stringResource(R.string.food_deleted)
    LaunchedEffect(lastDeleted) {
        if (lastDeleted != null) {
            val result =
                snackbarHostState.showSnackbar(message = deletedMessage, actionLabel = undoLabel)
            if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete()
            else viewModel.clearUndo()
        }
    }

    Scaffold(
        topBar = {
            // No back arrow: My foods is a bottom-nav tab.
            TopAppBar(
                title = { Text(stringResource(R.string.my_foods)) },
                actions = {
                    IconButton(onClick = onAdd) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = stringResource(R.string.add_a_food),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (changeFailed) {
                item(key = "failed") {
                    Text(
                        stringResource(R.string.entries_change_failed),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            if (foods?.isEmpty() == true) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EmptyState(
                            message = stringResource(R.string.my_foods_empty),
                            icon = Icons.Default.RiceBowl,
                        )
                        Button(onClick = onAdd) { Text(stringResource(R.string.add_a_food)) }
                    }
                }
            }
            items(foods.orEmpty(), key = { it.ref.id ?: 0L }) { food ->
                val ref = food.ref as? FoodRef.Custom ?: return@items
                MyFoodRow(
                    food = food,
                    onLog = { onLog(ref.id, ref.kind.value) },
                    onEdit = { onEdit(ref.id) },
                    onDelete = { viewModel.delete(ref) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun MyFoodRow(food: Food, onLog: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onLog),
    ) {
        Column(Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp)) {
            Text(food.name, style = MaterialTheme.typography.bodyLarge)
            if (!food.brand.isNullOrBlank()) {
                Text(
                    food.brand,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text =
                    EnergyFormat.format(food.per100g.calories) +
                        " " +
                        stringResource(R.string.per_100g) +
                        food.defaultServing
                            ?.let { MeasureUnit.Portion(it.label, it.grams) }
                            ?.let { ", ${PortionLabels.withGrams(it)}" }
                            .orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.more_options_for_cd, food.name),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.edit)) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_cd)) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}
