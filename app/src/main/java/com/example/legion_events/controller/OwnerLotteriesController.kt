/*
 * OwnerLotteriesController.kt
 *
 * Purpose: Lists the owner's hosted and shared lotteries, and invitations to share campsites (US 02.04.08).
 * Role: Controller in MVC; OwnerLotteriesScreen renders its state and LotteryRepository supplies the data.
 * Outstanding issues: None.
 */
package com.example.legion_events.controller

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.legion_events.data.LotteryRepository
import com.example.legion_events.model.Campsite
import com.example.legion_events.model.Lottery
import com.example.legion_events.model.LotteryInvitation
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Date

/**
 * Names a lottery by its campsites, because the Firestore rules do not allow a lottery title.
 * @param lottery The lottery.
 * @param campsiteNames Campsite names by ID; IDs without a name are skipped.
 * @return Such as `Two Jack Lakeside`, `Two Jack Lakeside + 2 more`, or `Lottery` when no name is known.
 */
internal fun lotteryTitle(lottery: Lottery, campsiteNames: Map<String, String>): String {
    val names = lottery.campsiteIds.mapNotNull { campsiteNames[it]?.takeIf(String::isNotBlank) }
    return when {
        names.isEmpty() -> "Lottery"
        lottery.campsiteIds.size == 1 -> names.first()
        else -> "${names.first()} + ${lottery.campsiteIds.size - 1} more"
    }
}

/**
 * One card on the owner's Lotteries tab.
 * @property lottery The lottery.
 * @property title Its display name, from its campsites.
 * @property badge Its state right now.
 * @property shared Whether another owner hosts it and the signed-in owner offers a campsite in it.
 */
data class OwnerLotteryItem(val lottery: Lottery, val title: String, val badge: LotteryBadge, val shared: Boolean = false)

/**
 * An invitation to offer one of the owner's campsites in another owner's lottery (US 02.04.08).
 * @property invitation The lottery and the invited campsite.
 * @property title The inviting lottery's name, from its campsites.
 * @property canAccept Whether it can still be accepted; declining is always possible before the draw.
 */
data class OwnerInvitationItem(val invitation: LotteryInvitation, val title: String, val canAccept: Boolean) {
    /** Identifies this invitation while it is being answered. */
    val key: String get() = "${invitation.lottery.id}_${invitation.campsiteId}"
}

/**
 * What the owner's Lotteries tab displays.
 * @property loading Whether the first load is still running.
 * @property error Why lotteries could not be loaded, or null.
 * @property items The owner's lotteries: open first, then upcoming, awaiting draw, and drawn.
 * @property invitations Pending invitations for the owner's campsites, newest registration first.
 * @property answering The invitation being accepted or declined, by [OwnerInvitationItem.key], or null.
 * @property invitationError Why the last accept or decline failed, or null.
 */
data class OwnerLotteriesState(
    val loading: Boolean = true,
    val error: String? = null,
    val items: List<OwnerLotteryItem> = emptyList(),
    val invitations: List<OwnerInvitationItem> = emptyList(),
    val answering: String? = null,
    val invitationError: String? = null,
)

/**
 * Lists the signed-in owner's lotteries; the entry point to S15 (create) and S16 (manage).
 * @property repository Reads lotteries.
 * @property loadCampsites Loads campsites used only for display names: the owner's own, plus other
 *   owners' active ones so shared lotteries and invitations can be named.
 * @property now The current time; replaced in tests.
 */
class OwnerLotteriesController(
    private val repository: LotteryRepository,
    private val loadCampsites: suspend () -> List<Campsite>,
    private val now: () -> Date = { Date() },
) : ViewModel() {
    /** State that only this controller can change. */
    private val mutableState = MutableStateFlow(OwnerLotteriesState())
    /** Read-only state collected by the screen. */
    val state = mutableState.asStateFlow()
    /** Current load request, cancelled before reloading. */
    private var request: Job? = null

    init { refresh() }

    /** Reloads the list, keeping the old items on screen while it loads. */
    fun refresh() {
        request?.cancel()
        mutableState.value = state.value.copy(loading = state.value.items.isEmpty(), error = null)
        request = viewModelScope.launch {
            mutableState.value = try {
                val hosted = repository.getMyLotteries()
                // Shared lotteries and invitations are extras; failing to read them still shows hosted lotteries.
                val shared = optional { repository.getSharedLotteries() }
                val invitations = optional { repository.getInvitations() }
                // Names are only cosmetic, so a failure here still shows the list.
                val names = try {
                    loadCampsites().associate { it.id to it.name }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyMap()
                }
                val time = now().time
                val hostedIds = hosted.map { it.id }.toSet()
                OwnerLotteriesState(
                    loading = false,
                    items = (hosted.map { false to it } + shared.filter { it.id !in hostedIds }.map { true to it })
                        .map { (isShared, lottery) ->
                            OwnerLotteryItem(lottery, lotteryTitle(lottery, names), lotteryBadge(lottery, time), isShared)
                        }
                        .sortedWith(compareBy({ it.badge.ordinal }, { -it.lottery.registrationStartAt.toDate().time })),
                    invitations = invitations.filter { !it.lottery.winnersDrawn }
                        .map { OwnerInvitationItem(it, lotteryTitle(it.lottery, names), it.canAccept(Timestamp(Date(time)))) }
                        .sortedByDescending { it.invitation.lottery.registrationStartAt.toDate().time },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value.copy(loading = false, error = "Could not load your lotteries. Check your connection and retry.")
            }
        }
    }

    /** Accepts an invitation, adding the owner's campsite to the host's lottery, then reloads. */
    fun accept(item: OwnerInvitationItem) = answer(item) {
        repository.acceptInvitation(item.invitation.lottery.id, item.invitation.campsiteId)
    }

    /** Declines an invitation, then reloads. */
    fun decline(item: OwnerInvitationItem) = answer(item) {
        repository.declineInvitation(item.invitation.lottery.id, item.invitation.campsiteId)
    }

    /** Runs one answer at a time; a failure keeps the list and explains what to do. */
    private fun answer(item: OwnerInvitationItem, action: suspend () -> Unit) {
        if (state.value.answering != null) return
        mutableState.value = state.value.copy(answering = item.key, invitationError = null)
        viewModelScope.launch {
            try {
                action()
                mutableState.value = state.value.copy(answering = null)
                refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = state.value.copy(answering = null,
                    invitationError = "Could not answer the invitation. It may have closed; reload and try again.")
            }
        }
    }

    /** Returns an empty list when an optional read fails, but never swallows cancellation. */
    private suspend fun <T> optional(read: suspend () -> List<T>): List<T> = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }
}
