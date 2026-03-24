package vet.buffalo.scanner.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import vet.buffalo.scanner.R
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.auth.getFirebaseIdTokenFromResult
import vet.buffalo.scanner.auth.getGoogleSignInIntent
import vet.buffalo.scanner.auth.getGoogleWebClientId
import vet.buffalo.scanner.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val LOGO_PDF_ASSET = "logo_buffalo_analytics.pdf"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Renders the first page of the PDF from assets to a Bitmap, or null on failure. */
private suspend fun loadLogoBitmapFromAsset(context: android.content.Context): Bitmap? = withContext(Dispatchers.IO) {
    try {
        context.assets.open(LOGO_PDF_ASSET).use { input ->
            val tempFile = File.createTempFile("logo_", ".pdf")
            tempFile.deleteOnExit()
            FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount == 0) return@withContext null
                    renderer.openPage(0).use { page ->
                        val w = page.width
                        val h = page.height
                        val maxSide = 512
                        val scale = if (w > h) maxSide.toFloat() / w else maxSide.toFloat() / h
                        val bw = (w * scale).toInt().coerceAtLeast(1)
                        val bh = (h * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
fun LoginScreen(
    sessionManager: SessionManager,
    onDismiss: () -> Unit,
    onKeepBarsHidden: () -> Unit = {},
    onQrLogin: () -> Unit = {}
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val activity = context.findActivity()
    val scope = rememberCoroutineScope()
    // Google Sign-In only works when Google Play Services is available (not on custom RFID ROMs)
    val googlePlayAvailable = remember {
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            isLoading = false
            errorMessage = "Google sign-in was canceled or failed. If this keeps happening, recheck SHA-1 in Firebase."
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            isLoading = true
            errorMessage = null
            val tokenResult = activity?.let { getFirebaseIdTokenFromResult(it, result.data) }
            if (tokenResult != null && tokenResult.isSuccess) {
                val (firebaseIdToken, userEmail) = tokenResult.getOrThrow()
                when (val loginResult = sessionManager.loginWithGoogle(firebaseIdToken, userEmail)) {
                    is SessionManager.LoginResult.Success -> onDismiss()
                    is SessionManager.LoginResult.InvalidCredentials -> errorMessage = "This Google account is not allowed"
                    is SessionManager.LoginResult.Error -> errorMessage = loginResult.message
                }
            } else {
                val msg = tokenResult?.exceptionOrNull()?.message ?: "Google sign-in failed"
                errorMessage = msg
            }
            isLoading = false
        }
    }
    val logoBitmap = remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(Unit) {
        loadLogoBitmapFromAsset(context)?.asImageBitmap()?.let { logoBitmap.value = it }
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
            // Top bar — minimal, dark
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
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(4.dp))

                if (logoBitmap.value != null) {
                    Image(
                        bitmap = logoBitmap.value!!,
                        contentDescription = "Buffalo Analytics logo",
                        modifier = Modifier.size(130.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.logo_buffalo_analytics),
                        contentDescription = "Buffalo Analytics logo",
                        modifier = Modifier.size(130.dp),
                        contentScale = ContentScale.Fit
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .drawBehind {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        LoginAccent,
                                        LoginAccent,
                                        Color.Transparent
                                    ),
                                    startX = 0f,
                                    endX = size.width
                                )
                            )
                        }
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "EAR TAG SCANNING · ANIMAL ID",
                    fontSize = 11.sp,
                    color = LoginTextSecondary,
                    letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(top = 12.dp)
                )

                Spacer(modifier = Modifier.height(36.dp))

                // Email
                Text(
                    "EMAIL",
                    fontSize = 11.sp,
                    color = LoginTextSecondary,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    placeholder = {
                        Text(
                            "you@example.com",
                            color = LoginTextSecondary,
                            fontSize = 14.sp
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) onKeepBarsHidden() },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LoginAccent,
                        unfocusedBorderColor = LoginDivider,
                        cursorColor = LoginAccent,
                        focusedTextColor = LoginTextPrimary,
                        unfocusedTextColor = LoginTextPrimary,
                        focusedContainerColor = LoginInputBg,
                        unfocusedContainerColor = LoginInputBg
                    ),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp)
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Password
                Text(
                    "PASSWORD",
                    fontSize = 11.sp,
                    color = LoginTextSecondary,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) onKeepBarsHidden() },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LoginAccent,
                        unfocusedBorderColor = LoginDivider,
                        cursorColor = LoginAccent,
                        focusedTextColor = LoginTextPrimary,
                        unfocusedTextColor = LoginTextPrimary,
                        focusedContainerColor = LoginInputBg,
                        unfocusedContainerColor = LoginInputBg,
                        focusedTrailingIconColor = LoginTextSecondary,
                        unfocusedTrailingIconColor = LoginTextSecondary
                    ),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                tint = LoginTextSecondary
                            )
                        }
                    }
                )

                errorMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        msg,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Spacer(modifier = Modifier.height(28.dp))

                // LOG IN button
                Button(
                    onClick = {
                        errorMessage = null
                        scope.launch {
                            isLoading = true
                            when (val result = sessionManager.login(email, password)) {
                                is SessionManager.LoginResult.Success -> onDismiss()
                                is SessionManager.LoginResult.InvalidCredentials -> {
                                    errorMessage = "Invalid email or password"
                                }
                                is SessionManager.LoginResult.Error -> {
                                    errorMessage = result.message
                                }
                            }
                            isLoading = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = LoginAccent),
                    shape = RoundedCornerShape(12.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            "LOG IN",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = LoginDivider, thickness = 1.dp)
                    Text(
                        "  or  ",
                        fontSize = 13.sp,
                        color = LoginTextSecondary,
                        fontWeight = FontWeight.Medium
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f), color = LoginDivider, thickness = 1.dp)
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Continue with Google — only shown when Google Play Services is available
                if (googlePlayAvailable) {
                    OutlinedButton(
                        onClick = {
                            if (activity == null) {
                                errorMessage = "Cannot start Google sign-in from this screen."
                                return@OutlinedButton
                            }
                            val intent = getGoogleSignInIntent(activity)
                            if (intent != null) {
                                errorMessage = null
                                isLoading = true
                                googleSignInLauncher.launch(intent)
                            } else {
                                errorMessage = "Google Sign-In not available — check your Firebase configuration."
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        enabled = !isLoading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = LoginTextPrimary,
                            containerColor = LoginGoogleButtonBg
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, LoginDivider)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_google_logo),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            "Continue with Google",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                OutlinedButton(
                    onClick = onQrLogin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    enabled = !isLoading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = LoginTextPrimary,
                        containerColor = LoginGoogleButtonBg
                    ),
                    border = androidx.compose.foundation.BorderStroke(1.dp, LoginDivider)
                ) {
                    Icon(
                        Icons.Default.QrCode2,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = LoginAccent
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        "Login with QR Code",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
