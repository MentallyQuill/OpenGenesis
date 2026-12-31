package org.opengenesis.owner

/** An account authorizes its own enrollment, never another account sharing the VIN. */
internal data class GarageAccess(
    val account: String,
    val service: Service?,
    val registered: Boolean,
    val hidden: Boolean,
    val retired: Boolean,
    val generation: String
) {
    val active get() = registered && !hidden && !retired && account.isNotBlank() && service != null

    fun accepts(creds: SavedCredentials) =
        active && creds.provider == service && creds.accountId == account

    fun acceptsWork(ticket: String?) = active && ticket == generation
}

internal fun GarageBook.access(id: String) = GarageAccess(
    account(id),
    Service.entries.singleOrNull { it.name == prefs.getString("service$id", Service.GENESIS.name) },
    id.isNotEmpty() && id in keys(), hidden(id), prefs.getBoolean("retired$id", false),
    prefs.getString("generation$id", null) ?: "legacy"
)

internal fun GarageBook.revokeWork(id: String) {
    prefs.edit().putString("generation$id", java.util.UUID.randomUUID().toString()).apply()
    VehicleActionJob.stopForVehicle(id)
}

// Opening a different vehicle must not silently replace another account's saved login.
internal fun primaryForFleet(
    current: SavedCredentials?, account: String, saved: SavedCredentials?,
    fallback: () -> SavedCredentials?
): SavedCredentials? {
    require(saved == null || saved.accountId == account)
    return when {
        current != null && current.accountId != account -> current
        saved != null -> saved
        else -> fallback()?.takeUnless { it.accountId == account }
    }
}

/** Navigation only. This reference is never used to approve an action. */
internal data class GarageDestination(val id: String, val generation: String) {
    fun resolve(visible: List<org.opengenesis.core.Vehicle>, access: (String) -> GarageAccess) =
        visible.singleOrNull { it.id == id }?.takeIf { access(id).acceptsWork(generation) }
}
