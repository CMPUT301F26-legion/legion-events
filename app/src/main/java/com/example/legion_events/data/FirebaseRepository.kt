/*
 * FirebaseRepository.kt
 *
 * Purpose: Firestore implementation of account setup, campsite search, and campsite details.
 * Role: Data layer in MVC; implements UserRepository, CampsiteRepository, and CampsiteDetailsRepository.
 * Outstanding issues: Explore listens to the whole ratings collection; fine for a course-sized database, but a large one
 *   would need a trusted backend to keep campsite rating aggregates instead.
 */
package com.example.legion_events.data

import com.example.legion_events.model.UserProfile
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.Photo
import com.example.legion_events.model.MAX_REVIEW_LENGTH
import com.example.legion_events.model.Rating
import com.example.legion_events.model.RatingSummary
import com.example.legion_events.model.summarizeRatings
import com.example.legion_events.model.withRatings
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Handles Firebase accounts, campsite reads, and photos, as assigned by the repository CRC card.
 * @property auth The Firebase authentication service that keeps the user's identity.
 * @property firestore The app's Firestore database.
 */
class FirebaseRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : UserRepository, CampsiteRepository, CampsiteDetailsRepository {
    /** Reads the selected active campsite; missing or inactive listings are unavailable. */
    override suspend fun getCampsite(campsiteId: String): Campsite? {
        val document = firestore.collection("campsites").document(campsiteId).get().await()
        return if (document.exists() && document.getBoolean("active") == true) readCampsite(document) else null
    }

    /** Loads only photos belonging to this campsite, placing its cover first without duplicating it. */
    override suspend fun getCampsitePhotos(campsiteId: String, coverPhotoId: String?): List<Photo> =
        firestore.collection("photos").whereEqualTo("targetType", "campsite")
            .whereEqualTo("targetId", campsiteId).get().await().documents.map { document ->
                Photo(
                    id = document.id,
                    ownerId = document.getString("ownerId").orEmpty(),
                    targetType = document.getString("targetType").orEmpty(),
                    targetId = document.getString("targetId").orEmpty(),
                    imageBase64 = document.getString("imageBase64").orEmpty(),
                    mimeType = document.getString("mimeType").orEmpty(),
                )
            }.sortedBy { it.id != coverPhotoId }

    /** Reads this campsite's saved ratings; malformed records are skipped. */
    override suspend fun getCampsiteRatings(campsiteId: String): List<Rating> =
        firestore.collection("ratings").whereEqualTo("campsiteId", campsiteId).get().await().documents.mapNotNull(::readRating)

    /** Reads the night locks (`bookedNights/{campsiteId}_{date}`) held for one night. */
    override suspend fun getBookedCampsiteIds(night: String): Set<String> =
        firestore.collection("bookedNights").whereEqualTo("date", night).get().await().documents
            .mapNotNull { it.getString("campsiteId") }.toSet()

    /**
     * Watches active campsites with averages computed from saved ratings, since no backend keeps the
     * stored aggregates current. If ratings can't be read, the stored values are shown instead.
     */
    override fun observeCampsites(): Flow<List<Campsite>> =
        combine(activeCampsites(), ratingSummaries()) { sites, summaries ->
            if (summaries == null) sites else sites.map { it.withRatings(summaries[it.id]) }
        }

