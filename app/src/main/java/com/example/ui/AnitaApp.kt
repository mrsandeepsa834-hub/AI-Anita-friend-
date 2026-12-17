package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.AnitaAiService
import com.example.data.AnitaRepository
import com.example.firebase.authStateFlow
import com.example.firebase.signOut
import com.example.ui.auth.AuthScreen
import com.example.ui.camera.CameraCheckScreen
import com.example.ui.chat.ChatScreen
import com.example.ui.mood.MoodTrackerScreen
import com.example.ui.settings.SettingsDialog
import com.example.ui.studio.StudioScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_ANITA_CHAT = "anita_chat"
const val ROUTE_MOOD_TRACKER = "mood_tracker"
const val ROUTE_CAMERA_CHECK = "camera_check"
const val ROUTE_MEDIA_STUDIO = "media_studio"

private enum class AnitaDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    CHAT(
        route = ROUTE_ANITA_CHAT,
        label = "Anita",
        selectedIcon = Icons.Filled.Forum,
        unselectedIcon = Icons.Outlined.Forum,
        testTag = "nav_anita_chat"
    ),
    MOODS(
        route = ROUTE_MOOD_TRACKER,
        label = "Moods",
        selectedIcon = Icons.Filled.Favorite,
        unselectedIcon = Icons.Outlined.FavoriteBorder,
        testTag = "nav_mood_tracker"
    ),
    CAMERA(
        route = ROUTE_CAMERA_CHECK,
        label = "Camera",
        selectedIcon = Icons.Filled.CameraAlt,
        unselectedIcon = Icons.Outlined.CameraAlt,
        testTag = "nav_camera_check"
    ),
    STUDIO(
        route = ROUTE_MEDIA_STUDIO,
        label = "Studio",
        selectedIcon = Icons.Filled.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_media_studio"
    )
}

@Composable
fun AnitaApp(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedAnitaShell(
                currentUserId = user.uid,
                initialDisplayName = user.displayName ?: "Friend",
                userEmail = user.email
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedAnitaShell(
    currentUserId: String,
    initialDisplayName: String,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: AnitaViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                AnitaViewModel(
                    repository = AnitaRepository(db),
                    aiService = AnitaAiService(),
                    currentUserId = currentUserId,
                    initialDisplayName = initialDisplayName
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val moodsState by viewModel.moodsState.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val isAnitaThinking by viewModel.isAnitaThinking.collectAsStateWithLifecycle()
    val lastSuggestedAction by viewModel.lastSuggestedAction.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()
    val cameraState by viewModel.cameraState.collectAsStateWithLifecycle()
    val sourcePhoto by viewModel.sourcePhoto.collectAsStateWithLifecycle()
    val photoEditState by viewModel.photoEditState.collectAsStateWithLifecycle()
    val videoStudioState by viewModel.videoStudioState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_ANITA_CHAT

    val snackbarHostState = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(chatError) {
        val err = chatError
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            viewModel.clearChatError()
        }
    }

    LaunchedEffect(statusToast) {
        val msg = statusToast
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusToast()
        }
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = "Anita",
                            style = MaterialTheme.typography.headlineSmall
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("open_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = "Anita preferences and account"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        AnitaDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        AnitaDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_ANITA_CHAT,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(ROUTE_ANITA_CHAT) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                ChatScreen(
                                    profileState = profileState,
                                    messagesState = messagesState,
                                    isAnitaThinking = isAnitaThinking,
                                    lastSuggestedAction = lastSuggestedAction,
                                    onSendMessage = { viewModel.sendChatMessage(it) },
                                    onOpenCameraCheck = { navigateTo(ROUTE_CAMERA_CHECK) }
                                )
                            }
                        }

                        composable(ROUTE_MOOD_TRACKER) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                MoodTrackerScreen(
                                    profileState = profileState,
                                    moodsState = moodsState,
                                    memoriesState = memoriesState,
                                    isProcessing = isAnitaThinking,
                                    onLogManualMood = { emotion, intensity, note ->
                                        viewModel.logManualMood(emotion, intensity, note)
                                    },
                                    onDeleteMoodEntry = { viewModel.deleteMoodEntry(it) },
                                    onAddMemory = { title, cat -> viewModel.addMemory(title, cat) },
                                    onDeleteMemory = { viewModel.deleteMemory(it) }
                                )
                            }
                        }

                        composable(ROUTE_CAMERA_CHECK) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                CameraCheckScreen(
                                    cameraState = cameraState,
                                    onAnalyzeBitmap = { bmp, note ->
                                        viewModel.analyzeCameraBitmap(bmp, note)
                                    },
                                    onReset = { viewModel.resetCameraCheck() },
                                    onShareToChat = { res ->
                                        viewModel.shareCameraCheckToChat(res)
                                        navigateTo(ROUTE_ANITA_CHAT)
                                    }
                                )
                            }
                        }

                        composable(ROUTE_MEDIA_STUDIO) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                StudioScreen(
                                    sourcePhoto = sourcePhoto,
                                    photoEditState = photoEditState,
                                    videoStudioState = videoStudioState,
                                    onLoadPhoto = { uri -> viewModel.loadPhotoForEditing(context, uri) },
                                    onEditPhoto = { prompt -> viewModel.editPhoto(prompt) },
                                    onSavePhoto = { bmp -> viewModel.saveEditedPhoto(context, bmp) },
                                    onSharePhoto = { bmp -> viewModel.shareEditedPhoto(context, bmp) },
                                    onLoadVideo = { uri -> viewModel.loadVideoForEditing(context, uri) },
                                    onAnalyzeVideo = { goal -> viewModel.analyzeVideoWithAnita(goal) },
                                    onSelectVideoFilter = { filter -> viewModel.updateVideoFilter(filter) },
                                    onUpdateTrimRange = { s, e -> viewModel.updateVideoTrimRange(s, e) },
                                    onExportTrimmedVideo = { viewModel.exportTrimmedVideo(context) },
                                    onShareExportedVideo = { viewModel.shareExportedVideo(context) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        val profile = (profileState as? UiState.Success)?.data
        SettingsDialog(
            profile = profile,
            userEmail = userEmail,
            onDismiss = { showSettings = false },
            onSavePreferences = { name, lang, tone ->
                viewModel.updatePreferences(name, lang, tone)
            },
            onClearChat = { viewModel.clearChatHistory() },
            onSignOut = {
                signOut(credentialManager = credentialManager, scope = scope)
            }
        )
    }
}
