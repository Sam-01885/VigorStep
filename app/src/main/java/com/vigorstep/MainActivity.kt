package com.vigorstep

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Patterns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vigorstep.data.DailyRecord
import com.vigorstep.data.UserProfile
import com.vigorstep.data.VigorStepRepository
import com.vigorstep.data.WeatherApi
import com.vigorstep.tracking.VigorStepService
import com.vigorstep.ui.theme.ForestGreen
import com.vigorstep.ui.theme.MintGreen
import com.vigorstep.ui.theme.VigorstepTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.LocalDate
import java.time.LocalTime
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            VigorStepRepository(this).setActiveStepSensor("Activity recognition permission required")
            return
        }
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

    private val _profile = MutableStateFlow(repository.userProfile())
    val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    private val _activeStepSensor = MutableStateFlow(repository.activeStepSensor())
    val activeStepSensor: StateFlow<String> = _activeStepSensor.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                _today.value = repository.getRecord()
                _history.value = repository.getHistory()
                _activeStepSensor.value = repository.activeStepSensor()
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

    fun saveProfile(fullName: String, email: String) {
        val profile = UserProfile(fullName.trim(), email.trim())
        repository.saveUserProfile(profile)
        _profile.value = profile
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

enum class AppDestination(val label: String) {
    TODAY("Today"),
    ACTIVITY("Activity"),
    SETTINGS("Settings")
}

@Composable
fun VigorStepApp(viewModel: VigorStepViewModel = viewModel()) {
    var selectedDestination by rememberSaveable { mutableStateOf(AppDestination.TODAY) }
    var editingProfile by rememberSaveable { mutableStateOf(false) }
    val profile by viewModel.profile.collectAsState()

    if (profile == null || editingProfile) {
        RegistrationScreen(
            existingProfile = profile,
            onSave = { name, email ->
                viewModel.saveProfile(name, email)
                editingProfile = false
            },
            onCancel = { editingProfile = false }
        )
        return
    }
    val savedProfile = profile ?: return

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                windowInsets = NavigationBarDefaults.windowInsets
            ) {
                AppDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = selectedDestination == destination,
                        onClick = { selectedDestination = destination },
                        icon = { NavigationGlyph(destination, selectedDestination == destination) },
                        label = { Text(destination.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
        ) {
            Image(
                painter = painterResource(R.drawable.app),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(.18f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = .86f))
            )
            when (selectedDestination) {
                AppDestination.TODAY -> TodayScreen(viewModel)
                AppDestination.ACTIVITY -> ActivityScreen(viewModel)
                AppDestination.SETTINGS -> SettingsScreen(
                    viewModel = viewModel,
                    profile = savedProfile,
                    onEditProfile = { editingProfile = true }
                )
            }
        }
    }
}

