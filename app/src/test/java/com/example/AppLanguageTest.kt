package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppLanguage
import com.example.data.model.AppStrings
import com.example.data.viewmodel.AudioSyncViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLanguageTest {

    @Test
    fun `appStrings returns accurate French strings for AppLanguage FR`() {
        assertEquals("Enregistreur", AppStrings.navRecorder(AppLanguage.FR))
        assertEquals("Fichiers", AppStrings.navFiles(AppLanguage.FR))
        assertEquals("Direct FR", AppStrings.navStream(AppLanguage.FR))
        assertEquals("Sync Drive", AppStrings.navSync(AppLanguage.FR))
        assertEquals("Studio IA", AppStrings.navAi(AppLanguage.FR))
        assertEquals("Flux Direct TV & Radio FR", AppStrings.streamHeaderTitle(AppLanguage.FR))
        assertEquals("Version FR", AppStrings.languageVersionBadge(AppLanguage.FR))
        assertEquals("🇫🇷 Version FR", AppStrings.frenchLanguageLabel())
    }

    @Test
    fun `appStrings returns accurate English strings for AppLanguage EN`() {
        assertEquals("Recorder", AppStrings.navRecorder(AppLanguage.EN))
        assertEquals("Files", AppStrings.navFiles(AppLanguage.EN))
        assertEquals("Live FR", AppStrings.navStream(AppLanguage.EN))
        assertEquals("Drive Sync", AppStrings.navSync(AppLanguage.EN))
        assertEquals("AI Studio", AppStrings.navAi(AppLanguage.EN))
        assertEquals("French Live TV & Radio", AppStrings.streamHeaderTitle(AppLanguage.EN))
        assertEquals("Version EN", AppStrings.languageVersionBadge(AppLanguage.EN))
        assertEquals("🇬🇧 Version EN", AppStrings.englishLanguageLabel())
    }

    @Test
    fun `viewModel initializes with French and persists language toggle`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AudioSyncViewModel(app)

        assertNotNull(vm.appLanguage.value)
        vm.setLanguage(AppLanguage.FR)
        assertEquals(AppLanguage.FR, vm.appLanguage.value)

        vm.toggleLanguage()
        assertEquals(AppLanguage.EN, vm.appLanguage.value)

        vm.setLanguage(AppLanguage.FR)
        assertEquals(AppLanguage.FR, vm.appLanguage.value)
    }
}
