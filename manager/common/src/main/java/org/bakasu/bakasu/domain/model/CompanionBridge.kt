package org.bakasu.bakasu.domain.model

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable
import org.bakasu.bakasu.R

@Serializable
enum class BridgeFailure(
    @param:StringRes val resId: Int,
    @param:StringRes val shortResId: Int = resId,
    @param:StringRes val linkResId: Int = resId,
    @param:StringRes val phoneResId: Int = resId,
    val icon: ImageVector = Icons.Rounded.LinkOff,
) {
    UNSUPPORTED(R.string.wear_bridge_unsupported, shortResId = R.string.wear_phone_connection_failed),
    PERMISSION(
        R.string.wear_bridge_permission_required,
        shortResId = R.string.wear_bridge_permission_short,
        phoneResId = R.string.wear_bridge_phone_permission_required,
        icon = Icons.Rounded.Lock,
    ),
    BLUETOOTH_DISABLED(
        R.string.wear_bridge_bluetooth_disabled,
        shortResId = R.string.wear_bridge_bluetooth_short,
        icon = Icons.Rounded.BluetoothDisabled,
    ),
    SETUP_REQUIRED(R.string.wear_bridge_setup_required, shortResId = R.string.wear_phone_connection_failed),
    CONNECTION(
        R.string.wear_bridge_connect_failed,
        shortResId = R.string.wear_phone_connection_failed,
        linkResId = R.string.wear_phone_connection_failed,
    ),
    OPEN_FAILED(R.string.wear_link_open_failed),
    RESULT_UNKNOWN(R.string.wear_phone_result_unknown),
    ASSOCIATION(R.string.wear_bridge_association_unsupported, shortResId = R.string.wear_phone_connection_failed),
    ASSOCIATION_FAILED(R.string.wear_bridge_background_failed, shortResId = R.string.wear_phone_connection_failed),
    NOTIFICATIONS(
        R.string.wear_bridge_notification_required,
        shortResId = R.string.wear_bridge_notification_short,
        icon = Icons.Rounded.NotificationsOff,
    ),
    NOT_PAIRED(
        R.string.wear_bridge_not_paired,
        shortResId = R.string.wear_bridge_pair_short,
        linkResId = R.string.wear_phone_not_connected,
    ),
    NOT_CONNECTED(R.string.wear_phone_not_connected),
    REJECTED(R.string.wear_bridge_rejected, icon = Icons.Rounded.Close),
}

class BridgeException(val reason: BridgeFailure, cause: Throwable? = null) : Exception(reason.name, cause)
data class BridgePeer(val address: String, val name: String)
data class BridgeState(
    val peer: BridgePeer? = null,
    val enabled: Boolean = false,
    val connected: Boolean = false,
    val remembered: Boolean = false,
    val nearbyDevicesGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val associationSupported: Boolean = false,
    val associated: Boolean = false,
)

@Serializable
enum class BridgeAction { WEBUI, LINK }

enum class BridgeStage(
    @param:StringRes val resId: Int? = null,
    val isPending: Boolean = false,
    val icon: ImageVector? = null,
) {
    CHECKING(R.string.wear_phone_checking, isPending = true),
    CONNECTING(R.string.wear_bridge_connecting, isPending = true),
    WAITING(R.string.wear_bridge_confirming, isPending = true, icon = Icons.Rounded.PhoneAndroid),
    OPENED,
    FAILED(R.string.wear_phone_connection_failed, icon = Icons.Rounded.LinkOff),
    ;

    val dialogDurationMillis = if (isPending) 300_000L else null
}

data class BridgeComparison(val id: String, val code: String, val approved: Boolean? = null)

data class BridgeTransfer(val stage: BridgeStage, val failure: BridgeFailure? = null, val comparison: BridgeComparison? = null)

data class BridgeRequest(
    val id: String,
    val peer: BridgePeer,
    val action: BridgeAction,
    val value: String,
    val title: String,
    val pairingCode: String?,
    val readyToOpen: Boolean = false,
) {
    val requiresConfirmation get() = pairingCode != null
}
