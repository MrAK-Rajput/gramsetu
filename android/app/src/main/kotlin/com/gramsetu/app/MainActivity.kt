package com.gramsetu.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.gramsetu.core.ui.theme.GramSetuTheme
import com.gramsetu.feature.onboarding.OnboardingShellRoute
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GramSetuTheme {
                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    startDestination = "onboarding",
                ) {
                    composable("onboarding") {
                        OnboardingShellRoute(onContinue = {})
                    }
                }
            }
        }
    }
}
