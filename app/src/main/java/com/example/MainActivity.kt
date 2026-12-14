package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.Channel
import com.example.data.ConversationKind
import com.example.data.DirectChat
import com.example.data.MetaChatRepository
import com.example.data.PrivateUser
import com.example.data.PublicProfile
import com.example.data.ThemeMode
import com.example.data.ThemePreferences
import com.example.data.UiState
import com.example.data.authStateFlow
import com.example.data.signOut
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorStatePanel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatRoomScreen
import com.example.ui.screens.ChatsInboxTab
import com.example.ui.screens.CreateRoomDialog
import com.example.ui.screens.PeopleDirectoryTab
import com.example.ui.screens.PhoneOnboardingScreen
import com.example.ui.screens.ProfileTab
import com.example.ui.screens.RoomsExplorerTab
import com.example.ui.theme.MetaTheme
import com.example.viewmodel.MetaViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class MainTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CHATS(R.string.nav_chats, Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    ROOMS(R.string.nav_rooms, Icons.Filled.Groups, Icons.Outlined.Groups),
    PEOPLE(R.string.nav_people, Icons.Filled.People, Icons.Outlined.PeopleOutline),
    PROFILE(R.string.nav_profile, Icons.Filled.Person, Icons.Outlined.PersonOutline)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val themePrefs = ThemePreferences(applicationContext)

        setContent {
            val themeMode by themePrefs.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val scope = rememberCoroutineScope()

            MetaTheme(darkTheme = darkTheme) {
                AppNavigation(
                    themeMode = themeMode,
                    onThemeChange = { newMode ->
                        scope.launch { themePrefs.setThemeMode(newMode) }
                    }
                )
            }
        }
    }
}

@Composable
private fun AppNavigation(
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    auth: FirebaseAuth = Firebase.auth
) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedMetaSession(
                firebaseUser = user,
                themeMode = themeMode,
                onThemeChange = onThemeChange
            )
        }
    }
}

