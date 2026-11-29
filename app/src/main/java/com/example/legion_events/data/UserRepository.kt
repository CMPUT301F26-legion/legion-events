/*
 * UserRepository.kt
 *
 * Purpose: Contract for opening the device account and its profile (US 01.09.01).
 * Role: Data layer in MVC; FirebaseRepository implements it.
 * Outstanding issues: None.
 */
package com.example.legion_events.data

import com.example.legion_events.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Gives controllers a way to open an account without depending on Firebase directly. */
interface UserRepository {
    /**
     * Reuses the authenticated identity and creates its profile only when missing.
     * @return The saved profile, including whether it is disabled.
     * @throws UserInitializationException If authentication or profile setup fails.
     * @throws AccountDisabledException If authentication reports a disabled account.
     */
    suspend fun initializeUser(): UserProfile

    /**
     * Watches whether an admin has disabled the signed-in account (US 03.05.01), so the app can block it
     * without waiting for a restart. Defaults to never emitting for repositories that can't watch.
     * @return true once the account is disabled; may fail if the profile can't be read.
     */
    fun observeDisabled(): Flow<Boolean> = emptyFlow()
}

/**
 * Explains an account setup failure in language suitable for the screen.
 * @param message The explanation the user should see.
 * @param cause The underlying failure, if available.
 */
class UserInitializationException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** Signals that Firebase has disabled the authenticated account. */
class AccountDisabledException : Exception()
