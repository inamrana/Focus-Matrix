package com.focusmatrix.app.data.remote

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.tasks.await

/** Firebase email/password authentication. Firebase persists the signed-in user across app restarts. */
class AuthRepository(private val auth: FirebaseAuth = FirebaseAuth.getInstance()) {

    val currentUser: FirebaseUser? get() = auth.currentUser

    val isSignedIn: Boolean get() = auth.currentUser != null

    suspend fun signIn(email: String, password: String): Result<FirebaseUser> = runCatching {
        auth.signInWithEmailAndPassword(email.trim(), password).await().user
            ?: error("Sign-in returned no user")
    }.mapError()

    suspend fun createAccount(name: String, email: String, password: String): Result<FirebaseUser> = runCatching {
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user
            ?: error("Sign-up returned no user")
        user.updateProfile(userProfileChangeRequest { displayName = name.trim() }).await()
        user
    }.mapError()

    suspend fun sendPasswordReset(email: String): Result<Unit> = runCatching {
        auth.sendPasswordResetEmail(email.trim()).await()
        Unit
    }.mapError()

    fun signOut() = auth.signOut()

    /** Turns Firebase exceptions into messages a student can act on. */
    private fun <T> Result<T>.mapError(): Result<T> = recoverCatching { e ->
        throw AuthException(
            when (e) {
                is FirebaseNetworkException -> "No internet connection. Connect once to sign in; after that the app works offline."
                is FirebaseAuthWeakPasswordException -> "Password is too weak — use at least 6 characters."
                is FirebaseAuthUserCollisionException -> "An account with this email already exists. Sign in instead."
                is FirebaseAuthInvalidUserException -> "No account found for this email."
                is FirebaseAuthInvalidCredentialsException -> "Email or password is incorrect."
                is FirebaseTooManyRequestsException -> "Too many attempts. Wait a minute and try again."
                else -> when {
                    e.message?.contains("CONFIGURATION_NOT_FOUND") == true ->
                        "Sign-in isn't set up for this app yet (enable Email/Password in Firebase Authentication)."
                    else -> e.message ?: "Something went wrong. Please try again."
                }
            },
            e
        )
    }

    class AuthException(message: String, cause: Throwable) : Exception(message, cause)

    companion object {
        private val EMAIL = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

        /** Returns an error message, or null when the input is valid. */
        fun validate(email: String, password: String?): String? = when {
            email.isBlank() -> "Enter your email."
            !EMAIL.matches(email.trim()) -> "That doesn't look like a valid email."
            password != null && password.length < 6 -> "Password must be at least 6 characters."
            else -> null
        }
    }
}