@Composable
private fun AuthenticatedMetaSession(
    firebaseUser: FirebaseUser,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MetaViewModel = viewModel(
        key = firebaseUser.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val email = firebaseUser.email?.takeIf { it.isNotBlank() }
                    ?: "${firebaseUser.uid.take(8)}@gmail.com"
                val name = firebaseUser.displayName?.takeIf { it.isNotBlank() } ?: "Meta User"
                val photo = firebaseUser.photoUrl?.toString()
                MetaViewModel(
                    repository = MetaChatRepository(db),
                    currentUserId = firebaseUser.uid,
                    authEmail = email,
                    authDisplayName = name,
                    authPhotoUrl = photo
                )
            }
        }
    )

    val privateUserState by viewModel.privateUserState.collectAsStateWithLifecycle()
    val publicProfilesState by viewModel.publicProfilesState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val directChatsState by viewModel.directChatsState.collectAsStateWithLifecycle()
    val activeConversation by viewModel.activeConversation.collectAsStateWithLifecycle()
    val activeMessagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val activeTypingUsers by viewModel.activeTypingState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val performSignOut: () -> Unit = {
        viewModel.closeConversation()
        signOut(credentialManager = credentialManager, scope = scope)
    }

    when (val state = privateUserState) {
        is UiState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }

        is UiState.Error -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                ErrorStatePanel(
                    message = state.message,
                    onRetry = performSignOut
                )
            }
        }

        is UiState.Success -> {
            val privateUser = state.data
            if (privateUser == null) {
                PhoneOnboardingScreen(
                    email = viewModel.authEmail,
                    initialDisplayName = viewModel.authDisplayName,
                    photoUrl = viewModel.authPhotoUrl,
                    isBusy = isBusy,
                    errorBanner = bannerMessage,
                    onSaveProfile = { code, phone, name, handle, bio ->
                        viewModel.saveOnboardingProfile(code, phone, name, handle, bio)
                    },
                    onSignOut = performSignOut
                )
            } else {
                LaunchedEffect(privateUser.userId) {
                    viewModel.ensureStarterChannels(privateUser.displayName)
                }

                val myPublicProfile = (publicProfilesState as? UiState.Success)?.data
                    ?.firstOrNull { it.userId == privateUser.userId }

                MetaMainShell(
                    privateUser = privateUser,
                    myPublicProfile = myPublicProfile,
                    publicProfilesState = publicProfilesState,
                    channelsState = channelsState,
                    directChatsState = directChatsState,
                    activeConversation = activeConversation,
                    activeMessagesState = activeMessagesState,
                    activeTypingUsers = activeTypingUsers,
                    themeMode = themeMode,
                    isBusy = isBusy,
                    snackbarHostState = snackbarHostState,
                    viewModel = viewModel,
                    onThemeChange = onThemeChange,
                    onSignOut = performSignOut
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MetaMainShell(
    privateUser: PrivateUser,
    myPublicProfile: PublicProfile?,
    publicProfilesState: UiState<List<PublicProfile>>,
    channelsState: UiState<List<Channel>>,
    directChatsState: UiState<List<DirectChat>>,
    activeConversation: com.example.data.ActiveConversation?,
    activeMessagesState: UiState<List<com.example.data.ChatMessageUi>>,
    activeTypingUsers: List<com.example.data.TypingState>,
    themeMode: ThemeMode,
    isBusy: Boolean,
    snackbarHostState: SnackbarHostState,
    viewModel: MetaViewModel,
    onThemeChange: (ThemeMode) -> Unit,
    onSignOut: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(MainTab.CHATS) }
    var showCreateRoomDialog by remember { mutableStateOf(false) }

    val channels = (channelsState as? UiState.Success)?.data.orEmpty()
    val directs = (directChatsState as? UiState.Success)?.data.orEmpty()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedLayout = maxWidth >= 840.dp

        if (!isExpandedLayout && activeConversation != null) {
            BackHandler { viewModel.closeConversation() }

            ConversationDetailPane(
                activeConversation = activeConversation,
                channels = channels,
                directChats = directs,
                currentUserId = privateUser.userId,
                messagesState = activeMessagesState,
                typingUsers = activeTypingUsers,
                showBackButton = true,
                onBack = { viewModel.closeConversation() },
                viewModel = viewModel
            )
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_meta_icon_1797172262653),
                                    contentDescription = "Meta icon",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    )
                },
                bottomBar = {
                    if (!isExpandedLayout) {
                        NavigationBar {
                            MainTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isExpandedLayout) {
                        NavigationRail {
                            MainTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }

                    val listModifier = if (isExpandedLayout) {
                        Modifier
                            .width(380.dp)
                            .fillMaxHeight()
                    } else {
                        Modifier.fillMaxSize()
                    }

                    Box(modifier = listModifier) {
                        when (selectedTab) {
                            MainTab.CHATS -> ChatsInboxTab(
                                currentUserId = privateUser.userId,
                                channelsState = channelsState,
                                directChatsState = directChatsState,
                                selectedConversationId = activeConversation?.let { "${it.kind.name}:${it.id}" },
                                onOpenChannel = { ch -> viewModel.openChannel(ch.id) },
                                onOpenDirectChat = { dm -> viewModel.openDirectChat(dm.id) },
                                onCreateRoomClick = { showCreateRoomDialog = true },
                                onGoToPeople = { selectedTab = MainTab.PEOPLE }
                            )

                            MainTab.ROOMS -> RoomsExplorerTab(
                                channelsState = channelsState,
                                onOpenChannel = { ch -> viewModel.openChannel(ch.id) },
                                onCreateRoomClick = { showCreateRoomDialog = true }
                            )

                            MainTab.PEOPLE -> PeopleDirectoryTab(
                                currentUserId = privateUser.userId,
                                profilesState = publicProfilesState,
                                onMessageUser = { person ->
                                    viewModel.startDirectChat(person) { }
                                }
                            )

                            MainTab.PROFILE -> ProfileTab(
                                privateUser = privateUser,
                                publicProfile = myPublicProfile,
                                themeMode = themeMode,
                                isBusy = isBusy,
                                onThemeChange = onThemeChange,
                                onUpdateProfile = { code, phone, name, handle, bio, status, online ->
                                    viewModel.updateProfile(code, phone, name, handle, bio, status, online)
                                },
                                onSignOut = onSignOut
                            )
                        }
                    }

                    if (isExpandedLayout) {
                        VerticalDivider()
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            if (activeConversation == null) {
                                EmptyStatePanel(
                                    icon = Icons.Filled.ChatBubble,
                                    title = "Select a room or chat",
                                    subtitle = "Pick a conversation on the left or message someone from People.",
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            } else {
                                ConversationDetailPane(
                                    activeConversation = activeConversation,
                                    channels = channels,
                                    directChats = directs,
                                    currentUserId = privateUser.userId,
                                    messagesState = activeMessagesState,
                                    typingUsers = activeTypingUsers,
                                    showBackButton = false,
                                    onBack = { viewModel.closeConversation() },
                                    viewModel = viewModel
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateRoomDialog) {
        CreateRoomDialog(
            isBusy = isBusy,
            onDismiss = { showCreateRoomDialog = false },
            onCreate = { name, desc, topic, emoji ->
                viewModel.createChannel(name, desc, topic, emoji) {
                    showCreateRoomDialog = false
                }
            }
        )
    }
}

@Composable
private fun ConversationDetailPane(
    activeConversation: com.example.data.ActiveConversation,
    channels: List<Channel>,
    directChats: List<com.example.data.DirectChat>,
    currentUserId: String,
    messagesState: UiState<List<com.example.data.ChatMessageUi>>,
    typingUsers: List<com.example.data.TypingState>,
    showBackButton: Boolean,
    onBack: () -> Unit,
    viewModel: MetaViewModel
) {
    val isDirect = activeConversation.kind == ConversationKind.DIRECT
    val channel = if (!isDirect) channels.firstOrNull { it.id == activeConversation.id } else null
    val direct = if (isDirect) directChats.firstOrNull { it.id == activeConversation.id } else null

    val title = when {
        channel != null -> channel.name
        direct != null -> direct.partnerName(currentUserId)
        else -> "Chat"
    }
    val subtitle = when {
        channel != null -> "${channel.topic} • Public Room"
        direct != null -> "@${direct.partnerUsername(currentUserId).ifBlank { "direct" }} • Direct Message"
        else -> ""
    }
    val photoUrl = direct?.partnerPhotoUrl(currentUserId)
    val emoji = channel?.iconEmoji
    val pinnedText = channel?.pinnedMessageText ?: direct?.pinnedMessageText
    val pinnedBy = channel?.pinnedByName ?: direct?.pinnedByName

    DisposableEffect(activeConversation.id) {
        onDispose { viewModel.onTypingChanged(false) }
    }

    ChatRoomScreen(
        title = title,
        subtitle = subtitle,
        photoUrl = photoUrl,
        emojiOverride = emoji,
        isDirectChat = isDirect,
        pinnedMessageText = pinnedText,
        pinnedByName = pinnedBy,
        currentUserId = currentUserId,
        messagesState = messagesState,
        typingUsers = typingUsers,
        showBackButton = showBackButton,
        onBack = onBack,
        onSendMessage = { text, img, replyTo, pollQ, pollOpts ->
            viewModel.sendMessage(text, img, replyTo, pollQ, pollOpts)
        },
        onEditMessage = { id, newText -> viewModel.editMessage(id, newText) },
        onDeleteMessage = { id -> viewModel.deleteMessage(id) },
        onToggleReaction = { msg, rEmoji -> viewModel.toggleReaction(msg, rEmoji) },
        onVotePoll = { id, idx -> viewModel.voteOnPoll(id, idx) },
        onPinMessage = { txt -> viewModel.pinMessage(txt) },
        onTypingChanged = { typing -> viewModel.onTypingChanged(typing) }
    )
}
