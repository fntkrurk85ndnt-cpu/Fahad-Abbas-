package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveConversation
import com.example.data.Channel
import com.example.data.ChatMessageUi
import com.example.data.ConversationKind
import com.example.data.DirectChat
import com.example.data.MetaChatRepository
import com.example.data.PrivateUser
import com.example.data.PublicProfile
import com.example.data.TypingState
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MetaViewModel(
    private val repository: MetaChatRepository,
    val currentUserId: String,
    val authEmail: String,
    val authDisplayName: String,
    val authPhotoUrl: String?
) : ViewModel() {

    private fun <T> Flow<T>.asUiState(tag: String, errorFallback: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "$tag error", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: errorFallback))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val privateUserState: StateFlow<UiState<PrivateUser?>> =
        repository.observePrivateUser(currentUserId)
            .asUiState("PrivateUser", "Failed to load your profile")

    val publicProfilesState: StateFlow<UiState<List<PublicProfile>>> =
        repository.observePublicProfiles()
            .asUiState("PublicProfiles", "Failed to load people directory")

    val channelsState: StateFlow<UiState<List<Channel>>> =
        repository.observeChannels()
            .asUiState("Channels", "Failed to load community rooms")

    val directChatsState: StateFlow<UiState<List<DirectChat>>> =
        repository.observeDirectChats(currentUserId)
            .asUiState("DirectChats", "Failed to load direct messages")

    private val _activeConversation = MutableStateFlow<ActiveConversation?>(null)
    val activeConversation: StateFlow<ActiveConversation?> = _activeConversation.asStateFlow()

    val activeMessagesState: StateFlow<UiState<List<ChatMessageUi>>> =
        _activeConversation.flatMapLatest { conv ->
            if (conv == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                val stream = if (conv.kind == ConversationKind.CHANNEL) {
                    repository.observeChannelMessages(conv.id)
                } else {
                    repository.observeDirectMessages(conv.id, currentUserId)
                }
                stream.map<List<ChatMessageUi>, UiState<List<ChatMessageUi>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Messages error", rootError)
                        emit(UiState.Error(rootError.localizedMessage ?: "Failed to load messages"))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val activeTypingState: StateFlow<List<TypingState>> =
        _activeConversation.flatMapLatest { conv ->
            if (conv == null) {
                flowOf(emptyList())
            } else {
                val stream = if (conv.kind == ConversationKind.CHANNEL) {
                    repository.observeChannelTyping(conv.id)
                } else {
                    repository.observeDirectTyping(conv.id, currentUserId)
                }
                stream.catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(emptyList())
                }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private var typingClearJob: Job? = null
    private var starterSeeded = false

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun ensureStarterChannels(displayName: String) {
        if (starterSeeded) return
        starterSeeded = true
        viewModelScope.launch {
            repository.ensureStarterChannelsIfNeeded(displayName)
        }
    }

    fun openChannel(channelId: String) {
        _activeConversation.value = ActiveConversation(ConversationKind.CHANNEL, channelId)
    }

    fun openDirectChat(chatId: String) {
        _activeConversation.value = ActiveConversation(ConversationKind.DIRECT, chatId)
    }

    fun closeConversation() {
        val current = _activeConversation.value
        val profile = (privateUserState.value as? UiState.Success)?.data
        if (current != null && profile != null) {
            typingClearJob?.cancel()
            viewModelScope.launch {
                val members = resolveMemberUids(current)
                repository.setTypingState(current.kind, current.id, members, profile.displayName, false)
            }
        }
        _activeConversation.value = null
    }

    fun saveOnboardingProfile(
        countryCode: String,
        phoneNumber: String,
        displayName: String,
        username: String,
        bio: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveOnboardingProfile(
                email = authEmail,
                countryCode = countryCode,
                phoneNumber = phoneNumber,
                displayName = displayName,
                username = username,
                bio = bio,
                photoUrl = authPhotoUrl
            )
            _isBusy.value = false
            result.onSuccess {
                ensureStarterChannels(displayName)
            }.onFailure { e ->
                _bannerMessage.value = e.localizedMessage ?: "Could not save profile"
            }
        }
    }

    fun updateProfile(
        countryCode: String,
        phoneNumber: String,
        displayName: String,
        username: String,
        bio: String,
        statusLabel: String,
        online: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateProfile(
                countryCode = countryCode,
                phoneNumber = phoneNumber,
                displayName = displayName,
                username = username,
                bio = bio,
                statusLabel = statusLabel,
                online = online
            )
            _isBusy.value = false
            result.onSuccess {
                _bannerMessage.value = "Profile updated"
            }.onFailure { e ->
                _bannerMessage.value = e.localizedMessage ?: "Could not update profile"
            }
        }
    }

    fun createChannel(name: String, description: String, topic: String, emoji: String, onCreated: (String) -> Unit) {
        val user = (privateUserState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createChannel(name, description, topic, emoji, user.displayName)
            _isBusy.value = false
            result.onSuccess { newId ->
                openChannel(newId)
                onCreated(newId)
            }.onFailure { e ->
                _bannerMessage.value = e.localizedMessage ?: "Failed to create room"
            }
        }
    }

    fun startDirectChat(other: PublicProfile, onReady: (String) -> Unit) {
        val me = (privateUserState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.getOrCreateDirectChat(me, other)
            _isBusy.value = false
            result.onSuccess { chatId ->
                openDirectChat(chatId)
                onReady(chatId)
            }.onFailure { e ->
                _bannerMessage.value = e.localizedMessage ?: "Failed to start direct chat"
            }
        }
    }

    fun sendMessage(
        text: String,
        imageBase64: String? = null,
        replyTo: ChatMessageUi? = null,
        pollQuestion: String? = null,
        pollOptions: List<String> = emptyList()
    ) {
        val conv = _activeConversation.value ?: return
        val sender = (privateUserState.value as? UiState.Success)?.data ?: return
        val members = resolveMemberUids(conv)
        viewModelScope.launch {
            typingClearJob?.cancel()
            repository.setTypingState(conv.kind, conv.id, members, sender.displayName, false)
            val result = repository.sendMessage(
                kind = conv.kind,
                conversationId = conv.id,
                memberUids = members,
                sender = sender,
                text = text,
                imageBase64 = imageBase64,
                replyTo = replyTo,
                pollQuestion = pollQuestion,
                pollOptions = pollOptions
            )
            result.onFailure { e ->
                _bannerMessage.value = e.localizedMessage ?: "Failed to send message"
            }
        }
    }

    fun editMessage(messageId: String, newText: String) {
        val conv = _activeConversation.value ?: return
        viewModelScope.launch {
            repository.editMessage(conv.kind, conv.id, messageId, newText)
                .onFailure { e -> _bannerMessage.value = e.localizedMessage ?: "Failed to edit message" }
        }
    }

    fun deleteMessage(messageId: String) {
        val conv = _activeConversation.value ?: return
        viewModelScope.launch {
            repository.deleteMessage(conv.kind, conv.id, messageId)
                .onFailure { e -> _bannerMessage.value = e.localizedMessage ?: "Failed to delete message" }
        }
    }

    fun toggleReaction(message: ChatMessageUi, emoji: String) {
        val conv = _activeConversation.value ?: return
        viewModelScope.launch {
            repository.toggleReaction(conv.kind, conv.id, message.id, emoji, message.reactions)
                .onFailure { e -> _bannerMessage.value = e.localizedMessage ?: "Failed to react" }
        }
    }

    fun voteOnPoll(messageId: String, optionIndex: Int) {
        val conv = _activeConversation.value ?: return
        viewModelScope.launch {
            repository.voteOnPoll(conv.kind, conv.id, messageId, optionIndex)
                .onFailure { e -> _bannerMessage.value = e.localizedMessage ?: "Failed to vote" }
        }
    }

    fun pinMessage(messageText: String?) {
        val conv = _activeConversation.value ?: return
        val me = (privateUserState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.pinMessage(conv.kind, conv.id, messageText, me.displayName)
                .onFailure { e -> _bannerMessage.value = e.localizedMessage ?: "Failed to update pin" }
        }
    }

    fun onTypingChanged(isTypingNow: Boolean) {
        val conv = _activeConversation.value ?: return
        val me = (privateUserState.value as? UiState.Success)?.data ?: return
        val members = resolveMemberUids(conv)

        typingClearJob?.cancel()
        if (!isTypingNow) {
            viewModelScope.launch {
                repository.setTypingState(conv.kind, conv.id, members, me.displayName, false)
            }
            return
        }

        viewModelScope.launch {
            repository.setTypingState(conv.kind, conv.id, members, me.displayName, true)
        }
        typingClearJob = viewModelScope.launch {
            delay(3200L)
            repository.setTypingState(conv.kind, conv.id, members, me.displayName, false)
        }
    }

    private fun resolveMemberUids(conv: ActiveConversation): List<String> {
        if (conv.kind == ConversationKind.CHANNEL) return emptyList()
        val chats = (directChatsState.value as? UiState.Success)?.data.orEmpty()
        return chats.firstOrNull { it.id == conv.id }?.memberUids ?: emptyList()
    }

    private companion object {
        const val TAG = "MetaViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
