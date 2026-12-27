package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.LocalPreferencesManager
import com.example.firebase.AuthManager
import com.example.models.AppLanguage
import com.example.models.ThemeMode
import com.example.navigation.AuthenticatedDoodhDiaryApp
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.DoodhDiaryTheme
import com.example.utilities.LocalAppStrings
import com.example.utilities.stringsFor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DoodhDiaryRoot()
        }
    }
}

@Composable
private fun DoodhDiaryRoot() {
    val context = LocalContext.current
    val localPrefs = remember(context) { LocalPreferencesManager(context) }
    val cachedTheme by localPrefs.cachedThemeFlow.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
    val cachedLanguage by localPrefs.cachedLanguageFlow.collectAsStateWithLifecycle(initialValue = AppLanguage.HINGLISH)

    val authFlow = remember { AuthManager.authStateFlow(Firebase.auth) }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val user = currentUser
    if (user == null) {
        DoodhDiaryTheme(themeMode = cachedTheme) {
            CompositionLocalProvider(LocalAppStrings provides stringsFor(cachedLanguage)) {
                AuthScreen(onAuthSuccess = {
                    // AuthStateListener automatically drives navigation to authenticated UI
                })
            }
        }
    } else {
        val uid = user.uid
        // Key composition strictly by Firebase Auth UID so account switches tear down cleanly
        key(uid) {
            AuthenticatedDoodhDiaryApp(
                currentUserId = uid,
                userDisplayName = user.displayName ?: "",
                userEmail = user.email ?: "",
                userPhotoUrl = user.photoUrl?.toString()
            )
        }
    }
}
