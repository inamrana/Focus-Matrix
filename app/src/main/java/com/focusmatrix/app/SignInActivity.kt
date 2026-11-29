package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.focusmatrix.app.data.SampleDataSeeder
import com.focusmatrix.app.data.remote.AuthRepository
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

/**
 * Screen 01: Firebase email/password sign-in and account creation.
 * Already signed in (Firebase keeps the session) → straight to Home, even offline.
 */
class SignInActivity : AppCompatActivity() {

    private val app get() = application as FocusMatrixApp

    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnSignIn: Button
    private lateinit var btnCreate: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (app.auth.isSignedIn) {
            // Launcher icon tapped while the app is already open: just show what was on screen
            // (e.g. the running session) instead of stacking a second Home on top of it.
            if (!isTaskRoot) finish() else openHome()
            return
        }

        setContentView(R.layout.activity_sign_in)
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        btnSignIn = findViewById(R.id.btnSignIn)
        btnCreate = findViewById(R.id.btnCreateAccount)

        btnSignIn.setOnClickListener { signIn() }
        btnCreate.setOnClickListener { askNameThenCreate() }
        findViewById<TextView>(R.id.tvForgotPassword).setOnClickListener { resetPassword() }
    }

    private fun signIn() {
        val email = etEmail.text.toString()
        val password = etPassword.text.toString()
        AuthRepository.validate(email, password)?.let { return toast(it) }

        setBusy(true, "Signing in…")
        lifecycleScope.launch {
            app.auth.signIn(email, password)
                .onSuccess { finishSignIn(it, isNewAccount = false) }
                .onFailure { setBusy(false); toast(it.message) }
        }
    }

    private fun askNameThenCreate() {
        val email = etEmail.text.toString()
        val password = etPassword.text.toString()
        AuthRepository.validate(email, password)?.let { return toast(it) }

        val nameField = EditText(this).apply {
            hint = "Your name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(nameField)
        }
        AlertDialog.Builder(this)
            .setTitle("Create account")
            .setMessage("Signing up as ${email.trim()}")
            .setView(container)
            .setPositiveButton("Create") { _, _ ->
                val name = nameField.text.toString().trim()
                if (name.isEmpty()) toast("Enter your name to create an account.") else createAccount(name, email, password)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun createAccount(name: String, email: String, password: String) {
        setBusy(true, "Creating account…")
        lifecycleScope.launch {
            app.auth.createAccount(name, email, password)
                .onSuccess { finishSignIn(it, isNewAccount = true) }
                .onFailure { setBusy(false); toast(it.message) }
        }
    }

    private fun resetPassword() {
        val email = etEmail.text.toString()
        AuthRepository.validate(email, null)?.let { return toast("Type your email above, then tap “Forgot password?”") }
        lifecycleScope.launch {
            app.auth.sendPasswordReset(email)
                .onSuccess { toast("Password reset link sent to ${email.trim()}") }
                .onFailure { toast(it.message) }
        }
    }

    private suspend fun finishSignIn(user: FirebaseUser, isNewAccount: Boolean) {
        btnSignIn.text = if (isNewAccount) "Setting up…" else "Restoring your sessions…"
        val result = app.accountManager.onSignedIn(user, isNewAccount)
        when {
            result.offline -> toast("Signed in. You're offline — your sessions will sync when you reconnect.")
            result.restored > 0 -> toast("Restored ${result.restored} items from the cloud")
        }
        if (BuildConfig.DEBUG && result.accountIsEmpty) offerDemoData() else openHome()
    }

    /** Debug builds only: fill an empty account with sample sessions so every screen can be demoed. */
    private fun offerDemoData() {
        AlertDialog.Builder(this)
            .setTitle("Load demo sessions?")
            .setMessage("This account has no sessions yet. Add about two weeks of sample study sessions? (debug builds only)")
            .setPositiveButton("Add demo data") { _, _ ->
                lifecycleScope.launch {
                    SampleDataSeeder.seed(app.repository)
                    openHome()
                }
            }
            .setNegativeButton("Start empty") { _, _ -> openHome() }
            .setCancelable(false)
            .show()
    }

    private fun setBusy(busy: Boolean, label: String = "Sign in") {
        btnSignIn.isEnabled = !busy
        btnCreate.isEnabled = !busy
        btnSignIn.text = if (busy) label else "Sign in"
    }

    private fun openHome() {
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }

    private fun toast(message: String?) {
        Toast.makeText(this, message ?: "Something went wrong", Toast.LENGTH_LONG).show()
    }
}
