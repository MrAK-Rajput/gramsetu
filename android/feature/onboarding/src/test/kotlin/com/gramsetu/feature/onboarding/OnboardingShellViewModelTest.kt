package com.gramsetu.feature.onboarding

import com.gramsetu.core.domain.model.LanguageCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnboardingShellViewModelTest {
    @Test
    fun `selectLanguage updates uiState`() {
        val vm = OnboardingShellViewModel()
        assertNull(vm.uiState.value.selectedLanguage)

        vm.selectLanguage(LanguageCode.HINDI)
        assertEquals(LanguageCode.HINDI, vm.uiState.value.selectedLanguage)
    }
}
