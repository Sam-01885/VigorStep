package com.vigorstep

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vigorstep.data.DailyRecord
import com.vigorstep.data.VigorStepRepository
import com.vigorstep.data.WeatherApi
import com.vigorstep.tracking.VigorStepService
import com.vigorstep.ui.theme.VigorstepTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            startTrackingService()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestPermissionsAndStart()
        setContent {
            VigorstepTheme {
                VigorStepApp()
            }
        }
    }

    private fun requestPermissionsAndStart() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED
        ) {
            permissions.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        if (permissions.isEmpty()) startTrackingService()
        else permissionLauncher.launch(permissions.toTypedArray())
    }

    private fun startTrackingService() {
        val intent = Intent(this, VigorStepService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}

data class WeatherUiState(
    val temperature: String = "--",
    val feelsLike: String = "--",
    val loading: Boolean = true,
    val error: Boolean = false
)

class VigorStepViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = VigorStepRepository(application)
    private val api = Retrofit.Builder()
        .baseUrl("https://api.open-meteo.com/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(WeatherApi::class.java)

    private val _today = MutableStateFlow(repository.getRecord())
    val today: StateFlow<DailyRecord> = _today.asStateFlow()

    private val _history = MutableStateFlow(repository.getHistory())
    val history: StateFlow<List<DailyRecord>> = _history.asStateFlow()

    private val _weather = MutableStateFlow(WeatherUiState())
    val weather: StateFlow<WeatherUiState> = _weather.asStateFlow()

    private val _remindersEnabled = MutableStateFlow(repository.remindersEnabled())
    val remindersEnabled: StateFlow<Boolean> = _remindersEnabled.asStateFlow()

    private val _inactivityMinutes = MutableStateFlow(repository.inactivityMinutes())
    val inactivityMinutes: StateFlow<Int> = _inactivityMinutes.asStateFlow()

    private val _stepGoal = MutableStateFlow(repository.stepGoal())
    val stepGoal: StateFlow<Int> = _stepGoal.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                _today.value = repository.getRecord()
                _history.value = repository.getHistory()
                delay(1000)
            }
        }
        refreshWeather()
    }

    fun setReminders(enabled: Boolean) {
        repository.setRemindersEnabled(enabled)
        _remindersEnabled.value = enabled
    }

    fun setInactivityMinutes(minutes: Int) {
        repository.setInactivityMinutes(minutes)
        _inactivityMinutes.value = minutes
    }

    fun setStepGoal(goal: Int) {
        repository.setStepGoal(goal)
        _stepGoal.value = goal
    }

    fun refreshWeather() {
        viewModelScope.launch {
            _weather.value = _weather.value.copy(loading = true, error = false)
            try {
                val weather = api.getCurrentWeather()
                _weather.value = WeatherUiState(
                    temperature = "%.1f C".format(weather.current.temperature_2m),
                    feelsLike = "%.1f C".format(weather.current.apparent_temperature),
                    loading = false
                )
            } catch (exception: Exception) {
                _weather.value = WeatherUiState(loading = false, error = true)
            }
        }
    }
}

enum class AppDestination(val label: String, val icon: String) {
    TODAY("Today", "TODAY"),
    HISTORY("History", "HIST"),
    MOVE("Move", "MOVE"),
    SETTINGS("Settings", "SET")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VigorStepApp(viewModel: VigorStepViewModel = viewModel()) {
    var destination by remember { mutableStateOf(AppDestination.TODAY) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(title = { Text("VigorStep", fontWeight = FontWeight.Bold) })
        },
        bottomBar = {
            NavigationBar {
                AppDestination.entries.forEach { item ->
                    NavigationBarItem(
                        selected = destination == item,
                        onClick = { destination = item },
                        icon = { Text(item.icon, style = MaterialTheme.typography.labelSmall) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (destination) {
                AppDestination.TODAY -> TodayScreen(viewModel)
                AppDestination.HISTORY -> HistoryScreen(viewModel)
                AppDestination.MOVE -> MoveScreen(viewModel)
                AppDestination.SETTINGS -> SettingsScreen(viewModel)
            }
        }
    }
}

@Composable
private fun TodayScreen(viewModel: VigorStepViewModel) {
    val record by viewModel.today.collectAsState()
    val goal by viewModel.stepGoal.collectAsState()
    val weather by viewModel.weather.collectAsState()
    val progress = (record.steps.toFloat() / goal.toFloat()).coerceIn(0f, 1f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("Today's steps", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("${record.steps}", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                    Text("of $goal steps", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                MetricCard(
                    title = "Distance",
                    value = String.format(Locale.US, "%.1f km", record.steps * 0.000762),
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Active",
                    value = "${record.activeMinutes} min",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (weather.error) viewModel.refreshWeather()
                }
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Local weather", fontWeight = FontWeight.Bold)
                        Text(
                            if (weather.loading) "Loading..." else if (weather.error) "Retry" else weather.temperature,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (!weather.loading && !weather.error) {
                        Spacer(Modifier.height(4.dp))
                        Text("Feels like ${weather.feelsLike}")
                    }
                    if (weather.error) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Tap to retry",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HistoryScreen(viewModel: VigorStepViewModel) {
    val history by viewModel.history.collectAsState()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text("Step history", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
        }
        if (history.isEmpty()) {
            item { Text("No recorded days yet.") }
        } else {
            items(history) { record ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(formatDate(record.date), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text("${record.steps} steps  •  ${record.activeMinutes} active min")
                    }
                }
            }
        }
    }
}

@Composable
private fun MoveScreen(viewModel: VigorStepViewModel) {
    val enabled by viewModel.remindersEnabled.collectAsState()
    val inactivity by viewModel.inactivityMinutes.collectAsState()
    val record by viewModel.today.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("Movement status", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(if (enabled) "Monitoring activity" else "Monitoring paused", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(4.dp))
                    Text("A reminder is scheduled after $inactivity minutes of inactivity.")
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Quick move", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Stand up, stretch, and walk for 2 minutes.")
                    Spacer(Modifier.height(12.dp))
                    Text("${record.steps} steps recorded today")
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(viewModel: VigorStepViewModel) {
    val enabled by viewModel.remindersEnabled.collectAsState()
    val inactivity by viewModel.inactivityMinutes.collectAsState()
    val goal by viewModel.stepGoal.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Personal settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Move reminders")
                        Switch(checked = enabled, onCheckedChange = viewModel::setReminders)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Inactivity threshold: $inactivity minutes")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 45, 60, 90).forEach { minutes ->
                            androidx.compose.material3.Button(
                                onClick = { viewModel.setInactivityMinutes(minutes) }
                            ) { Text("$minutes") }
                        }
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Daily step goal: $goal")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5000, 8000, 10000).forEach { value ->
                            androidx.compose.material3.Button(
                                onClick = { viewModel.setStepGoal(value) }
                            ) { Text("$value") }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDate(date: String): String {
    return try {
        val localDate = LocalDate.parse(date)
        val day = localDate.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        "$day, ${localDate.dayOfMonth} ${localDate.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}"
    } catch (exception: Exception) {
        date
    }
}
