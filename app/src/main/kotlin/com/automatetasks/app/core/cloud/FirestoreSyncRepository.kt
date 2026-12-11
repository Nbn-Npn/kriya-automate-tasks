package com.automatetasks.app.core.cloud

import android.content.Context
import com.automatetasks.app.core.auth.AuthUserProfile
import com.automatetasks.app.core.model.AstJsonCodec
import com.automatetasks.app.core.model.CommunityFlowItem
import com.automatetasks.app.core.model.HomeWidgetSpec
import com.automatetasks.app.core.model.SceneElementSpec
import com.automatetasks.app.core.model.SceneLayoutType
import com.automatetasks.app.core.model.SimpleSceneSpec
import com.automatetasks.app.core.model.WidgetSize
import com.automatetasks.app.core.model.WidgetStyle
import com.automatetasks.app.core.storage.AutomationRepository
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

data class CloudSyncState(
    val isSyncing: Boolean = false,
    val lastSyncedEpochMs: Long = 0L,
    val syncedRuleCount: Int = 0,
    val syncedWidgetCount: Int = 0,
    val syncedSceneCount: Int = 0,
    val statusMessage: String = "",
    val isCloudReady: Boolean = false,
)

class FirestoreSyncRepository(
    private val appContext: Context,
    private val repository: AutomationRepository,
) {

    private val _syncState = MutableStateFlow(
        CloudSyncState(isCloudReady = isCloudAvailable()),
    )
    val syncState: StateFlow<CloudSyncState> = _syncState.asStateFlow()

    fun isCloudAvailable(): Boolean =
        runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)

    suspend fun syncAll(user: AuthUserProfile): Result<CloudSyncState> {
        if (!isCloudAvailable()) {
            _syncState.value = _syncState.value.copy(
                isSyncing = false,
                isCloudReady = false,
                statusMessage = "Firebase not configured",
            )
            return Result.failure(IllegalStateException("Firebase not configured"))
        }

        _syncState.value = _syncState.value.copy(
            isSyncing = true,
            isCloudReady = true,
            statusMessage = "Syncing...",
        )

        return try {
            val db = Firebase.firestore
            val nowMs = System.currentTimeMillis()
            val userDoc = db.collection(COLLECTION_USERS).document(user.uid)
            val prefs = repository.preferences.value

            // Read existing remote user profile first so liked/saved/username/bio merge cleanly
            val remoteProfileSnap = runCatching { userDoc.get().await() }.getOrNull()
            val remoteLiked = (remoteProfileSnap?.get("likedFlowIds") as? List<*>)
                ?.filterIsInstance<String>()
                ?.toSet()
                .orEmpty()
            val remoteSaved = (remoteProfileSnap?.get("savedFlowIds") as? List<*>)
                ?.filterIsInstance<String>()
                ?.toSet()
                .orEmpty()
            val mergedLiked = prefs.starredTemplateIds + remoteLiked
            val mergedSaved = prefs.savedCommunityFlowIds + remoteSaved
            val effectiveUsername = prefs.localProfileUsername
                .ifBlank { user.username }
                .ifBlank { remoteProfileSnap?.getString("username").orEmpty() }
                .ifBlank { user.email.substringBefore('@') }
            val effectiveName = prefs.localProfileName
                .ifBlank { user.displayName }
                .ifBlank { remoteProfileSnap?.getString("displayName").orEmpty() }
                .ifBlank { effectiveUsername }
            val effectiveBio = prefs.localProfileBio
                .ifBlank { remoteProfileSnap?.getString("bio").orEmpty() }
            val remoteTier = remoteProfileSnap?.getString("tier")
            val effectivePremium = prefs.isPremiumPlan || remoteTier == "premium"

            repository.updatePreferences { current ->
                current.copy(
                    starredTemplateIds = mergedLiked,
                    savedCommunityFlowIds = mergedSaved,
                    localProfileUsername = effectiveUsername,
                    localProfileName = effectiveName,
                    localProfileEmail = user.email.ifBlank { current.localProfileEmail },
                    localProfileBio = effectiveBio,
                    isPremiumPlan = effectivePremium,
                )
            }

            userDoc.set(
                mapOf(
                    "uid" to user.uid,
                    "username" to effectiveUsername.take(60),
                    "displayName" to effectiveName.take(120),
                    "email" to user.email.take(254),
                    "bio" to effectiveBio.take(300),
                    "tier" to if (effectivePremium) "premium" else "free",
                    "likedFlowIds" to mergedLiked.take(500),
                    "savedFlowIds" to mergedSaved.take(500),
                    "updatedAtMs" to nowMs,
                ),
                SetOptions.merge(),
            ).await()

            val localRules = repository.rules.value
            for (rule in localRules) {
                userDoc.collection(SUBCOLLECTION_RULES).document(rule.ruleId).set(
                    mapOf(
                        "ruleId" to rule.ruleId,
                        "ownerUid" to user.uid,
                        "title" to rule.metadata.title.take(200),
                        "jsonPayload" to AstJsonCodec.toJsonString(rule),
                        "updatedAtMs" to nowMs,
                    ),
                ).await()
            }

            val localWidgets = repository.widgets.value
            for (widget in localWidgets) {
                userDoc.collection(SUBCOLLECTION_WIDGETS).document(widget.widgetId).set(
                    mapOf(
                        "widgetId" to widget.widgetId,
                        "ownerUid" to user.uid,
                        "jsonPayload" to widgetToJsonString(widget),
                        "updatedAtMs" to nowMs,
                    ),
                ).await()
            }

            val localScenes = repository.scenes.value
            for (scene in localScenes) {
                userDoc.collection(SUBCOLLECTION_SCENES).document(scene.sceneId).set(
                    mapOf(
                        "sceneId" to scene.sceneId,
                        "ownerUid" to user.uid,
                        "jsonPayload" to sceneToJsonString(scene),
                        "updatedAtMs" to nowMs,
                    ),
                ).await()
            }

            val localRuleIds = localRules.mapTo(HashSet()) { it.ruleId }
            val remoteRules = userDoc.collection(SUBCOLLECTION_RULES).get().await()
            for (doc in remoteRules.documents) {
                val payload = doc.getString("jsonPayload") ?: continue
                val remoteRule = runCatching { AstJsonCodec.fromJsonString(payload) }.getOrNull() ?: continue
                if (remoteRule.ruleId !in localRuleIds) {
                    repository.upsertRule(remoteRule)
                }
            }

            val localWidgetIds = localWidgets.mapTo(HashSet()) { it.widgetId }
            val remoteWidgets = userDoc.collection(SUBCOLLECTION_WIDGETS).get().await()
            for (doc in remoteWidgets.documents) {
                val payload = doc.getString("jsonPayload") ?: continue
                val widget = runCatching { widgetFromJsonString(payload) }.getOrNull() ?: continue
                if (widget.widgetId !in localWidgetIds) {
                    repository.upsertWidget(widget)
                }
            }

            val localSceneIds = localScenes.mapTo(HashSet()) { it.sceneId }
            val remoteScenes = userDoc.collection(SUBCOLLECTION_SCENES).get().await()
            for (doc in remoteScenes.documents) {
                val payload = doc.getString("jsonPayload") ?: continue
                val scene = runCatching { sceneFromJsonString(payload) }.getOrNull() ?: continue
                if (scene.sceneId !in localSceneIds) {
                    repository.upsertScene(scene)
                }
            }

            val syncedState = CloudSyncState(
                isSyncing = false,
                lastSyncedEpochMs = System.currentTimeMillis(),
                syncedRuleCount = repository.rules.value.size,
                syncedWidgetCount = repository.widgets.value.size,
                syncedSceneCount = repository.scenes.value.size,
                statusMessage = "Synced",
                isCloudReady = true,
            )
            _syncState.value = syncedState
            Result.success(syncedState)
        } catch (e: CancellationException) {
            _syncState.value = _syncState.value.copy(isSyncing = false)
            throw e
        } catch (e: Exception) {
            _syncState.value = _syncState.value.copy(
                isSyncing = false,
                statusMessage = e.message ?: "Cloud sync failed",
            )
            Result.failure(e)
        }
    }

    suspend fun publishSharedPost(
        postType: String,
        itemId: String,
        title: String,
        description: String,
        payloadJson: String,
        authorName: String,
        authorUid: String? = null,
    ): Result<String> {
        val shareUrl = "kriya://$postType/$itemId"
        if (!isCloudAvailable()) {
            return Result.success(shareUrl)
        }
        return try {
            val db = Firebase.firestore
            db.collection(COLLECTION_SHARED_POSTS)
                .document(itemId)
                .set(
                    mapOf(
                        "postId" to itemId,
                        "postType" to postType,
                        "shareUrl" to shareUrl,
                        "title" to title.take(160).ifBlank { "Shared $postType" },
                        "description" to description.take(600),
                        "payloadJson" to payloadJson,
                        "authorName" to authorName.take(80).ifBlank { "Kriya User" },
                        "authorUid" to (authorUid ?: ""),
                        "updatedAtMs" to System.currentTimeMillis(),
                    ),
                    SetOptions.merge(),
                )
                .await()
            Result.success(shareUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(shareUrl)
        }
    }

    suspend fun recordPostInteraction(itemId: String, field: String) {
        if (!isCloudAvailable() || itemId.isBlank()) return
        try {
            val db = Firebase.firestore
            db.collection(COLLECTION_SHARED_POSTS)
                .document(itemId)
                .set(
                    mapOf(
                        "postId" to itemId,
                        field to FieldValue.increment(1L),
                        "lastInteractionMs" to System.currentTimeMillis(),
                    ),
                    SetOptions.merge(),
                )
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun publishCommunityFlowToCloud(
        user: AuthUserProfile,
        item: CommunityFlowItem,
        authorUsername: String = "",
    ): Result<Unit> {
        if (!isCloudAvailable()) {
            return Result.failure(IllegalStateException("Firebase not configured"))
        }

        return try {
            val db = Firebase.firestore
            db.collection(COLLECTION_COMMUNITY_FLOWS)
                .document(item.flowId)
                .set(
                    mapOf(
                        "flowId" to item.flowId,
                        "authorUid" to user.uid,
                        "authorName" to item.authorName.take(80).ifBlank { "Anonymous" },
                        "authorUsername" to authorUsername.take(60),
                        "title" to item.title.take(160).ifBlank { "Shared Flow" },
                        "description" to item.description.take(1000),
                        "categoryTag" to item.categoryTag.take(40).ifBlank { "General" },
                        "jsonPayload" to AstJsonCodec.toJsonString(item.ast),
                        "starCount" to item.starCount.coerceIn(0, 10),
                        "saveCount" to 0,
                        "isTrending" to item.isTrending,
                        "isPopular" to item.isPopular,
                        "accentHex" to item.accentHex,
                        "updatedAtMs" to System.currentTimeMillis(),
                    ),
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveUserProfileToCloud(
        user: AuthUserProfile,
        username: String,
        displayName: String,
        bio: String,
        isPremium: Boolean,
    ): Result<Unit> {
        if (!isCloudAvailable()) return Result.failure(IllegalStateException("Firebase not configured"))
        return try {
            val db = Firebase.firestore
            db.collection(COLLECTION_USERS).document(user.uid).set(
                mapOf(
                    "uid" to user.uid,
                    "username" to username.take(60),
                    "displayName" to displayName.take(120),
                    "email" to user.email.take(254),
                    "bio" to bio.take(300),
                    "tier" to if (isPremium) "premium" else "free",
                    "updatedAtMs" to System.currentTimeMillis(),
                ),
                SetOptions.merge(),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleCommunityLikeInCloud(
        user: AuthUserProfile,
        flowId: String,
        newStarCount: Int,
        likedFlowIds: Set<String>,
    ): Result<Unit> {
        if (!isCloudAvailable()) return Result.failure(IllegalStateException("Firebase not configured"))
        return try {
            val db = Firebase.firestore
            val nowMs = System.currentTimeMillis()
            db.collection(COLLECTION_USERS).document(user.uid).set(
                mapOf(
                    "uid" to user.uid,
                    "likedFlowIds" to likedFlowIds.take(500),
                    "updatedAtMs" to nowMs,
                ),
                SetOptions.merge(),
            ).await()
            runCatching {
                db.collection(COLLECTION_COMMUNITY_FLOWS).document(flowId).update(
                    mapOf(
                        "starCount" to newStarCount.coerceAtLeast(0),
                        "updatedAtMs" to nowMs,
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordCommunitySaveInCloud(
        user: AuthUserProfile,
        flowId: String,
        savedFlowIds: Set<String>,
        currentSaveCount: Int = 0,
    ): Result<Unit> {
        if (!isCloudAvailable()) return Result.failure(IllegalStateException("Firebase not configured"))
        return try {
            val db = Firebase.firestore
            val nowMs = System.currentTimeMillis()
            db.collection(COLLECTION_USERS).document(user.uid).set(
                mapOf(
                    "uid" to user.uid,
                    "savedFlowIds" to savedFlowIds.take(500),
                    "updatedAtMs" to nowMs,
                ),
                SetOptions.merge(),
            ).await()
            runCatching {
                db.collection(COLLECTION_COMMUNITY_FLOWS).document(flowId).update(
                    mapOf(
                        "saveCount" to (currentSaveCount + 1).coerceAtLeast(1),
                        "updatedAtMs" to nowMs,
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCommunityFlowsFromCloud(): List<CommunityFlowItem> {
        if (!isCloudAvailable()) return emptyList()

        return try {
            val db = Firebase.firestore
            val snapshot = db.collection(COLLECTION_COMMUNITY_FLOWS)
                .orderBy("starCount", Query.Direction.DESCENDING)
                .limit(COMMUNITY_FETCH_LIMIT)
                .get()
                .await()

            val items = mutableListOf<CommunityFlowItem>()
            for (doc in snapshot.documents) {
                val jsonPayload = doc.getString("jsonPayload") ?: continue
                val ast = runCatching { AstJsonCodec.fromJsonString(jsonPayload) }.getOrNull()
                    ?: continue
                val flowId = doc.getString("flowId")?.takeIf { it.isNotBlank() } ?: doc.id
                val item = CommunityFlowItem(
                    flowId = flowId,
                    authorName = doc.getString("authorName").orEmpty(),
                    title = doc.getString("title").orEmpty(),
                    description = doc.getString("description").orEmpty(),
                    categoryTag = doc.getString("categoryTag") ?: "General",
                    starCount = (doc.getLong("starCount") ?: 1L).toInt(),
                    isTrending = doc.getBoolean("isTrending") ?: false,
                    isPopular = doc.getBoolean("isPopular") ?: false,
                    accentHex = doc.getLong("accentHex") ?: 0xFF4F46E5,
                    ast = ast,
                )
                repository.publishCommunityFlow(item)
                items.add(item)
            }
            items
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun widgetToJsonString(widget: HomeWidgetSpec): String = JSONObject().apply {
        put("widgetId", widget.widgetId)
        put("title", widget.title)
        put("linkedRuleId", widget.linkedRuleId)
        put("size", widget.size.name)
        put("accentHex", widget.accentHex)
        put("toggleMode", widget.toggleMode)
        put("subtitle", widget.subtitle)
        put("iconKey", widget.iconKey)
        put("style", widget.style.name)
        put("cornerRadiusDp", widget.cornerRadiusDp)
    }.toString()

    private fun widgetFromJsonString(raw: String): HomeWidgetSpec {
        val obj = JSONObject(raw)
        return HomeWidgetSpec(
            widgetId = obj.getString("widgetId"),
            title = obj.optString("title", ""),
            linkedRuleId = obj.optString("linkedRuleId", ""),
            size = parseEnum(obj.optString("size"), WidgetSize.PILL_2X1),
            accentHex = obj.optLong("accentHex", 0xFF2563EB),
            toggleMode = obj.optBoolean("toggleMode", false),
            subtitle = obj.optString("subtitle", ""),
            iconKey = obj.optString("iconKey", "bolt").ifBlank { "bolt" },
            style = parseEnum(obj.optString("style"), WidgetStyle.SOLID),
            cornerRadiusDp = obj.optInt("cornerRadiusDp", 20).coerceIn(8, 32),
        )
    }

    private fun sceneToJsonString(scene: SimpleSceneSpec): String = JSONObject().apply {
        put("sceneId", scene.sceneId)
        put("title", scene.title)
        put("layoutType", scene.layoutType.name)
        put("accentHex", scene.accentHex)
        put("elements", JSONArray().apply {
            scene.elements.forEach { el ->
                put(JSONObject().apply {
                    put("id", el.id)
                    put("kind", el.kind)
                    put("label", el.label)
                    put("linkedRuleId", el.linkedRuleId)
                    put("variableKey", el.variableKey)
                })
            }
        })
    }.toString()

    private fun sceneFromJsonString(raw: String): SimpleSceneSpec {
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("elements")
        val elements = buildList(arr?.length() ?: 0) {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val el = arr.getJSONObject(i)
                    add(
                        SceneElementSpec(
                            id = el.getString("id"),
                            kind = el.optString("kind", ""),
                            label = el.optString("label", ""),
                            linkedRuleId = el.optString("linkedRuleId", ""),
                            variableKey = el.optString("variableKey", ""),
                        ),
                    )
                }
            }
        }
        return SimpleSceneSpec(
            sceneId = obj.getString("sceneId"),
            title = obj.optString("title", ""),
            layoutType = parseEnum(obj.optString("layoutType"), SceneLayoutType.QUICK_CONTROL_CARD),
            accentHex = obj.optLong("accentHex", 0xFF059669),
            elements = elements,
        )
    }

    private inline fun <reified E : Enum<E>> parseEnum(raw: String?, fallback: E): E {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<E>(raw) }.getOrDefault(fallback)
    }

    private companion object {
        private const val COLLECTION_USERS = "users"
        private const val COLLECTION_COMMUNITY_FLOWS = "community_flows"
        private const val COLLECTION_SHARED_POSTS = "shared_posts"
        private const val SUBCOLLECTION_RULES = "rules"
        private const val SUBCOLLECTION_WIDGETS = "widgets"
        private const val SUBCOLLECTION_SCENES = "scenes"
        private const val COMMUNITY_FETCH_LIMIT = 50L
    }
}
