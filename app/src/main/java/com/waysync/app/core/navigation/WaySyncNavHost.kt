package com.waysync.app.core.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.waysync.app.core.model.SosStatus
import com.waysync.app.core.model.TripStatus
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.waysync.app.core.designsystem.WaySyncBottomBar
import com.waysync.app.core.designsystem.WaySyncColors
import com.waysync.app.core.designsystem.WaySyncTab
import com.waysync.app.feature.auth.*
import com.waysync.app.feature.groups.*
import com.waysync.app.feature.home.HomeScreen
import com.waysync.app.feature.home.HomeViewModel
import com.waysync.app.feature.home.NotificationsScreen
import com.waysync.app.feature.map.AddSyncPointScreen
import com.waysync.app.feature.map.LiveMapScreen
import com.waysync.app.feature.map.LiveMapViewModel
import com.waysync.app.feature.map.SyncPointStatusScreen
import com.waysync.app.feature.profile.PrivacyLocationScreen
import com.waysync.app.feature.profile.ProfileScreen
import com.waysync.app.feature.profile.ProfileViewModel
import com.waysync.app.feature.safety.ReceivedSosScreen
import com.waysync.app.feature.safety.SafetyViewModel
import com.waysync.app.feature.safety.SendSosScreen
import com.waysync.app.feature.safety.SosSentScreen
import com.waysync.app.feature.trips.NewTripScreen
import com.waysync.app.feature.trips.RouteOptionsScreen
import com.waysync.app.feature.trips.TripHistoryScreen
import com.waysync.app.feature.trips.TripSummaryScreen
import com.waysync.app.feature.trips.TripsViewModel
import kotlinx.serialization.Serializable

@Serializable private data object Splash
@Serializable private data object Onboarding
@Serializable private data object AuthGraph
@Serializable private data object SignIn
@Serializable private data object VerifyOtp
@Serializable private data object AuthProfileSetup
@Serializable private data object EditProfile

@Serializable private data object HomeTab
@Serializable private data object MapTab
@Serializable private data object GroupsTab
@Serializable private data object ProfileTab

@Serializable private data object Notifications
@Serializable private data class AddGroup(val tabName: String = AddGroupTab.CREATE.name)
@Serializable private data class GroupDetails(val groupId: String)
@Serializable private data class NewTrip(val groupId: String? = null)
@Serializable private data class RouteOptions(val tripId: String)
@Serializable private data class TripSummary(val tripId: String)
@Serializable private data object TripHistory
@Serializable private data class AddSyncPoint(val tripId: String)
@Serializable private data class SyncPointStatus(val tripId: String)
@Serializable private data class SendSos(val tripId: String)
@Serializable private data class SosSent(val eventId: String)
@Serializable private data class ReceivedSos(val eventId: String)
@Serializable private data object PrivacyLocation

