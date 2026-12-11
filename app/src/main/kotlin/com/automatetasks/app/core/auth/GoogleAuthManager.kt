package com.automatetasks.app.core.auth

import android.annotation.SuppressLint
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

data class AuthUserProfile(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String?,
    val username: String = "",
)

sealed interface AuthState {
    data object NotConfigured : AuthState
    data object SignedOut : AuthState
    data object SigningIn : AuthState
    data class SignedIn(val user: AuthUserProfile) : AuthState
    data class Error(val message: String) : AuthState
}

class GoogleAuthManager(
    private val appContext: Context,
    private val webClientIdOverrideProvider: () -> String = { "" },
) {

    private val _authState = MutableStateFlow<AuthState>(AuthState.NotConfigured)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val currentUser = firebaseAuth.currentUser
        if (currentUser != null) {
            _authState.value = AuthState.SignedIn(currentUser.toAuthUserProfile())
        } else if (_authState.value !is AuthState.SigningIn && _authState.value !is AuthState.Error) {
            _authState.value = AuthState.SignedOut
        }
    }

    init {
        if (isFirebaseConfigured()) {
            val auth = Firebase.auth
            val currentUser = auth.currentUser
            _authState.value = if (currentUser != null) {
                AuthState.SignedIn(currentUser.toAuthUserProfile())
            } else {
                AuthState.SignedOut
            }
            auth.addAuthStateListener(authStateListener)
        } else {
            _authState.value = AuthState.NotConfigured
        }
    }

    fun isFirebaseConfigured(): Boolean =
        runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)

    @SuppressLint("DiscouragedApi")
    fun resolveWebClientId(): String {
        val override = webClientIdOverrideProvider().trim()
        if (override.isNotEmpty()) return override
        val resId = appContext.resources.getIdentifier(
            "default_web_client_id",
            "string",
            appContext.packageName,
        )
        return if (resId != 0) appContext.getString(resId).trim() else ""
    }

    suspend fun signInWithGoogle(activityContext: Context): Result<AuthUserProfile> {
        if (!isFirebaseConfigured()) {
            _authState.value = AuthState.NotConfigured
            return Result.failure(
                IllegalStateException("Cloud sign-in is not available in this build"),
            )
        }

        val webClientId = resolveWebClientId()
        if (webClientId.isBlank()) {
            val error = IllegalStateException("Google Sign-In is unavailable right now")
            _authState.value = AuthState.Error(error.message ?: "Google Sign-In unavailable")
            return Result.failure(error)
        }

        _authState.value = AuthState.SigningIn
        return try {
            val credentialManager = CredentialManager.create(activityContext)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result = credentialManager.getCredential(activityContext, request)
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(result.credential.data)
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val authResult = Firebase.auth.signInWithCredential(firebaseCredential).await()
            val firebaseUser = authResult.user ?: Firebase.auth.currentUser
                ?: throw IllegalStateException("Firebase sign-in returned no user")
            val profile = firebaseUser.toAuthUserProfile()
            _authState.value = AuthState.SignedIn(profile)
            Result.success(profile)
        } catch (e: GetCredentialCancellationException) {
            _authState.value = AuthState.SignedOut
            Result.failure(e)
        } catch (e: GetCredentialException) {
            _authState.value = AuthState.Error(e.message ?: "Google Sign-In failed")
            Result.failure(e)
        } catch (e: CancellationException) {
            _authState.value = if (Firebase.auth.currentUser != null) {
                AuthState.SignedIn(Firebase.auth.currentUser!!.toAuthUserProfile())
            } else {
                AuthState.SignedOut
            }
            throw e
        } catch (e: Exception) {
            _authState.value = AuthState.Error(e.message ?: "Google Sign-In failed")
            Result.failure(e)
        }
    }

    suspend fun signUpWithEmail(
        username: String,
        displayName: String,
        email: String,
        password: String,
    ): Result<AuthUserProfile> {
        if (!isFirebaseConfigured()) {
            _authState.value = AuthState.NotConfigured
            return Result.failure(IllegalStateException("Cloud account service is not available"))
        }
        val cleanEmail = email.trim()
        val cleanUsername = username.trim().removePrefix("@")
        val cleanName = displayName.trim().ifBlank { cleanUsername }
        if (cleanEmail.isBlank() || password.length < 6) {
            val err = IllegalArgumentException("Enter a valid email and a password of at least 6 characters")
            _authState.value = AuthState.Error(err.message ?: "Invalid credentials")
            return Result.failure(err)
        }

        _authState.value = AuthState.SigningIn
        return try {
            val authResult = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = authResult.user ?: Firebase.auth.currentUser
                ?: throw IllegalStateException("Account creation returned no user")
            if (cleanName.isNotBlank()) {
                runCatching {
                    firebaseUser.updateProfile(
                        userProfileChangeRequest { this.displayName = cleanName },
                    ).await()
                }
            }
            val profile = firebaseUser.toAuthUserProfile().copy(
                displayName = cleanName.ifBlank { firebaseUser.displayName.orEmpty() },
                username = cleanUsername.ifBlank {
                    cleanEmail.substringBefore('@').lowercase()
                },
            )
            _authState.value = AuthState.SignedIn(profile)
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _authState.value = AuthState.Error(e.message ?: "Sign up failed")
            Result.failure(e)
        }
    }

    suspend fun signInWithEmail(
        email: String,
        password: String,
    ): Result<AuthUserProfile> {
        if (!isFirebaseConfigured()) {
            _authState.value = AuthState.NotConfigured
            return Result.failure(IllegalStateException("Cloud account service is not available"))
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isBlank()) {
            val err = IllegalArgumentException("Enter your email and password")
            _authState.value = AuthState.Error(err.message ?: "Missing credentials")
            return Result.failure(err)
        }

        _authState.value = AuthState.SigningIn
        return try {
            val authResult = Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = authResult.user ?: Firebase.auth.currentUser
                ?: throw IllegalStateException("Sign in returned no user")
            val profile = firebaseUser.toAuthUserProfile()
            _authState.value = AuthState.SignedIn(profile)
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _authState.value = AuthState.Error(e.message ?: "Sign in failed")
            Result.failure(e)
        }
    }

    suspend fun signOut(activityContext: Context) {
        val configured = isFirebaseConfigured()
        if (configured) {
            runCatching { Firebase.auth.signOut() }
        }
        runCatching {
            CredentialManager.create(activityContext)
                .clearCredentialState(ClearCredentialStateRequest())
        }
        _authState.value = if (configured) AuthState.SignedOut else AuthState.NotConfigured
    }

    private fun FirebaseUser.toAuthUserProfile(): AuthUserProfile = AuthUserProfile(
        uid = uid,
        displayName = displayName.orEmpty(),
        email = email.orEmpty(),
        photoUrl = photoUrl?.toString(),
    )
}