    /** Live rating summaries by campsite ID; null until loaded or when ratings can't be read. */
    private fun ratingSummaries(): Flow<Map<String, RatingSummary>?> = callbackFlow {
        val listener = firestore.collection("ratings").addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(null)
                close()
            } else {
                trySend(summarizeRatings(snapshot?.documents.orEmpty().mapNotNull(::readRating)))
            }
        }
        awaitClose { listener.remove() }
    }.onStart { emit(null) }

    /** Watches active campsites and removes the listener when the controller stops collecting. */
    private fun activeCampsites(): Flow<List<Campsite>> = callbackFlow {
        val listener = firestore.collection("campsites").whereEqualTo("active", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(IllegalStateException("Could not load campsites. Please retry.", error))
                } else {
                    try {
                        trySend(snapshot?.documents.orEmpty().map(::readCampsite).sortedBy { it.name })
                    } catch (error: Exception) {
                        close(IllegalStateException("A campsite has incomplete listing information.", error))
                    }
                }
            }
        awaitClose { listener.remove() }
    }

    /** Maps a ratings/{campsiteId}_{uid} document, or returns null for an incomplete or invalid one. */
    private fun readRating(document: DocumentSnapshot): Rating? {
        val campsiteId = document.getString("campsiteId") ?: return null
        val userId = document.getString("userId") ?: return null
        val score = document.getLong("score")?.toInt()?.takeIf { it in 1..5 } ?: return null
        val review = document.getString("review")?.takeIf { it.isNotBlank() && it.length <= MAX_REVIEW_LENGTH }
        return Rating(campsiteId, userId, score, document.getTimestamp("createdAt"), document.getTimestamp("updatedAt"), review)
    }

    /** Maps the shared campsite schema; optional details have safe defaults for older listings. */
    private fun readCampsite(document: DocumentSnapshot): Campsite = with(document) {
        Campsite(
            id = id,
            ownerId = getString("ownerId").orEmpty(),
            name = getString("name").orEmpty(),
            description = getString("description").orEmpty(),
            locationName = getString("locationName").orEmpty(),
            maxGuests = requireNotNull(getLong("maxGuests")).toInt(),
            pricePerNight = requireNotNull(getLong("pricePerNight")),
            amenities = (get("amenities") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            tags = (get("tags") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            location = getGeoPoint("location"),
            // Display either a rules text block or separate rule strings without changing stored data.
            rules = when (val rules = get("rules")) {
                is String -> listOf(rules).filter(String::isNotBlank)
                is List<*> -> rules.filterIsInstance<String>()
                else -> emptyList()
            },
            cancellationPolicy = getString("cancellationPolicy").orEmpty(),
            availableNights = (get("availableNights") as? List<*>)?.filterIsInstance<String>()
                .orEmpty().distinct().sorted(),
            photoId = getString("photoId"),
            ratingAverage = (get("ratingAverage") as? Number)?.toDouble() ?: 0.0,
            ratingCount = getLong("ratingCount") ?: 0,
        )
    }

    /**
     * Listens to the signed-in user's own profile; the rules let a disabled user still read it.
     * Only server-confirmed snapshots count: a cached copy can still say "disabled" after an admin
     * re-enabled the account, which would block it again right after "Check again".
     */
    override fun observeDisabled(): Flow<Boolean> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            close()
            return@callbackFlow
        }
        val listener = firestore.collection("users").document(uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                when {
                    error != null -> close(error)
                    snapshot != null && !snapshot.metadata.isFromCache -> trySend(snapshot.getBoolean("disabled") == true)
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Opens the current account, signing in anonymously only when needed.
     *
     * Creates a missing profile without overwriting an existing one. If the rules deny
     * reading a missing profile, uses a server-enforced create-only request instead.
     *
     * @return The saved profile, or new profile defaults after a successful transaction.
     * @throws UserInitializationException If sign-in or profile setup cannot finish.
     * @throws AccountDisabledException If Firebase Authentication reports a disabled account.
     */
    override suspend fun initializeUser(): UserProfile {
        val user = try {
            // A cancelled screen must not release the lock while sign-in is still running.
            authenticationMutex.withLock {
                withContext(NonCancellable) {
                    auth.currentUser ?: auth.signInAnonymously().await().user
                    ?: throw UserInitializationException("Sign-in returned no account. Please retry.")
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: FirebaseAuthInvalidUserException) {
            if (error.errorCode == "ERROR_USER_DISABLED") throw AccountDisabledException()
            throw UserInitializationException("Your account could not be opened. Please retry.", error)
        } catch (error: FirebaseNetworkException) {
            throw UserInitializationException("Could not connect to sign-in. Check your connection and retry.", error)
        } catch (error: Exception) {
            throw UserInitializationException("Anonymous sign-in failed. Please retry. If this continues, contact the app administrator.", error)
        }

        val document = firestore.collection("users").document(user.uid)
        return try {
            try {
                // Transactions retry on contention. Existing profiles are never written.
                firestore.runTransaction { transaction ->
                    val snapshot = transaction.get(document)
                    if (snapshot.exists()) {
                        snapshot.toUserProfile(user.uid)
                    } else {
                        transaction.set(document, newProfileFields())
                        UserProfile(uid = user.uid)
                    }
                }.await()
            } catch (error: FirebaseFirestoreException) {
                if (error.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw error
                // Older deployed policies allow creating users, but deny reading a missing
                // profile. A create-only precondition makes that first launch safe too.
                val projectId = firestore.app.options.projectId
                    ?: throw UserInitializationException("Firebase project configuration is missing.")
                FirestoreProfileCreator().createIfAbsent(user, projectId, newProfileFields())
                val snapshot = document.get(Source.SERVER).await()
                if (!snapshot.exists()) {
                    throw UserInitializationException("Your profile is not available yet. Please retry.")
                }
                snapshot.toUserProfile(user.uid)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: UserInitializationException) {
            throw error
        } catch (error: FirebaseFirestoreException) {
            val message = when (error.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Your profile could not be accessed. Retry, or contact the app administrator if this continues."
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "Could not connect to your profile. Check your connection and retry."
                else -> "Your profile could not be initialized. Please retry."
            }
            throw UserInitializationException(message, error)
        } catch (error: Exception) {
            throw UserInitializationException("Your profile could not be loaded. Please retry.", error)
        }
    }

    /** Shared repository access and the exact defaults used for new profiles. */
    companion object {
        /** Prevents simultaneous callers from starting separate sign-in requests. */
        private val authenticationMutex = Mutex()

        /** Repository using the app's existing default Firebase configuration. */
        val instance: FirebaseRepository by lazy {
            FirebaseRepository(FirebaseAuth.getInstance(), FirebaseFirestore.getInstance())
        }

        /**
         * Builds the exact fields for a new user profile, with server timestamp markers.
         * @return New-account defaults; these must never be used to reset an existing profile.
         */
        internal fun newProfileFields(): Map<String, Any?> = mapOf(
            "name" to "",
            "email" to "",
            "phone" to "",
            "role" to "user",
            "disabled" to false,
            "photoId" to null,
            "fcmToken" to null,
            "notificationsEnabled" to true,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }
}
