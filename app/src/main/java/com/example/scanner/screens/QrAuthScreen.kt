package vet.buffalo.scanner.screens

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.ui.theme.*

private const val TAG = "QrAuth"
private const val APPROVE_URL_PREFIX = "https://api.buffalo.vet/api/qr-auth/approve/"
private const val POLL_INTERVAL_MS = 3000L

private sealed class QrAuthState {
    data object Loading : QrAuthState()
    data class ShowQr(val qrToken: String, val bitmap: Bitmap) : QrAuthState()
    data object Approved : QrAuthState()
    data class Expired(val message: String = "QR code expired. Please try again.") : QrAuthState()
    data class Error(val message: String) : QrAuthState()
}

private fun friendlyQrError(e: Exception): String = when (e) {
    is UnknownHostException,
    is ConnectException  -> "No internet connection.\nPlease connect to the internet to use QR code login."
    is SocketTimeoutException -> "The connection timed out.\nPlease check your internet connection and try again."
    else                 -> "Something went wrong. Please check your connection and try again."
}

private fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
    val hints = mapOf(
        EncodeHintType.MARGIN to 1,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bitmap.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    return bitmap
}

@Composable
fun QrAuthScreen(
    sessionManager: SessionManager,
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit,
    onKeepBarsHidden: () -> Unit = {}
) {
    var state by remember { mutableStateOf<QrAuthState>(QrAuthState.Loading) }
    var retryTrigger by remember { mutableIntStateOf(0) }
    // Separate flag so navigation fires independently of the state change that drives the UI.
    // Setting state = Approved restarts LaunchedEffect(state), which would cancel the delay+navigate
    // coroutine if they shared the same effect. This flag is only ever flipped once per session.
    var navigateHome by remember { mutableStateOf(false) }

    LaunchedEffect(navigateHome) {
        if (!navigateHome) return@LaunchedEffect
        delay(800)
        onLoginSuccess()
    }

    LaunchedEffect(retryTrigger) {
        state = QrAuthState.Loading
        try {
            val response = withContext(Dispatchers.IO) { authApi.qrAuthInitiate() }
            if (response.isSuccessful) {
                val token = response.body()?.qrToken
                if (token.isNullOrBlank()) {
                    state = QrAuthState.Error("Server returned empty token")
                    return@LaunchedEffect
                }
                val url = "$APPROVE_URL_PREFIX$token"
                val bitmap = withContext(Dispatchers.Default) { generateQrBitmap(url) }
                state = QrAuthState.ShowQr(qrToken = token, bitmap = bitmap)
                Log.d(TAG, "QR auth initiated, token=${token.take(12)}...")
            } else {
                val friendlyMsg = when (response.code()) {
                    500, 502, 503, 504 -> "The server is temporarily unavailable.\nPlease try again in a moment."
                    401, 403           -> "Access denied. Please contact support."
                    else               -> "Could not connect to the server.\nPlease try again."
                }
                state = QrAuthState.Error(friendlyMsg)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "initiate failed", e)
            state = QrAuthState.Error(friendlyQrError(e))
        }
    }

    LaunchedEffect(state) {
        val showQr = state as? QrAuthState.ShowQr ?: return@LaunchedEffect
        val token = showQr.qrToken
        while (isActive) {
            delay(POLL_INTERVAL_MS)
            try {
                val resp = withContext(Dispatchers.IO) { authApi.qrAuthStatus(token) }
                if (resp.isSuccessful) {
                    val body = resp.body() ?: continue
                    when (body.status) {
                        "approved" -> {
                            val bearer = body.bearerToken
                            if (!bearer.isNullOrBlank()) {
                                sessionManager.loginWithQrToken(
                                    bearerToken = bearer,
                                    email = body.user?.email,
                                    name = body.user?.name,
                                    userId = body.user?.id
                                )
                                // Show success UI first, then trigger navigation via the
                                // separate LaunchedEffect so the delay isn't cancelled by
                                // this effect restarting when state changes.
                                state = QrAuthState.Approved
                                navigateHome = true
                            } else {
                                state = QrAuthState.Error("Approved but no token received")
                            }
                            return@LaunchedEffect
                        }
                        "expired" -> {
                            state = QrAuthState.Expired()
                            return@LaunchedEffect
                        }
                    }
                } else if (resp.code() == 404) {
                    state = QrAuthState.Expired("Session not found or expired.")
                    return@LaunchedEffect
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "poll error (will retry)", e)
            }
        }
    }

    DisposableEffect(Unit) {
        onKeepBarsHidden()
        onDispose { }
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
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = LoginTextPrimary)
                }
                Spacer(Modifier.width(8.dp))
                Text("QR Code Login", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = LoginTextPrimary)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AnimatedContent(
                    targetState = state,
                    transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                    label = "qrState"
                ) { currentState ->
                    when (currentState) {
                        is QrAuthState.Loading -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(
                                    color = LoginAccent,
                                    modifier = Modifier.size(48.dp),
                                    strokeWidth = 3.dp
                                )
                                Spacer(Modifier.height(20.dp))
                                Text("Generating QR code...", fontSize = 14.sp, color = LoginTextSecondary)
                            }
                        }

                        is QrAuthState.ShowQr -> {
                            val pulseAlpha by rememberInfiniteTransition(label = "pulse").animateFloat(
                                initialValue = 0.4f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
                                label = "pulseAlpha"
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.QrCode2,
                                    contentDescription = null,
                                    tint = LoginAccent,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "Scan this QR code",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = LoginTextPrimary
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Use an authorized device to scan\nthis code and approve the login",
                                    fontSize = 13.sp,
                                    color = LoginTextSecondary,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 20.sp
                                )
                                Spacer(Modifier.height(24.dp))
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White)
                                ) {
                                    Image(
                                        bitmap = currentState.bitmap.asImageBitmap(),
                                        contentDescription = "QR code for login",
                                        modifier = Modifier
                                            .size(260.dp)
                                            .padding(16.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                                Spacer(Modifier.height(24.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = LoginAccent.copy(alpha = pulseAlpha)
                                    )
                                    Text(
                                        "Waiting for approval...",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = LoginTextSecondary
                                    )
                                }
                            }
                        }

                        is QrAuthState.Approved -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF2E7D32),
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    "Login Approved!",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF2E7D32)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "You are now logged in",
                                    fontSize = 14.sp,
                                    color = LoginTextSecondary
                                )
                            }
                        }

                        is QrAuthState.Expired -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFE65100),
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    currentState.message,
                                    fontSize = 15.sp,
                                    color = LoginTextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(20.dp))
                                Button(
                                    onClick = { retryTrigger++ },
                                    colors = ButtonDefaults.buttonColors(containerColor = LoginAccent),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Generate New QR Code")
                                }
                            }
                        }

                        is QrAuthState.Error -> {
                            Column(horizontalAlignment = Alignment.Start) {
                                Icon(
                                    Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFC62828),
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    "Unable to Load QR Code",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = LoginTextPrimary,
                                    textAlign = TextAlign.Start
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    currentState.message,
                                    fontSize = 14.sp,
                                    color = LoginTextSecondary,
                                    textAlign = TextAlign.Start,
                                    lineHeight = 21.sp
                                )
                                Spacer(Modifier.height(20.dp))
                                Button(
                                    onClick = { retryTrigger++ },
                                    colors = ButtonDefaults.buttonColors(containerColor = LoginAccent),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Try Again")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
