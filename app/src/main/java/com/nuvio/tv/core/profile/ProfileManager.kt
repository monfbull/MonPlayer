package com.nuvio.tv.core.profile

import com.nuvio.tv.domain.model.UserProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * MonPlayer has one profile: the default one (id 1), the same id Nuvio gave its first profile,
 * so everything Live TV saved under it is still read from the same place.
 */
@Singleton
class ProfileManager @Inject constructor() {
    val activeProfileId: StateFlow<Int> = MutableStateFlow(DEFAULT_PROFILE_ID)

    /** Always true: there is no saved choice of profile to wait for. */
    val activeProfileReady: StateFlow<Boolean> = MutableStateFlow(true)

    val profiles: StateFlow<List<UserProfile>> =
        MutableStateFlow(listOf(UserProfile(id = DEFAULT_PROFILE_ID, name = "", avatarColorHex = "#1E88E5")))

    val activeProfile: UserProfile? get() = profiles.value.firstOrNull()

    companion object {
        const val DEFAULT_PROFILE_ID = 1
    }
}
