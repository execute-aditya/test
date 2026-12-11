package com.waysync.app.feature.auth

import com.waysync.app.core.data.FakeWaySyncRepository
import com.waysync.app.core.data.InMemorySessionStorage
import com.waysync.app.core.data.SessionState
import com.waysync.app.core.network.InMemoryTokenStorage
import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.TravelMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    @get:Rule
    val timeoutRule: Timeout = Timeout(15, TimeUnit.SECONDS)

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun phoneOtpFlowAndProfileSetupUpdateRepository() = runTest(dispatcher) {
        val session = InMemorySessionStorage()
        val repo = FakeWaySyncRepository(sessionStorage = session)
        val vm = AuthViewModel(repo, repo, session, InMemoryTokenStorage())

        assertEquals(StartupDestination.ONBOARDING, vm.startupDestination())
        assertNull(repo.currentUser.value)
        vm.completeOnboarding()
        assertEquals(StartupDestination.SIGN_IN, vm.startupDestination())

        vm.editPhone("98765")
        vm.sendOtp()
        assertEquals(AuthError.PHONE, vm.uiState.value.error)

        vm.editPhone("+91 98765 43210")
        vm.sendOtp()
        advanceUntilIdle()
        assertEquals(AuthStep.OTP, vm.navigation.first())
        assertEquals("", vm.uiState.value.code)

        vm.editCode("123456")
        vm.verify()
        advanceUntilIdle()
        assertEquals(AuthStep.PROFILE, vm.navigation.first())
        assertTrue(session.state.value.isSignedIn)

        assertEquals("", vm.uiState.value.name)
        assertFalse(session.state.value.isProfileComplete)
        assertEquals(StartupDestination.PROFILE_SETUP, vm.startupDestination())
        vm.completeProfile()
        assertEquals(AuthError.NAME, vm.uiState.value.error)

        vm.editName("Aditya K")
        vm.chooseMode(TravelMode.BICYCLE)
        vm.changeAvatar()
        vm.editContactName("Mom")
        vm.editContactPhone("+91 98200 11223")
        vm.completeProfile()
        advanceUntilIdle()

        assertEquals(AuthStep.HOME, vm.navigation.first())
        assertEquals(StartupDestination.HOME, vm.startupDestination())
        assertEquals("Aditya K", repo.currentUser.value?.name)
        assertEquals(TravelMode.BICYCLE, repo.currentUser.value?.defaultMode)
        assertEquals(AvatarTone.NAVY, repo.currentUser.value?.avatarTone)
        assertEquals("Mom", repo.settings.value.emergencyContacts.single().name)

        repo.signOut()
        assertFalse(session.state.value.isSignedIn)
        assertTrue(session.state.value.hasCompletedOnboarding)
        assertEquals(StartupDestination.SIGN_IN, vm.startupDestination())
    }

    @Test
    fun returningUserSkipsSetupAndResendClearsDigits() = runTest(dispatcher) {
        val session = InMemorySessionStorage(SessionState(name = "Meera", phone = "+91 98765 43210"))
        val repo = FakeWaySyncRepository(sessionStorage = session)
        val vm = AuthViewModel(repo, repo, session, InMemoryTokenStorage())
        vm.editPhone("9876543210")
        vm.sendOtp()
        advanceUntilIdle()
        assertEquals(AuthStep.OTP, vm.navigation.first())
        vm.editCode("9876")
        vm.resendOtp()
        advanceUntilIdle()
        assertEquals("", vm.uiState.value.code)
        vm.editCode("123456")
        vm.verify()
        advanceUntilIdle()
        assertEquals(AuthStep.HOME, vm.navigation.first())
        assertEquals("Meera", session.state.value.displayName)
        assertTrue(session.state.value.isProfileComplete)
        assertEquals(StartupDestination.HOME, vm.startupDestination())
    }

    @Test
    fun invalidCodeAndGoogleSignInWorkAsExpected() = runTest(dispatcher) {
        val session = InMemorySessionStorage()
        val repo = FakeWaySyncRepository(sessionStorage = session)
        val vm = AuthViewModel(repo, repo, session, InMemoryTokenStorage())

        vm.editPhone("9876543210")
        vm.sendOtp()
        vm.editCode("123")
        vm.verify()
        advanceUntilIdle()
        assertEquals(AuthStep.OTP, vm.navigation.first())
        assertEquals(AuthError.CODE, vm.uiState.value.error)

        vm.googleSignIn()
        advanceUntilIdle()
        assertEquals(AuthStep.PROFILE, vm.navigation.first())
        assertTrue(session.state.value.isSignedIn)
        assertNull(vm.uiState.value.error)
    }
}
