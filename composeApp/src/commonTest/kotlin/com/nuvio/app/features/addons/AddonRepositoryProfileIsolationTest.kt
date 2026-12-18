package com.nuvio.app.features.addons

import com.nuvio.app.features.profiles.NuvioProfile
import kotlin.test.Test
import kotlin.test.assertEquals

class AddonRepositoryProfileIsolationTest {

    private fun profile(index: Int, usesPrimaryAddons: Boolean) = NuvioProfile(
        id = "p_$index",
        userId = "bc_test",
        profileIndex = index,
        name = "Perfil $index",
        usesPrimaryAddons = usesPrimaryAddons,
    )

    @Test
    fun primaryProfileAlwaysResolvesToOne() {
        val profiles = listOf(profile(1, usesPrimaryAddons = false))
        assertEquals(
            1,
            AddonRepository.resolveEffectiveProfileId(
                profileId = 1,
                profiles = profiles,
                activeProfile = profiles.first(),
            ),
        )
    }

    @Test
    fun secondaryProfileWithUsesPrimaryAddonsDisabledUsesOwnProfileId() {
        val primary = profile(1, usesPrimaryAddons = true)
        val secondary = profile(2, usesPrimaryAddons = false)
        assertEquals(
            2,
            AddonRepository.resolveEffectiveProfileId(
                profileId = 2,
                profiles = listOf(primary, secondary),
                activeProfile = secondary,
            ),
        )
    }

    @Test
    fun secondaryProfileWithUsesPrimaryAddonsEnabledInheritsPrimaryProfileId() {
        val primary = profile(1, usesPrimaryAddons = true)
        val secondary = profile(2, usesPrimaryAddons = true)
        assertEquals(
            1,
            AddonRepository.resolveEffectiveProfileId(
                profileId = 2,
                profiles = listOf(primary, secondary),
                activeProfile = secondary,
            ),
        )
    }

    @Test
    fun unknownSecondaryProfileDoesNotLeakPrimaryAddonsBeforeProfilesLoad() {
        assertEquals(
            3,
            AddonRepository.resolveEffectiveProfileId(
                profileId = 3,
                profiles = emptyList(),
                activeProfile = null,
            ),
        )
    }
}
