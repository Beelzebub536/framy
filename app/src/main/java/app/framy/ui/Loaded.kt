package app.framy.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.framy.canvas.CanvasException
import app.framy.canvas.Fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object Hidden : Load<Nothing>
    data object Failed : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
}

suspend fun <T> load(block: () -> T): Load<T> = withContext(Dispatchers.IO) {
    try { Load.Ok(block()) } catch (e: CanvasException) { if (e.fail is Fail.Hidden) Load.Hidden else Load.Failed } catch (e: Exception) { Load.Failed }
}

/**
 * Loads once when shown, then again on pull-down. Shows progress, "hidden", or a failure the user can pull to retry.
 * [content] must emit a scrollable list so the pull gesture reaches the refresh box.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Loaded(key: Any, fetch: () -> T, content: @Composable (T) -> Unit) {
    var state by remember(key) { mutableStateOf<Load<T>>(Load.Loading) }
    var refreshing by remember(key) { mutableStateOf(false) }
    var round by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, round) { state = load(fetch); refreshing = false }
    PullToRefreshBox(refreshing, onRefresh = { if (!refreshing) { refreshing = true; round++ } }, Modifier.fillMaxSize()) {
        when (val s = state) {
            Load.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            Load.Hidden -> LazyColumn(Modifier.fillMaxSize()) { item { EmptyState("Hidden for this course") } }
            Load.Failed -> LazyColumn(Modifier.fillMaxSize()) { item { EmptyState("Couldn't load. Pull to try again.") } }
            is Load.Ok -> content(s.value)
        }
    }
}
