package com.aispace.ar.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.aispace.ar.R
import com.aispace.ar.ui.theme.AISpaceColors
import com.aispace.ar.ui.theme.SpaceGroteskFontFamily
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

suspend fun attemptAutoSignIn(context: Context): Boolean {
    val activity = context.findActivity() ?: return false
    val credentialManager = CredentialManager.create(context)
    val webClientId = context.getString(R.string.default_web_client_id)
    val googleIdOption = GetGoogleIdOption.Builder()
        .setServerClientId(webClientId)
        .setFilterByAuthorizedAccounts(true)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    return try {
        val result = credentialManager.getCredential(activity, request)
        val credential = result.credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val googleToken = GoogleIdTokenCredential.createFrom(credential.data)
            val authCred = GoogleAuthProvider.getCredential(googleToken.idToken, null)
            FirebaseAuth.getInstance().signInWithCredential(authCred).await()
            true
        } else {
            false
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}

suspend fun signInWithGoogleExplicit(context: Context): Result<Unit> {
    val activity = context.findActivity()
        ?: return Result.failure(IllegalStateException("Activity context unavailable for Google Sign-In."))
    val credentialManager = CredentialManager.create(context)
    val webClientId = context.getString(R.string.default_web_client_id)
    val option = GetSignInWithGoogleOption.Builder(webClientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(option)
        .build()
    return try {
        val result = credentialManager.getCredential(activity, request)
        val credential = result.credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val googleToken = GoogleIdTokenCredential.createFrom(credential.data)
            val authCred = GoogleAuthProvider.getCredential(googleToken.idToken, null)
            FirebaseAuth.getInstance().signInWithCredential(authCred).await()
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException("Unexpected credential type received."))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: GetCredentialCancellationException) {
        Result.failure(IllegalStateException("Sign-in cancelled."))
    } catch (e: Exception) {
        Result.failure(e)
    }
}

suspend fun signOutGoogleAndFirebase(context: Context) {
    withContext(NonCancellable) {
        runCatching {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        }
        FirebaseAuth.getInstance().signOut()
    }
}

@Composable
fun AuthScreen(onContinueLocal: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        isLoading = true
        attemptAutoSignIn(context)
        isLoading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(AISpaceColors.WelcomeOverlayCenter, AISpaceColors.WelcomeOverlayEdge)))
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = AISpaceColors.WelcomeCardTop,
            border = BorderStroke(1.dp, AISpaceColors.PanelBorder),
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.img_aispace_v4_logo_1797439530715),
                    contentDescription = "AI SPACE V4 Emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, AISpaceColors.PanelBorder, RoundedCornerShape(22.dp))
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = AISpaceColors.ElectricCyan)) { append("AI ") }
                        append("SPACE ")
                        withStyle(SpanStyle(color = AISpaceColors.VioletSoft)) { append("V4") }
                    },
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AISpaceColors.TextPrimary
                )
                Text(
                    text = "SPATIAL MEMORY™ & CLOUD WORKSTATION",
                    color = AISpaceColors.ElectricCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Sign in with Google to synchronize your registered rooms, persistent spatial windows, workspaces, and calendar securely across sessions.",
                    color = AISpaceColors.TextBody,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center
                )
                if (errorMessage.isNotBlank()) {
                    Text(
                        text = errorMessage,
                        color = AISpaceColors.NoticeAmber,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("auth_error_text")
                    )
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    enabled = !isLoading,
                    onClick = {
                        scope.launch {
                            isLoading = true
                            errorMessage = ""
                            val res = signInWithGoogleExplicit(context)
                            isLoading = false
                            res.onFailure { err ->
                                errorMessage = err.localizedMessage ?: "Google Sign-In failed."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AISpaceColors.PrimaryBlue,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("google_sign_in_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text("Sign in with Google", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (onContinueLocal != null) {
                    Button(
                        enabled = !isLoading,
                        onClick = onContinueLocal,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1B2638),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("continue_local_button")
                    ) {
                        Text("Continue without an account (local only)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
