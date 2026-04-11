package vet.buffalo.scanner.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vet.buffalo.scanner.api.UserProfile
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.ui.theme.LoginAccent
import vet.buffalo.scanner.ui.theme.LoginBackground
import vet.buffalo.scanner.ui.theme.LoginInputBg
import vet.buffalo.scanner.ui.theme.LoginTextPrimary
import vet.buffalo.scanner.ui.theme.LoginTextSecondary

@Composable
fun ProfileScreen(
    sessionManager: SessionManager,
    onDismiss: () -> Unit,
    onKeepBarsHidden: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profileResult by remember { mutableStateOf<SessionManager.ProfileResult?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    val scrollState = rememberScrollState()

    DisposableEffect(Unit) {
        onKeepBarsHidden()
        onDispose { }
    }

    LaunchedEffect(Unit) {
        profileResult = sessionManager.fetchProfile()
        isLoading = false
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = LoginBackground
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = LoginTextPrimary
                    )
                }
                Text(
                    "Profile",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = LoginTextPrimary,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = LoginAccent)
                    }
                } else {
                    when (val result = profileResult) {
                        is SessionManager.ProfileResult.Success -> {
                            val p = result.profile
                            
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            Surface(
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(CircleShape),
                                color = LoginAccent.copy(alpha = 0.15f)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = null,
                                        tint = LoginAccent,
                                        modifier = Modifier.size(48.dp)
                                    )
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(20.dp))
                            
                            Text(
                                p.displayName(),
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = LoginTextPrimary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            
                            Spacer(modifier = Modifier.height(4.dp))
                            
                            p.email?.takeIf { it.isNotBlank() }?.let { email ->
                                Text(
                                    email,
                                    fontSize = 14.sp,
                                    color = LoginTextSecondary,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                            
                            Spacer(modifier = Modifier.height(32.dp))
                            
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = LoginInputBg
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    ProfileInfoItem("Name", p.displayName())
                                    p.email?.takeIf { it.isNotBlank() }?.let { email ->
                                        ProfileInfoItem("Email", email)
                                    }
                                }
                            }
                        }
                        is SessionManager.ProfileResult.NotFound -> {
                            Text(
                                "User not found for this email.",
                                fontSize = 14.sp,
                                color = LoginTextSecondary,
                                modifier = Modifier.padding(bottom = 24.dp)
                            )
                        }
                        is SessionManager.ProfileResult.NoEmail -> {
                            Text(
                                "Profile not available. Log out and log in again to load your details.",
                                fontSize = 14.sp,
                                color = LoginTextSecondary,
                                modifier = Modifier.padding(bottom = 24.dp)
                            )
                        }
                        is SessionManager.ProfileResult.Error -> {
                            Text(
                                result.message,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(bottom = 24.dp)
                            )
                        }
                        null -> {
                            Text(
                                "Could not load profile.",
                                fontSize = 14.sp,
                                color = LoginTextSecondary,
                                modifier = Modifier.padding(bottom = 24.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(32.dp))

                    Button(
                        onClick = {
                            sessionManager.logout()
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    ScanDatabaseHelper(context).clearUserCache()
                                }
                            }
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LoginAccent),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            "Log out",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileInfoItem(label: String, value: String) {
    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = LoginTextSecondary,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.5.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = LoginTextPrimary
        )
    }
}
