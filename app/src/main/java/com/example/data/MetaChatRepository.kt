package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MetaChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun handleFlowError(error: Throwable, op: OperationType, path: String, expectedUid: String): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val toLog = firestoreError ?: (error as? Exception)
        if (toLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(toLog, op, path)
        }
        throw error
    }

    fun observePrivateUser(userId: String): Flow<PrivateUser?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user private profile read." }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(PrivateUser::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { e -> handleFlowError(e, OperationType.GET, path, uid) }
        )
    }

    fun observePublicProfiles(): Flow<List<PublicProfile>> = flow {
        val uid = requireUserId()
        val path = "public_profiles"
        emitAll(
            db.collection("public_profiles")
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<PublicProfile> { it.online }
                                .thenBy { it.displayName.lowercase() }
                        )
                }
                .catch { e -> handleFlowError(e, OperationType.LIST, path, uid) }
        )
    }

    fun observeChannels(): Flow<List<Channel>> = flow {
        val uid = requireUserId()
        val path = "channels"
        emitAll(
            db.collection("channels")
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Channel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.lastMessageAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { e -> handleFlowError(e, OperationType.LIST, path, uid) }
        )
    }

    fun observeDirectChats(userId: String): Flow<List<DirectChat>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user chat list read." }
        val path = "chats"
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DirectChat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.lastMessageAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { e -> handleFlowError(e, OperationType.LIST, path, uid) }
        )
    }

    fun observeChannelMessages(channelId: String): Flow<List<ChatMessageUi>> = flow {
        val uid = requireUserId()
        val path = "channels/$channelId/messages"
        emitAll(
            db.collection("channels").document(channelId).collection("messages")
                .whereEqualTo("channelVisibility", "public")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChannelMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                        .map { it.toUi() }
                }
                .catch { e -> handleFlowError(e, OperationType.LIST, path, uid) }
        )
    }

    fun observeDirectMessages(chatId: String, userId: String): Flow<List<ChatMessageUi>> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DirectMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                        .map { it.toUi() }
                }
                .catch { e -> handleFlowError(e, OperationType.LIST, path, uid) }
        )
    }

    fun observeChannelTyping(channelId: String): Flow<List<TypingState>> = flow {
        val uid = requireUserId()
        val path = "channels/$channelId/typing"
        emitAll(
            db.collection("channels").document(channelId).collection("typing")
                .whereEqualTo("channelVisibility", "public")
                .snapshots()
                .map { snap ->
                    snap.toObjects(TypingState::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.typing && it.userId != uid }
                }
                .catch { e -> handleFlowError(e, OperationType.LIST, path, uid) }
        )
    }

    fun observeDirectTyping(chatId: String, userId: String): Flow<List<TypingState>> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId/typing"
        emitAll(
            db.collection("chats").document(chatId).collection("typing")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(TypingState::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.typing && it.userId != uid }
                }
                .catch { e -> handleFlowError(e, OperationType.LIST, path, uid) }
        )
    }

    suspend fun saveOnboardingProfile(
        email: String,
        countryCode: String,
        phoneNumber: String,
        displayName: String,
        username: String,
        bio: String,
        photoUrl: String?
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        return try {
            val activeUid = requireUserId()
            val cleanEmail = email.trim().take(120)
            val cleanCode = countryCode.trim().take(8)
            val cleanPhone = phoneNumber.trim().filter { it.isDigit() || it == '-' || it == ' ' }.trim().take(20)
            val cleanName = displayName.trim().take(50)
            val cleanUsername = username.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "").take(30)
            val cleanBio = bio.trim().take(160)
            val cleanPhoto = photoUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() }

            require(cleanEmail.length >= 3) { "Valid Google Gmail is required." }
            require(cleanPhone.length in 5..20) { "Enter a valid phone number (5-20 digits)." }
            require(cleanName.isNotEmpty()) { "Display name is required." }
            require(cleanUsername.length in 3..30) { "Username must be 3-30 characters." }

            val batch = db.batch()
            val privateRef = db.collection("users").document(activeUid)
            val publicRef = db.collection("public_profiles").document(activeUid)

            val privatePayload = mapOf(
                "userId" to activeUid,
                "email" to cleanEmail,
                "countryCode" to cleanCode,
                "phoneNumber" to cleanPhone,
                "displayName" to cleanName,
                "username" to cleanUsername,
                "bio" to cleanBio,
                "statusLabel" to "Available",
                "photoUrl" to cleanPhoto,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val publicPayload = mapOf(
                "userId" to activeUid,
                "displayName" to cleanName,
                "username" to cleanUsername,
                "bio" to cleanBio,
                "statusLabel" to "Available",
                "photoUrl" to cleanPhoto,
                "discoverable" to true,
                "online" to true,
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            batch.set(privateRef, privatePayload)
            batch.set(publicRef, publicPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        countryCode: String,
        phoneNumber: String,
        displayName: String,
        username: String,
        bio: String,
        statusLabel: String,
        online: Boolean
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        return try {
            val activeUid = requireUserId()
            val cleanCode = countryCode.trim().take(8)
            val cleanPhone = phoneNumber.trim().filter { it.isDigit() || it == '-' || it == ' ' }.trim().take(20)
            val cleanName = displayName.trim().take(50)
            val cleanUsername = username.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "").take(30)
            val cleanBio = bio.trim().take(160)
            val cleanStatus = statusLabel.trim().take(40).ifBlank { "Available" }

            require(cleanPhone.length in 5..20) { "Enter a valid phone number (5-20 digits)." }
            require(cleanName.isNotEmpty()) { "Display name is required." }
            require(cleanUsername.length in 3..30) { "Username must be 3-30 characters." }

            val batch = db.batch()
            batch.update(
                db.collection("users").document(activeUid),
                mapOf(
                    "countryCode" to cleanCode,
                    "phoneNumber" to cleanPhone,
                    "displayName" to cleanName,
                    "username" to cleanUsername,
                    "bio" to cleanBio,
                    "statusLabel" to cleanStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("public_profiles").document(activeUid),
                mapOf(
                    "displayName" to cleanName,
                    "username" to cleanUsername,
                    "bio" to cleanBio,
                    "statusLabel" to cleanStatus,
                    "online" to online,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun ensureStarterChannelsIfNeeded(creatorName: String): Result<Unit> {
        val path = "channels"
        return try {
            val uid = requireUserId()
            val existing = db.collection("channels")
                .whereEqualTo("visibility", "public")
                .limit(1)
                .get()
                .await()
            if (!existing.isEmpty) return Result.success(Unit)

            val cleanCreator = creatorName.trim().take(50).ifBlank { "Meta Community" }
            val starters = listOf(
                Triple("general_lounge", "General Lounge", "💬") to ("Hangout" to "Open room where anyone on Meta can say hello and chat."),
                Triple("tech_builders", "Tech & Ideas", "🚀") to ("Technology" to "Share apps, gadgets, coding tips, and creative projects."),
                Triple("chill_music", "Chill & Music", "🎧") to ("Lifestyle" to "Late-night vibes, playlists, movies, and casual banter.")
            )
            val batch = db.batch()
            for ((meta, details) in starters) {
                val (docId, name, emoji) = meta
                val (topic, desc) = details
                val ref = db.collection("channels").document(docId)
                batch.set(
                    ref,
                    mapOf(
                        "name" to name,
                        "description" to desc,
                        "topic" to topic,
                        "iconEmoji" to emoji,
                        "visibility" to "public",
                        "creatorId" to uid,
                        "creatorName" to cleanCreator,
                        "lastMessageText" to "Room opened — jump in and say hi!",
                        "lastSenderName" to cleanCreator,
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createChannel(
        name: String,
        description: String,
        topic: String,
        iconEmoji: String,
        creatorName: String
    ): Result<String> {
        val path = "channels"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(60)
            val cleanDesc = description.trim().take(200)
            val cleanTopic = topic.trim().take(30).ifBlank { "General" }
            val cleanEmoji = iconEmoji.trim().take(12).ifBlank { "💬" }
            val cleanCreator = creatorName.trim().take(50).ifBlank { "Meta User" }

            require(cleanName.length >= 2) { "Room name must be at least 2 characters." }

            val docRef = db.collection("channels").document()
            docRef.set(
                mapOf(
                    "name" to cleanName,
                    "description" to cleanDesc,
                    "topic" to cleanTopic,
                    "iconEmoji" to cleanEmoji,
                    "visibility" to "public",
                    "creatorId" to uid,
                    "creatorName" to cleanCreator,
                    "lastMessageText" to "New room created by $cleanCreator",
                    "lastSenderName" to cleanCreator,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun getOrCreateDirectChat(
        myProfile: PrivateUser,
        otherProfile: PublicProfile
    ): Result<String> {
        val uid1 = myProfile.userId.ifBlank { requireUserId() }
        val uid2 = otherProfile.userId
        require(uid1 != uid2) { "Cannot start a direct chat with yourself." }
        val sortedUids = listOf(uid1, uid2).sorted()
        val chatId = sortedUids.joinToString("_")
        val path = "chats/$chatId"

        return try {
            requireUserId()
            val myChats = db.collection("chats")
                .whereArrayContains("memberUids", uid1)
                .get()
                .await()
            val alreadyExists = myChats.documents.any { it.id == chatId }
            if (!alreadyExists) {
                val memberNames = mapOf(
                    uid1 to myProfile.displayName.trim().take(50).ifBlank { "Meta User" },
                    uid2 to otherProfile.displayName.trim().take(50).ifBlank { "Meta User" }
                )
                val memberUsernames = mapOf(
                    uid1 to myProfile.username.trim().take(30),
                    uid2 to otherProfile.username.trim().take(30)
                )
                val memberPhotos = mapOf(
                    uid1 to (myProfile.photoUrl ?: ""),
                    uid2 to (otherProfile.photoUrl ?: "")
                )
                db.collection("chats").document(chatId).set(
                    mapOf(
                        "memberUids" to sortedUids,
                        "memberNames" to memberNames,
                        "memberUsernames" to memberUsernames,
                        "memberPhotos" to memberPhotos,
                        "lastMessageText" to "",
                        "lastSenderId" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        kind: ConversationKind,
        conversationId: String,
        memberUids: List<String>,
        sender: PrivateUser,
        text: String,
        imageBase64: String? = null,
        replyTo: ChatMessageUi? = null,
        pollQuestion: String? = null,
        pollOptions: List<String> = emptyList()
    ): Result<Unit> {
        val path = if (kind == ConversationKind.CHANNEL) {
            "channels/$conversationId/messages"
        } else {
            "chats/$conversationId/messages"
        }
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(2000)
            val cleanImage = imageBase64?.takeIf { it.isNotBlank() && it.length <= 90000 }
            val cleanPollQ = pollQuestion?.trim()?.take(200)?.takeIf { it.isNotBlank() }
            val cleanPollOpts = pollOptions.map { it.trim().take(80) }.filter { it.isNotBlank() }.take(5)

            val messageType = when {
                cleanPollQ != null && cleanPollOpts.size >= 2 -> "poll"
                cleanImage != null -> "image"
                else -> "text"
            }

            if (messageType == "text") {
                require(cleanText.isNotBlank()) { "Message cannot be empty." }
            }

            val senderName = sender.displayName.trim().take(50).ifBlank { "Meta User" }
            val senderUsername = sender.username.trim().take(30)
            val senderPhoto = sender.photoUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() }

            val basePayload = mutableMapOf<String, Any?>(
                "senderId" to uid,
                "senderName" to senderName,
                "senderUsername" to senderUsername,
                "senderPhotoUrl" to senderPhoto,
                "messageType" to messageType,
                "text" to (cleanPollQ ?: cleanText),
                "imageBase64" to cleanImage,
                "replyToId" to replyTo?.id?.take(128),
                "replyToSenderName" to replyTo?.senderName?.take(50),
                "replyToText" to replyTo?.let {
                    when {
                        it.deleted -> "Deleted message"
                        it.messageType == "image" && it.text.isBlank() -> "📷 Photo"
                        it.messageType == "poll" -> "📊 ${it.pollQuestion ?: it.text}"
                        else -> it.text
                    }.take(160)
                },
                "pollQuestion" to cleanPollQ,
                "pollOptions" to (if (messageType == "poll") cleanPollOpts else null),
                "pollVotes" to (if (messageType == "poll") emptyMap<String, String>() else null),
                "reactions" to emptyMap<String, String>(),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val previewText = when (messageType) {
                "poll" -> "📊 Poll: ${cleanPollQ ?: ""}"
                "image" -> if (cleanText.isNotBlank()) "📷 $cleanText" else "📷 Shared a photo"
                else -> cleanText
            }.take(200)

            if (kind == ConversationKind.CHANNEL) {
                basePayload["channelId"] = conversationId
                basePayload["channelVisibility"] = "public"
                val docRef = db.collection("channels").document(conversationId).collection("messages").document()
                docRef.set(basePayload.filterValues { it != null }).await()
                db.collection("channels").document(conversationId).update(
                    mapOf(
                        "lastMessageText" to previewText,
                        "lastSenderName" to senderName,
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                basePayload["chatId"] = conversationId
                basePayload["memberUids"] = memberUids
                val docRef = db.collection("chats").document(conversationId).collection("messages").document()
                docRef.set(basePayload.filterValues { it != null }).await()
                db.collection("chats").document(conversationId).update(
                    mapOf(
                        "lastMessageText" to previewText,
                        "lastSenderId" to uid,
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(
        kind: ConversationKind,
        conversationId: String,
        messageId: String,
        newText: String
    ): Result<Unit> {
        val docRef = if (kind == ConversationKind.CHANNEL) {
            db.collection("channels").document(conversationId).collection("messages").document(messageId)
        } else {
            db.collection("chats").document(conversationId).collection("messages").document(messageId)
        }
        return try {
            requireUserId()
            val clean = newText.trim().take(2000)
            require(clean.isNotBlank()) { "Edited message cannot be empty." }
            docRef.update(
                mapOf(
                    "text" to clean,
                    "edited" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(
        kind: ConversationKind,
        conversationId: String,
        messageId: String
    ): Result<Unit> {
        val docRef = if (kind == ConversationKind.CHANNEL) {
            db.collection("channels").document(conversationId).collection("messages").document(messageId)
        } else {
            db.collection("chats").document(conversationId).collection("messages").document(messageId)
        }
        return try {
            requireUserId()
            docRef.update(
                mapOf(
                    "text" to "This message was deleted",
                    "deleted" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(
        kind: ConversationKind,
        conversationId: String,
        messageId: String,
        emoji: String,
        currentReactions: Map<String, String>
    ): Result<Unit> {
        val docRef = if (kind == ConversationKind.CHANNEL) {
            db.collection("channels").document(conversationId).collection("messages").document(messageId)
        } else {
            db.collection("chats").document(conversationId).collection("messages").document(messageId)
        }
        return try {
            val uid = requireUserId()
            val existing = currentReactions[uid]
            val updateValue: Any = if (existing == emoji) FieldValue.delete() else emoji
            docRef.update(
                mapOf(
                    "reactions.$uid" to updateValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun voteOnPoll(
        kind: ConversationKind,
        conversationId: String,
        messageId: String,
        optionIndex: Int
    ): Result<Unit> {
        val docRef = if (kind == ConversationKind.CHANNEL) {
            db.collection("channels").document(conversationId).collection("messages").document(messageId)
        } else {
            db.collection("chats").document(conversationId).collection("messages").document(messageId)
        }
        return try {
            val uid = requireUserId()
            docRef.update(
                mapOf(
                    "pollVotes.$uid" to optionIndex.toString(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun pinMessage(
        kind: ConversationKind,
        conversationId: String,
        messageText: String?,
        pinnedByName: String?
    ): Result<Unit> {
        val docRef = if (kind == ConversationKind.CHANNEL) {
            db.collection("channels").document(conversationId)
        } else {
            db.collection("chats").document(conversationId)
        }
        return try {
            requireUserId()
            val payload = if (messageText.isNullOrBlank()) {
                mapOf(
                    "pinnedMessageText" to FieldValue.delete(),
                    "pinnedByName" to FieldValue.delete(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            } else {
                mapOf(
                    "pinnedMessageText" to messageText.trim().take(300),
                    "pinnedByName" to (pinnedByName?.trim()?.take(50) ?: "Meta User"),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun setTypingState(
        kind: ConversationKind,
        conversationId: String,
        memberUids: List<String>,
        displayName: String,
        typing: Boolean
    ) {
        val uid = auth.currentUser?.uid ?: return
        val docRef = if (kind == ConversationKind.CHANNEL) {
            db.collection("channels").document(conversationId).collection("typing").document(uid)
        } else {
            db.collection("chats").document(conversationId).collection("typing").document(uid)
        }
        try {
            if (!typing) {
                docRef.delete().await()
            } else {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to displayName.trim().take(50).ifBlank { "Someone" },
                    "typing" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (kind == ConversationKind.CHANNEL) {
                    payload["channelVisibility"] = "public"
                } else {
                    payload["memberUids"] = memberUids
                }
                docRef.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
        }
    }
}