@Composable
fun WaySyncNavHost(initialSosEventId: String? = null) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination

    val currentTab = when {
        destination?.hasRoute<HomeTab>() == true -> WaySyncTab.HOME
        destination?.hasRoute<MapTab>() == true -> WaySyncTab.MAP
        destination?.hasRoute<GroupsTab>() == true -> WaySyncTab.GROUPS
        destination?.hasRoute<ProfileTab>() == true -> WaySyncTab.PROFILE
        else -> null
    }

    fun selectTab(tab: WaySyncTab) {
        val route: Any = when (tab) {
            WaySyncTab.HOME -> HomeTab
            WaySyncTab.MAP -> MapTab
            WaySyncTab.GROUPS -> GroupsTab
            WaySyncTab.PROFILE -> ProfileTab
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // All trip destinations share one collector, socket and navigation session.
    val liveVm: LiveMapViewModel = hiltViewModel()
    val context = LocalContext.current
    LaunchedEffect(liveVm) {
        liveVm.completedTrips.collect { id ->
            navController.navigate(TripSummary(id)) {
                popUpTo<MapTab> { inclusive = true }
                launchSingleTop = true
            }
        }
    }
    LaunchedEffect(liveVm) {
        liveVm.incomingSosId.collect { id ->
            if (id != null && navController.currentDestination?.hasRoute<ReceivedSos>() != true) {
                navController.navigate(ReceivedSos(id)) { launchSingleTop = true }
            }
        }
    }
    LaunchedEffect(liveVm) {
        liveVm.error.collect { message ->
            if (message != null) {
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                liveVm.error.value = null
            }
        }
    }
    val navSessionVm: NavSessionViewModel = hiltViewModel()
    val globalNavState by navSessionVm.navigationEngine.state.collectAsStateWithLifecycle()
    val isSlowLoading by navSessionVm.networkStatusTracker.isSlowLoading.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = WaySyncColors.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentTab != null && !(currentTab == WaySyncTab.MAP && globalNavState.isNavigating)) {
                WaySyncBottomBar(
                    selectedTab = currentTab,
                    onTabSelected = ::selectTab,
                )
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            NavHost(
                navController = navController,
                startDestination = Splash,
            ) {
                composable<Splash> {
                    val vm: AuthViewModel = hiltViewModel()
                    SplashScreen(
                        onFinished = {
                            when (vm.startupDestination()) {
                                StartupDestination.HOME -> {
                                    if (!initialSosEventId.isNullOrBlank()) {
                                        navController.navigate(ReceivedSos(initialSosEventId)) {
                                            popUpTo<Splash> { inclusive = true }
                                        }
                                    } else {
                                        navController.navigate(HomeTab) {
                                            popUpTo<Splash> { inclusive = true }
                                        }
                                    }
                                }
                                StartupDestination.PROFILE_SETUP -> navController.navigate(AuthProfileSetup) {
                                    popUpTo<Splash> { inclusive = true }
                                }
                                StartupDestination.SIGN_IN -> navController.navigate(AuthGraph) {
                                    popUpTo<Splash> { inclusive = true }
                                }
                                StartupDestination.ONBOARDING -> navController.navigate(Onboarding) {
                                    popUpTo<Splash> { inclusive = true }
                                }
                            }
                        },
                    )
                }

                composable<Onboarding> {
                    val vm: AuthViewModel = hiltViewModel()
                    OnboardingScreen(
                        onFinish = {
                            vm.completeOnboarding()
                            navController.navigate(AuthGraph) {
                                popUpTo<Onboarding> { inclusive = true }
                            }
                        },
                    )
                }

                navigation<AuthGraph>(startDestination = SignIn) {
                    composable<SignIn> { entry ->
                        val parent = remember(entry) { navController.getBackStackEntry<AuthGraph>() }
                        val vm: AuthViewModel = hiltViewModel(parent)
                        val uiState by vm.uiState.collectAsStateWithLifecycle()
                        CollectAuthNavigation(vm, navController)
                        SignInScreen(
                            uiState = uiState,
                            onPhoneChanged = vm::editPhone,
                            onSendOtp = vm::sendOtp,
                            onGoogleSignIn = vm::googleSignIn,
                        )
                    }

                    composable<VerifyOtp> { entry ->
                        val parent = remember(entry) { navController.getBackStackEntry<AuthGraph>() }
                        val vm: AuthViewModel = hiltViewModel(parent)
                        val uiState by vm.uiState.collectAsStateWithLifecycle()
                        CollectAuthNavigation(vm, navController)
                        VerifyOtpScreen(
                            uiState = uiState,
                            onCodeChanged = vm::editCode,
                            onVerify = vm::verify,
                            onResend = vm::resendOtp,
                            onBack = {
                                vm.changePhone()
                                navController.popBackStack()
                            },
                        )
                    }

                    composable<AuthProfileSetup> { entry ->
                        val parent = remember(entry) { navController.getBackStackEntry<AuthGraph>() }
                        val vm: AuthViewModel = hiltViewModel(parent)
                        val uiState by vm.uiState.collectAsStateWithLifecycle()
                        CollectAuthNavigation(vm, navController)
                        ProfileSetupScreen(
                            uiState = uiState,
                            onNameChanged = vm::editName,
                            onModeSelected = vm::chooseMode,
                            onCycleAvatar = vm::changeAvatar,
                            onContactNameChanged = vm::editContactName,
                            onContactPhoneChanged = vm::editContactPhone,
                            onContinue = vm::completeProfile,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }

                composable<EditProfile> { entry ->
                    val vm: AuthViewModel = hiltViewModel(entry)
                    val uiState by vm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) {
                        vm.loadExistingProfile()
                        vm.navigation.collect { step ->
                            if (step == AuthStep.HOME) navController.popBackStack()
                        }
                    }
                    ProfileSetupScreen(
                        uiState = uiState,
                        onNameChanged = vm::editName,
                        onModeSelected = vm::chooseMode,
                        onCycleAvatar = vm::changeAvatar,
                        onContactNameChanged = vm::editContactName,
                        onContactPhoneChanged = vm::editContactPhone,
                        onContinue = vm::completeProfile,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable<HomeTab> {
                    val vm: HomeViewModel = hiltViewModel()
                    val uiState by vm.homeState.collectAsStateWithLifecycle()
                    HomeScreen(
                        uiState = uiState,
                        onOpenNotifications = { navController.navigate(Notifications) },
                        onOpenLiveMap = {
                            liveVm.selectTrip(uiState.activeTrip?.id)
                            selectTab(WaySyncTab.MAP)
                        },
                        onNewTrip = { navController.navigate(NewTrip()) },
                        onJoinGroup = { navController.navigate(AddGroup(AddGroupTab.JOIN.name)) },
                        onScanQr = { navController.navigate(AddGroup(AddGroupTab.JOIN.name)) },
                        onUpcomingTripClick = { trip -> navController.navigate(RouteOptions(trip.id)) },
                        onRecentTripClick = { trip -> navController.navigate(TripSummary(trip.id)) },
                        modifier = Modifier.statusBarsPadding(),
                    )
                }

                composable<Notifications> {
                    val vm: HomeViewModel = hiltViewModel()
                    val notifications by vm.notifications.collectAsStateWithLifecycle()
                    NotificationsScreen(
                        notifications = notifications,
                        onBack = { navController.popBackStack() },
                        onMarkAllRead = vm::markAllRead,
                        onNotificationClick = { item ->
                            vm.markRead(item.id)
                            if (item.tripId != null) {
                                selectTab(WaySyncTab.MAP)
                            } else {
                                navController.navigate(GroupDetails(item.groupId))
                            }
                        },
                    )
                }

                composable<GroupsTab> {
                    val vm: GroupsViewModel = hiltViewModel()
                    val uiState by vm.groupsState.collectAsStateWithLifecycle()
                    GroupsScreen(
                        uiState = uiState,
                        onQueryChange = vm::setQuery,
                        onFilterChange = vm::setFilter,
                        onGroupClick = { group -> navController.navigate(GroupDetails(group.id)) },
                        onNewGroupClick = { navController.navigate(AddGroup(AddGroupTab.CREATE.name)) },
                        onRefresh = { vm.refreshGroups() },
                        modifier = Modifier.statusBarsPadding(),
                    )
                }

                composable<AddGroup> { entry ->
                    val args = entry.toRoute<AddGroup>()
                    val vm: GroupsViewModel = hiltViewModel()
                    val addState by vm.addState.collectAsStateWithLifecycle()
                    LaunchedEffect(args.tabName) {
                        val initial = runCatching { AddGroupTab.valueOf(args.tabName) }.getOrDefault(AddGroupTab.CREATE)
                        vm.initAddTab(initial)
                    }
                    LaunchedEffect(vm) {
                        vm.groupOpened.collect { groupId ->
                            navController.navigate(GroupDetails(groupId)) {
                                popUpTo<AddGroup> { inclusive = true }
                            }
                        }
                    }
                    AddGroupScreen(
                        uiState = addState,
                        onTabChange = vm::setAddTab,
                        onNameChange = vm::setGroupName,
                        onDescriptionChange = vm::setGroupDescription,
                        onExpiresChange = vm::setExpires,
                        onInviteCodeChange = vm::setInviteCode,
                        onScanQr = vm::fillSampleQrCode,
                        onCreate = vm::createGroup,
                        onJoin = vm::joinGroup,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable<GroupDetails> { entry ->
                    val args = entry.toRoute<GroupDetails>()
                    val vm: GroupsViewModel = hiltViewModel()
                    val groups by vm.allGroups.collectAsStateWithLifecycle()
                    val trips by vm.allTrips.collectAsStateWithLifecycle()
                    GroupDetailsScreen(
                        group = groups.firstOrNull { it.id == args.groupId },
                        trips = trips,
                        currentUserId = vm.currentUserId,
                        onBack = { navController.popBackStack() },
                        onInvite = {},
                        onStartTrip = { gid -> navController.navigate(NewTrip(gid)) },
                        onOpenLiveMap = {
                            liveVm.selectTrip(trips.firstOrNull {
                                it.groupId == args.groupId && it.status == TripStatus.ACTIVE
                            }?.id)
                            selectTab(WaySyncTab.MAP)
                        },
                        onOpenTripSummary = { tid -> navController.navigate(TripSummary(tid)) },
                        onChangeRole = vm::changeRole,
                        onLeaveGroup = { gid ->
                            vm.leaveGroup(gid) { navController.popBackStack() }
                        },
                        onRefresh = { vm.refreshGroups(args.groupId) },
                    )
                }

                composable<NewTrip> { entry ->
                    val args = entry.toRoute<NewTrip>()
                    val vm: TripsViewModel = hiltViewModel()
                    val uiState by vm.newTripState.collectAsStateWithLifecycle()
                    val groups by vm.groups.collectAsStateWithLifecycle()
                    LaunchedEffect(args.groupId) {
                        vm.initNewTrip(args.groupId)
                    }
                    LaunchedEffect(vm) {
                        vm.navigateToRoutes.collect { tripId ->
                            navController.navigate(RouteOptions(tripId)) {
                                popUpTo<NewTrip> { inclusive = true }
                            }
                        }
                    }
                    NewTripScreen(
                        uiState = uiState,
                        groups = groups,
                        onGroupSelected = vm::selectGroup,
                        onNameChange = vm::setTripName,
                        onOriginChange = vm::setOrigin,
                        onSelectOriginSuggestion = vm::selectOriginSuggestion,
                        onUseCurrentOrigin = vm::useCurrentLocationForOrigin,
                        onDestinationChange = vm::setDestination,
                        onSelectSuggestion = vm::selectPlaceSuggestion,
                        onActivityChange = vm::setActivity,
                        onModeChange = vm::setMode,
                        onSetStartTime = vm::setStartTime,
                        onSeeRouteOptions = vm::createTripAndOpenRoutes,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable<RouteOptions> { entry ->
                    val args = entry.toRoute<RouteOptions>()
                    val vm: TripsViewModel = hiltViewModel()
                    val trips by vm.trips.collectAsStateWithLifecycle()
                    val trip = trips.firstOrNull { it.id == args.tripId }
                    LaunchedEffect(trip?.id) {
                        trip?.let { vm.loadRouteOptions(it.id) }
                    }
                    RouteOptionsScreen(
                        trip = trip,
                        currentUserId = vm.currentUserId,
                        onSwitchMode = { mode -> vm.switchModeOnTrip(args.tripId, mode) },
                        onToggleAvoidTolls = { mode, avoid -> vm.refreshRouteOptions(args.tripId, mode, avoid) },
                        onUseRoute = { routeId ->
                            vm.useRoute(args.tripId, routeId) {
                                liveVm.selectTrip(args.tripId)
                                selectTab(WaySyncTab.MAP)
                            }
                        },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable<TripSummary> { entry ->
                    val args = entry.toRoute<TripSummary>()
                    val vm: TripsViewModel = hiltViewModel()
                    val summary by vm.summary.collectAsStateWithLifecycle()
                    LaunchedEffect(args.tripId) { vm.loadSummary(args.tripId) }
                    TripSummaryScreen(
                        state = summary,
                        onRetry = { vm.loadSummary(args.tripId) },
                        onBack = { navController.popBackStack() },
                        onDone = { navController.popBackStack() },
                    )
                }

                composable<TripHistory> {
                    val vm: TripsViewModel = hiltViewModel()
                    val trips by vm.trips.collectAsStateWithLifecycle()
                    val groups by vm.groups.collectAsStateWithLifecycle()
                    TripHistoryScreen(
                        trips = trips,
                        groups = groups,
                        onBack = { navController.popBackStack() },
                        onTripClick = { tripId -> navController.navigate(TripSummary(tripId)) },
                    )
                }

                composable<MapTab> { entry ->
                    val vm = liveVm
                    val uiState by vm.uiState.collectAsStateWithLifecycle()
                    val navState by vm.navState.collectAsStateWithLifecycle()
                    val tripId = uiState.activeTrip?.id
                    LaunchedEffect(entry, tripId, uiState.activeTrip?.status) {
                        entry.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                            vm.monitorMap(tripId)
                        }
                    }
                    LiveMapScreen(
                        onLocationGranted = vm::permissionGranted,
                        uiState = uiState,
                        onBack = { selectTab(WaySyncTab.HOME) },
                        onOpenRouteOptions = { tid -> navController.navigate(RouteOptions(tid)) },
                        onOpenAddSyncPoint = { tid -> navController.navigate(AddSyncPoint(tid)) },
                        onOpenSyncPointStatus = { tid -> navController.navigate(SyncPointStatus(tid)) },
                        onOpenSendSos = { tid -> navController.navigate(SendSos(tid)) },
                        onOpenReceivedSos = { eid -> navController.navigate(ReceivedSos(eid)) },
                        onPauseOrResume = vm::pauseOrResume,
                        onEndTrip = vm::endTrip,
                        onDismissAlert = vm::dismissAlert,
                        onFocusMemberRoute = vm::focusMemberRoute,
                        onToggleLayers = vm::toggleLayers,
                        onRecenter = vm::recenter,
                        onStartNewTrip = { navController.navigate(NewTrip()) },
                        navState = navState,
                        onStartNavigation = { trip -> vm.startNavigation(trip) },
                        onStopNavigation = vm::stopNavigation,
                        onToggleNavMute = vm::toggleNavMute,
                        onToggleSimulation = vm::toggleSimulation,
                        onDropSyncPoint = { tid, point ->
                            vm.addSyncPoint(tid, "Pinned Stop", point) {}
                        },
                        onClearSosNavigation = vm::clearSosAndResumeTrip,
                        onPinSyncPointAhead = vm::pinSyncPointAhead,
                        onDismissSeparation6km = vm::dismissSeparation6km,
                        onDismissSyncBanner = vm::dismissSyncBanner,
                        onResumeFromSyncPoint = vm::resumeTripFromSyncPoint,
                        onToggleTraffic = vm::toggleTrafficOverlay,
                        onOpenMidTripRoutes = vm::loadMidTripRoutes,
                        onSwitchRoute = vm::switchRouteMidTrip,
                        onCenterOnPoint = vm::focusOnPoint,
                    )
                }

                composable<AddSyncPoint> { entry ->
                    val args = entry.toRoute<AddSyncPoint>()
                    val vm = liveVm
                    val trips by vm.trips.collectAsStateWithLifecycle()
                    val session by vm.sessionState.collectAsStateWithLifecycle()
                    val syncSuggestions by vm.syncPlaceSuggestions.collectAsStateWithLifecycle()
                    AddSyncPointScreen(
                        trip = trips.firstOrNull { it.id == args.tripId },
                        onAddSyncPoint = { name, pt ->
                            vm.addSyncPoint(args.tripId, name, pt) {
                                navController.popBackStack()
                            }
                        },
                        onBack = { navController.popBackStack() },
                        currentLocation = session.lastPoint,
                        suggestions = syncSuggestions,
                        onSearchQuery = vm::searchSyncPlaces,
                        onClearSuggestions = vm::clearSyncPlaceSuggestions,
                    )
                }

                composable<SyncPointStatus> { entry ->
                    val args = entry.toRoute<SyncPointStatus>()
                    val vm = liveVm
                    val trips by vm.trips.collectAsStateWithLifecycle()
                    SyncPointStatusScreen(
                        trip = trips.firstOrNull { it.id == args.tripId },
                        onBack = { navController.popBackStack() },
                        onMarkArrived = { syncPointId, userId ->
                            vm.markArrived(args.tripId, syncPointId, userId)
                        },
                        onAddNextSyncPoint = { tid -> navController.navigate(AddSyncPoint(tid)) },
                    )
                }

                composable<SendSos> { entry ->
                    val args = entry.toRoute<SendSos>()
                    val vm: SafetyViewModel = hiltViewModel()
                    LaunchedEffect(vm) {
                        vm.error.collect { message ->
                            if (message != null) {
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                vm.error.value = null
                            }
                        }
                    }
                    SendSosScreen(
                        onConfirmHold = {
                            vm.sendSos(args.tripId) { eventId ->
                                navController.navigate(SosSent(eventId)) {
                                    popUpTo<SendSos> { inclusive = true }
                                }
                            }
                        },
                        onCancel = { navController.popBackStack() },
                    )
                }

                composable<SosSent> { entry ->
                    val args = entry.toRoute<SosSent>()
                    val vm: SafetyViewModel = hiltViewModel()
                    LaunchedEffect(vm) {
                        vm.error.collect { message ->
                            if (message != null) {
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                vm.error.value = null
                            }
                        }
                    }
                    val events by vm.sosEvents.collectAsStateWithLifecycle()
                    val trips by vm.trips.collectAsStateWithLifecycle()
                    val event = events.firstOrNull { it.id == args.eventId }
                    val trip = trips.firstOrNull { it.id == event?.tripId }
                    SosSentScreen(
                        event = event,
                        trip = trip,
                        contacts = vm.emergencyContacts,
                        onResolve = {
                            vm.resolveSos(args.eventId) { navController.popBackStack() }
                        },
                    )
                }

                composable<ReceivedSos> { entry ->
                    val args = entry.toRoute<ReceivedSos>()
                    val vm: SafetyViewModel = hiltViewModel()
                    LaunchedEffect(vm) {
                        vm.error.collect { message ->
                            if (message != null) {
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                vm.error.value = null
                            }
                        }
                    }
                    val events by vm.sosEvents.collectAsStateWithLifecycle()
                    val trips by vm.trips.collectAsStateWithLifecycle()
                    val event = events.firstOrNull { it.id == args.eventId }
                    val trip = trips.firstOrNull { it.id == event?.tripId }
                    LaunchedEffect(event?.status) {
                        if (event?.status == SosStatus.RESOLVED && navController.currentBackStackEntry == entry) {
                            if (!navController.popBackStack()) selectTab(WaySyncTab.HOME)
                        }
                    }
                    ReceivedSosScreen(
                        event = event,
                        trip = trip,
                        currentUserId = vm.currentUserId,
                        onAcknowledge = {
                            vm.acknowledgeSos(args.eventId) { navController.popBackStack() }
                        },
                        onNavigateToMember = { target ->
                            if (trip != null) {
                                vm.acknowledgeSos(args.eventId) {}
                                navController.popBackStack()
                                vm.navigateToMember(trip, target)
                                selectTab(WaySyncTab.MAP)
                            }
                        },
                    )
                }

                composable<ProfileTab> {
                    val vm: ProfileViewModel = hiltViewModel()
                    val uiState by vm.profileState.collectAsStateWithLifecycle()
                    ProfileScreen(
                        uiState = uiState,
                        onEditProfile = { navController.navigate(EditProfile) },
                        onOpenHistory = { navController.navigate(TripHistory) },
                        onOpenPrivacy = { navController.navigate(PrivacyLocation) },
                        onOpenNotifications = { navController.navigate(Notifications) },
                        onSaveEmergencyContact = vm::saveEmergencyContact,
                        onSignOut = {
                            vm.signOut {
                                navController.navigate(AuthGraph) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        },
                        modifier = Modifier.statusBarsPadding(),
                    )
                }

                composable<PrivacyLocation> {
                    val vm: ProfileViewModel = hiltViewModel()
                    val settings by vm.settings.collectAsStateWithLifecycle()
                    PrivacyLocationScreen(
                        settings = settings,
                        onUpdateSettings = vm::updateSettings,
                        onDeleteHistory = vm::clearHistoryRetention,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = isSlowLoading,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 8.dp),
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = WaySyncColors.PrimaryTint,
                    border = androidx.compose.foundation.BorderStroke(1.dp, WaySyncColors.Primary.copy(alpha = 0.35f)),
                    shadowElevation = 3.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = WaySyncColors.Primary,
                        )
                        Text(
                            text = "Connecting to cloud server...",
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.Primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectAuthNavigation(
    vm: AuthViewModel,
    navController: androidx.navigation.NavHostController,
) {
    LaunchedEffect(vm) {
        vm.navigation.collect { step ->
            when (step) {
                AuthStep.OTP -> navController.navigate(VerifyOtp) { launchSingleTop = true }
                AuthStep.PROFILE -> navController.navigate(AuthProfileSetup) { launchSingleTop = true }
                AuthStep.HOME -> navController.navigate(HomeTab) {
                    popUpTo<AuthGraph> { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }
}

@dagger.hilt.android.lifecycle.HiltViewModel
class NavSessionViewModel @javax.inject.Inject constructor(
    val navigationEngine: TurnByTurnNavigationEngine,
    val networkStatusTracker: com.waysync.app.core.network.NetworkStatusTracker,
) : androidx.lifecycle.ViewModel()