@Composable
private fun NavigationGlyph(destination: AppDestination, selected: Boolean) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        modifier = Modifier
            .size(24.dp)
            .semantics { contentDescription = destination.label }
    ) {
        val stroke = 2.dp.toPx()
        when (destination) {
            AppDestination.TODAY -> {
                drawLine(color, Offset(size.width * .14f, size.height * .46f), Offset(size.width * .5f, size.height * .16f), stroke, StrokeCap.Round)
                drawLine(color, Offset(size.width * .5f, size.height * .16f), Offset(size.width * .86f, size.height * .46f), stroke, StrokeCap.Round)
                drawLine(color, Offset(size.width * .25f, size.height * .43f), Offset(size.width * .25f, size.height * .84f), stroke, StrokeCap.Round)
                drawLine(color, Offset(size.width * .75f, size.height * .43f), Offset(size.width * .75f, size.height * .84f), stroke, StrokeCap.Round)
                drawLine(color, Offset(size.width * .25f, size.height * .84f), Offset(size.width * .75f, size.height * .84f), stroke, StrokeCap.Round)
            }
            AppDestination.ACTIVITY -> {
                drawLine(color, Offset(size.width * .2f, size.height * .82f), Offset(size.width * .2f, size.height * .58f), stroke, StrokeCap.Round)
                drawLine(color, Offset(size.width * .5f, size.height * .82f), Offset(size.width * .5f, size.height * .3f), stroke, StrokeCap.Round)
                drawLine(color, Offset(size.width * .8f, size.height * .82f), Offset(size.width * .8f, size.height * .13f), stroke, StrokeCap.Round)
            }
            AppDestination.SETTINGS -> {
                drawCircle(color, size.minDimension * .25f, style = Stroke(stroke))
                repeat(4) { index ->
                    rotate(index * 45f, pivot = Offset(size.width / 2f, size.height / 2f)) {
                        drawLine(
                            color,
                            Offset(size.width / 2f, size.height * .08f),
                            Offset(size.width / 2f, size.height * .22f),
                            stroke,
                            StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RegistrationScreen(
    existingProfile: UserProfile?,
    onSave: (String, String) -> Unit,
    onCancel: () -> Unit
) {
    var fullName by rememberSaveable(existingProfile?.fullName) {
        mutableStateOf(existingProfile?.fullName.orEmpty())
    }
    var email by rememberSaveable(existingProfile?.email) {
        mutableStateOf(existingProfile?.email.orEmpty())
    }
    val validEmail = Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(bottomStart = 30.dp, bottomEnd = 30.dp))
        ) {
            Image(
                painter = painterResource(R.drawable.front),
                contentDescription = "People enjoying outdoor exercise",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0x22000000), Color(0xDD102F25))
                        )
                    )
            )
            Image(
                painter = painterResource(R.drawable.label),
                contentDescription = "VigorStep logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(18.dp)
                    .size(54.dp)
                    .clip(CircleShape)
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(22.dp)
            ) {
                Text(
                    "YOUR EVERYDAY WELLNESS",
                    color = Color.White.copy(alpha = .8f),
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    if (existingProfile == null) "Start with a few steps." else "Your VigorStep profile.",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                if (existingProfile == null) "Create your profile" else "Update your details",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Your profile is saved privately on this phone.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Full name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next
                )
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Email address") },
                singleLine = true,
                isError = email.isNotBlank() && !validEmail,
                supportingText = {
                    if (email.isNotBlank() && !validEmail) Text("Enter a valid email address.")
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done
                )
            )
            Button(
                onClick = { onSave(fullName.trim(), email.trim()) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                enabled = fullName.isNotBlank() && validEmail,
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(if (existingProfile == null) "Create profile" else "Save profile")
            }
            if (existingProfile != null) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun ScreenHeader(title: String, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "VIGORSTEP",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.8.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(5.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Image(
            painter = painterResource(R.drawable.label),
            contentDescription = "VigorStep logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .padding(start = 12.dp)
                .size(48.dp)
                .clip(CircleShape)
        )
    }
}

@Composable
private fun TodayScreen(viewModel: VigorStepViewModel) {
    val record by viewModel.today.collectAsState()
    val goal by viewModel.stepGoal.collectAsState()
    val weather by viewModel.weather.collectAsState()
    val profile by viewModel.profile.collectAsState()
    val progress = (record.steps.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            ScreenHeader(
                title = profile?.fullName?.substringBefore(' ')?.let { "$greeting, $it" } ?: greeting,
                subtitle = LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF174B38))
            ) {
                Column(
                    modifier = Modifier
                        .background(Brush.linearGradient(listOf(Color(0xFF174B38), Color(0xFF102F25))))
                        .padding(22.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("TODAY'S PROGRESS", color = Color(0xFFB6D7C5), style = MaterialTheme.typography.labelMedium, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
                        Text("●  LIVE", color = MintGreen, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "%,d".format(Locale.US, record.steps),
                                color = Color.White,
                                fontSize = 38.sp,
                                lineHeight = 42.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                            Spacer(Modifier.height(4.dp))
                            Text("steps today", color = Color(0xFFB6D7C5), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(14.dp))
                            Text("Daily goal", color = Color(0xFFB6D7C5), style = MaterialTheme.typography.labelMedium)
                            Text("%,d steps".format(Locale.US, goal), color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        GoalRing(progress, Modifier.size(126.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (progress >= 1f) "You reached your goal. Great work!" else "%,d steps to your daily goal".format(Locale.US, (goal - record.steps).coerceAtLeast(0)),
                        color = Color(0xFFD5E7DC),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                MetricCard(
                    title = "DISTANCE",
                    value = String.format(Locale.US, "%.2f km", record.steps * 0.000762),
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "ACTIVE TIME",
                    value = "${record.activeMinutes} min",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                onClick = { if (weather.error) viewModel.refreshWeather() },
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("WEATHER", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            when {
                                weather.loading -> "Checking the forecast..."
                                weather.error -> "Weather unavailable · tap to retry"
                                else -> "Feels like ${weather.feelsLike}"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Text(
                        if (weather.loading) "···" else if (weather.error) "↻" else weather.temperature,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        item {
            MovementHint()
        }
    }
}

@Composable
private fun GoalRing(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val ringWidth = 10.dp.toPx()
            drawArc(
                color = Color(0xFF416B57),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(ringWidth, cap = StrokeCap.Round)
            )
            if (progress > 0f) {
                drawArc(
                    color = MintGreen,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(ringWidth, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(progress * 100).toInt()}%", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("OF GOAL", color = Color(0xFFB6D7C5), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, letterSpacing = .7.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(9.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun MovementHint() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(22.dp))
    ) {
        Image(
            painter = painterResource(R.drawable.background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xE6103024), Color(0x55305038))
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp)
        ) {
            Text("MAKE TODAY COUNT", color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text("A little movement adds up.", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Take a short walk when you can.", color = Color.White.copy(alpha = .9f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ActivityScreen(viewModel: VigorStepViewModel) {
    val today by viewModel.today.collectAsState()
    val history by viewModel.history.collectAsState()
    val remindersEnabled by viewModel.remindersEnabled.collectAsState()
    val inactivityMinutes by viewModel.inactivityMinutes.collectAsState()
    val recordsByDate = history.associateBy { it.date } + (today.date to today)
    val weeklySteps = (6 downTo 0).map { offset ->
        val date = LocalDate.now().minusDays(offset.toLong())
        date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(1) to
            (recordsByDate[date.toString()]?.steps ?: 0)
    }
    val recentRecords = (listOf(today) + history.filter { it.date != today.date })
        .distinctBy { it.date }
        .take(7)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            ScreenHeader("Your activity", "A closer look at your movement.")
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("THIS WEEK", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("%,d steps".format(Locale.US, weeklySteps.sumOf { it.second }), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Your last seven days", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(22.dp))
                    WeeklyActivityChart(weeklySteps)
                }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Move reminders", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (remindersEnabled) "We'll remind you after $inactivityMinutes min of inactivity"
                            else "Reminders are paused",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .size(12.dp)
                            .background(
                                if (remindersEnabled) ForestGreen else MaterialTheme.colorScheme.outline,
                                CircleShape
                            )
                    )
                }
            }
        }
        item {
            Text("Recent days", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (recentRecords.isEmpty()) {
            item {
                Text("Your daily totals will appear here as you move.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(recentRecords, key = { it.date }) { record ->
                ActivityRecordCard(record)
            }
        }
    }
}

@Composable
private fun WeeklyActivityChart(data: List<Pair<String, Int>>) {
    val maxSteps = data.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    val barColor = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(116.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        data.forEachIndexed { index, (day, steps) ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(88.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(.62f)
                            .height((6 + 78f * steps / maxSteps).dp)
                            .background(
                                if (index == data.lastIndex) barColor else barColor.copy(alpha = .27f),
                                RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)
                            )
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(day, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun ActivityRecordCard(record: DailyRecord) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(formatDate(record.date), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("${record.activeMinutes} active minutes", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Text("%,d".format(Locale.US, record.steps), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SettingsScreen(
    viewModel: VigorStepViewModel,
    profile: UserProfile,
    onEditProfile: () -> Unit
) {
    val context = LocalContext.current
    val remindersEnabled by viewModel.remindersEnabled.collectAsState()
    val inactivityMinutes by viewModel.inactivityMinutes.collectAsState()
    val stepGoal by viewModel.stepGoal.collectAsState()
    val activeStepSensor by viewModel.activeStepSensor.collectAsState()
    var customGoalText by rememberSaveable(stepGoal) { mutableStateOf(stepGoal.toString()) }
    val customGoal = customGoalText.toIntOrNull()?.takeIf { it in 1_000..50_000 }
    val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            ScreenHeader("Your settings", "Make VigorStep work for you.")
        }
        item {
            ProfileSummaryCard(profile, onEditProfile)
        }
        item {
            SensorStatusCard(activeStepSensor)
        }
        item {
            ReminderSoundCard(
                enabled = notificationsEnabled,
                onPreview = {
                    val intent = Intent(context, VigorStepService::class.java)
                        .setAction(VigorStepService.ACTION_TEST_REMINDER)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ContextCompat.startForegroundService(context, intent)
                    } else {
                        context.startService(intent)
                    }
                }
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Move reminders", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("A gentle nudge to get moving", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = remindersEnabled, onCheckedChange = viewModel::setReminders)
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("Remind me after", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        listOf(2, 4, 5, 10, 15, 20, 30, 45, 60, 90, 120).forEach { minutes ->
                            FilterChip(
                                selected = inactivityMinutes == minutes,
                                onClick = { viewModel.setInactivityMinutes(minutes) },
                                label = { Text("$minutes min") }
                            )
                        }
                    }
                }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("Daily step goal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("Start small and build a steady habit.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        listOf(2000, 3000, 5000, 7500, 10000).forEach { goal ->
                            FilterChip(
                                selected = stepGoal == goal,
                                onClick = { viewModel.setStepGoal(goal) },
                                label = { Text("%,d".format(Locale.US, goal)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = customGoalText,
                            onValueChange = { customGoalText = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("Custom goal") },
                            supportingText = { Text("1,000–50,000 steps") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            singleLine = true
                        )
                        Button(
                            onClick = { customGoal?.let(viewModel::setStepGoal) },
                            enabled = customGoal != null && customGoal != stepGoal,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Your step and activity totals stay on this device.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun ReminderSoundCard(enabled: Boolean, onPreview: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Text("Reminder sound", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (enabled) "A short VigorStep ringtone plays with a gentle vibration. Use Preview to hear it."
                else "Enable VigorStep notifications in Android settings to preview alert sounds.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onPreview, enabled = enabled, shape = RoundedCornerShape(14.dp)) {
                Text("Preview reminder")
            }
        }
    }
}

@Composable
private fun ProfileSummaryCard(profile: UserProfile, onEditProfile: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEditProfile),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.label),
                contentDescription = "VigorStep profile image",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp)
            ) {
                Text(profile.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                Text(profile.email, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onEditProfile) { Text("Edit") }
        }
    }
}

@Composable
private fun SensorStatusCard(activeSensor: String) {
    val sensorReady = activeSensor in setOf("Step counter", "Step detector", "Accelerometer")
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(
                        if (sensorReady) ForestGreen else MaterialTheme.colorScheme.error,
                        CircleShape
                    )
            )
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text("Motion tracking", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(
                    if (sensorReady) "Using your phone's $activeSensor"
                    else if (activeSensor == "Checking sensors") "Checking available phone sensors..."
                    else if (activeSensor == "Activity recognition permission required") "Allow Activity recognition permission to count steps."
                    else "No supported movement sensor was found on this phone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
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
