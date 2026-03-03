package com.example.scanner

import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.example.scanner.auth.SessionManager
import com.example.scanner.screens.AnimalMovementScreen
import com.example.scanner.screens.LoginScreen
import com.example.scanner.screens.ProfileScreen
import com.example.scanner.screens.ScanScreen
import com.example.scanner.screens.WeightInScreen
import com.example.scanner.ui.theme.Primary
import com.example.scanner.ui.theme.ScannerTheme
import java.util.*

data class ScannedTag(
    val id: String,
    val tagId: String,
    val timestamp: Long = System.currentTimeMillis()
)

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    private val scannedTags = mutableStateListOf<ScannedTag>()
    private val serialStatusState = mutableStateOf("Opening serial…")
    private val continuousScanState = mutableStateOf(false)
    private lateinit var rfidSerial: RfidSerial

    private var lastScanKeyTime = 0L
    private val doublePressWindowMs = 450L
    private val continuousScanIntervalMs = 900L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var continuousRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Full-screen: layout and draw in whole screen including where system nav bar was
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        reApplySystemBarVisibility()

        // Force layout to use full height after system bars are hidden (so nav bar can sit at bottom)
        window.decorView.post {
            window.decorView.requestLayout()
        }

        rfidSerial = RfidSerial(
            onTag = { addTag(it) },
            onError = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
            onStatus = { serialStatusState.value = it }
        )
        rfidSerial.open()

        setContent {
            ScannerTheme {
                val context = LocalContext.current
                val sessionManager = remember(context) { SessionManager(context.applicationContext) }
                var selectedTab by remember { mutableStateOf(0) }
                var showLoginScreen by remember { mutableStateOf(false) }
                ScannerEffect(onScanReceived = { addTag(it) })

                Box(modifier = Modifier.fillMaxSize()) {
                    // Column instead of Scaffold so bottom nav is last and sits at true bottom.
                    Column(modifier = Modifier.fillMaxSize()) {
                        Surface(
                            color = Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp, max = 56.dp)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "ANIMAL ID",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = Color.White
                                )
                                IconButton(
                                    onClick = { showLoginScreen = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = "User",
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            when (selectedTab) {
                                0 -> ScanScreen(
                                    scannedTags = scannedTags,
                                    onClearTags = { scannedTags.clear() }
                                )
                                1 -> WeightInScreen()
                                2 -> AnimalMovementScreen()
                            }
                        }
                        NavigationBar(modifier = Modifier.fillMaxWidth()) {
                        NavigationBarItem(
                            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                            label = { Text("Vaccination") },
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 }
                        )
                        NavigationBarItem(
                            icon = { Icon(Icons.Default.MonitorWeight, contentDescription = null) },
                            label = { Text("Weight In") },
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 }
                        )
                        NavigationBarItem(
                            icon = { Icon(Icons.Default.DirectionsWalk, contentDescription = null) },
                            label = { Text("Movement") },
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 }
                        )
                    }
                    }

                    if (showLoginScreen) {
                        if (sessionManager.isLoggedIn()) {
                            ProfileScreen(
                                sessionManager = sessionManager,
                                onDismiss = { showLoginScreen = false },
                                onKeepBarsHidden = { reApplySystemBarVisibility() }
                            )
                        } else {
                            LoginScreen(
                                sessionManager = sessionManager,
                                onDismiss = { showLoginScreen = false },
                                onKeepBarsHidden = { reApplySystemBarVisibility() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return super.onKeyDown(keyCode, event)
        if ((event?.repeatCount ?: 0) != 0) return true

        val now = System.currentTimeMillis()
        val isDoublePress = (now - lastScanKeyTime) < doublePressWindowMs
        lastScanKeyTime = now

        if (isDoublePress) {
            toggleContinuousScan()
            return true
        }
        if (continuousScanState.value) return true
        rfidSerial.triggerScan()
        return true
    }

    private fun toggleContinuousScan() {
        if (continuousScanState.value) {
            stopContinuousScan()
        } else {
            startContinuousScan()
        }
    }

    private fun startContinuousScan() {
        continuousRunnable?.let { mainHandler.removeCallbacks(it) }
        continuousScanState.value = true
        continuousRunnable = object : Runnable {
            override fun run() {
                if (!continuousScanState.value) return
                rfidSerial.triggerScan()
                mainHandler.postDelayed(this, continuousScanIntervalMs)
            }
        }
        mainHandler.post(continuousRunnable!!)
    }

    private fun stopContinuousScan() {
        continuousRunnable?.let { mainHandler.removeCallbacks(it) }
        continuousRunnable = null
        continuousScanState.value = false
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) reApplySystemBarVisibility()
    }

    private fun reApplySystemBarVisibility() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
        }
    }

    override fun onDestroy() {
        stopContinuousScan()
        rfidSerial.close()
        super.onDestroy()
    }

    private fun addTag(tagId: String) {
        val t = tagId.trim()
        if (t.isBlank()) return
        if (scannedTags.any { tag -> tag.tagId == t }) {
            Toast.makeText(this, "Tag already scanned", Toast.LENGTH_SHORT).show()
            return
        }
        // Newest at index 0 so it shows at top of list
        scannedTags.add(0, ScannedTag(id = UUID.randomUUID().toString(), tagId = t))
        Toast.makeText(this, "Tag scanned: $t", Toast.LENGTH_SHORT).show()
    }
}
